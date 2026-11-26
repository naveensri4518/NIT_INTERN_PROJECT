package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.inventory.InventoryDtos.CountLine;
import com.nexora.dto.inventory.InventoryDtos.InventorySummaryResponse;
import com.nexora.dto.inventory.InventoryDtos.LedgerEntryResponse;
import com.nexora.dto.inventory.InventoryDtos.ReconciliationLineResponse;
import com.nexora.dto.inventory.InventoryDtos.ReconciliationRequest;
import com.nexora.dto.inventory.InventoryDtos.ReconciliationResponse;
import com.nexora.dto.inventory.InventoryDtos.SalesReturnRequest;
import com.nexora.dto.inventory.InventoryDtos.StockAdjustmentRequest;
import com.nexora.dto.inventory.InventoryDtos.StockBalanceResponse;
import com.nexora.dto.inventory.InventoryDtos.StockMovementResponse;
import com.nexora.entity.PackagingMaterial;
import com.nexora.entity.Product;
import com.nexora.entity.RawMaterial;
import com.nexora.entity.StockMovement;
import com.nexora.entity.UnitOfMeasure;
import com.nexora.enums.ItemType;
import com.nexora.enums.StockMovementType;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.DispatchRepository;
import com.nexora.repository.PackagingMaterialRepository;
import com.nexora.repository.ProductRepository;
import com.nexora.repository.RawMaterialRepository;
import com.nexora.repository.StockBalanceRepository;
import com.nexora.repository.StockMovementRepository;
import com.nexora.security.Access;
import com.nexora.util.StockCalculations;
import com.nexora.util.Values;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The only place where stock changes. Every change is an append-only row in stock_movements.
 * Balances are never edited: they are the sum of the ledger, read from views.
 *
 * <p>Callers that post several movements for one document (purchase receipt, production run, dispatch) do so in one
 * transaction. If any movement fails, for example because stock would go negative, the whole document rolls back.
 */
@Service
public class InventoryService {

    private static final DateTimeFormatter DOCUMENT_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS").withZone(ZoneOffset.UTC);

    private final RawMaterialRepository rawMaterials;
    private final PackagingMaterialRepository packagingMaterials;
    private final ProductRepository products;
    private final StockMovementRepository movements;
    private final StockBalanceRepository balances;
    private final DispatchRepository dispatches;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public InventoryService(RawMaterialRepository rawMaterials,
                            PackagingMaterialRepository packagingMaterials,
                            ProductRepository products,
                            StockMovementRepository movements,
                            StockBalanceRepository balances,
                            DispatchRepository dispatches,
                            CurrentUserService currentUser,
                            AuditService audit) {
        this.rawMaterials = rawMaterials;
        this.packagingMaterials = packagingMaterials;
        this.products = products;
        this.movements = movements;
        this.balances = balances;
        this.dispatches = dispatches;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    /**
     * Input for one ledger row. quantity is signed: positive adds stock, negative removes it.
     * The sign must match the movement type (see StockMovementType.sign()). quantity is in the item's stock unit.
     * sourceLineId and unitCost are optional. Purchase receipts set both.
     */
    public record MovementCommand(
            ItemType itemType,
            Long itemId,
            StockMovementType movementType,
            BigDecimal quantity,
            String sourceDocumentNo,
            Long sourceId,
            Long sourceLineId,
            BigDecimal unitCost,
            String remarks) {

        public MovementCommand(ItemType itemType, Long itemId, StockMovementType movementType, BigDecimal quantity,
                               String sourceDocumentNo, Long sourceId, String remarks) {
            this(itemType, itemId, movementType, quantity, sourceDocumentNo, sourceId, null, null, remarks);
        }
    }

    /**
     * Appends one movement. Locks the item row, checks that the balance will not go negative, then inserts the row.
     * Concurrent movements for the same item run one at a time.
     */
    @Transactional
    public StockMovementResponse record(MovementCommand command) {
        validate(command);
        LockedItem item = lockItem(command.itemType(), command.itemId());

        BigDecimal available = balanceOf(command.itemType(), command.itemId());
        BigDecimal resulting = available.add(command.quantity());
        if (resulting.signum() < 0) {
            throw new BusinessRuleException(String.format(
                    "Insufficient stock for %s: available %s %s, requested %s %s.",
                    item.name(), available.toPlainString(), item.unit().getCode(),
                    command.quantity().abs().toPlainString(), item.unit().getCode()));
        }

        StockMovement movement = new StockMovement();
        item.attach().accept(movement);
        movement.setMovementType(command.movementType());
        movement.setQuantity(command.quantity());
        movement.setUnit(item.unit());
        movement.setSourceType(command.movementType().sourceType());
        movement.setSourceDocumentNo(command.sourceDocumentNo().trim());
        movement.setSourceId(command.sourceId());
        movement.setSourceLineId(command.sourceLineId());
        movement.setUnitCost(command.unitCost());
        movement.setRecordedAt(Instant.now());
        movement.setRecordedBy(currentUser.current());
        movement.setRemarks(Values.nullIfBlank(command.remarks()));

        StockMovement saved = movements.save(movement);
        audit.record("STOCK_MOVEMENT_RECORDED", "STOCK_MOVEMENT", String.valueOf(saved.getId()),
                String.format("%s %s %s of %s (%s); balance after: %s",
                        command.movementType(), command.quantity().toPlainString(), item.unit().getCode(),
                        item.name(), saved.getSourceDocumentNo(), resulting.toPlainString()));
        return toResponse(saved);
    }

    /**
     * Manual correction. The unit comes from the item master. The reason is stored in the movement remarks.
     * A unitCost is allowed only when stock is added. Use it to enter opening stock at a known cost, so the weighted
     * average has a value to start from. Without a unit cost, added stock is valued at the current average.
     */
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public StockMovementResponse adjust(StockAdjustmentRequest request) {
        if (request.unitCost() != null && request.quantity().signum() <= 0) {
            throw new BusinessRuleException("A unit cost can only be given when stock is added.");
        }
        return record(new MovementCommand(
                request.itemType(),
                request.itemId(),
                StockMovementType.STOCK_ADJUSTMENT,
                request.quantity(),
                "ADJ-" + DOCUMENT_STAMP.format(Instant.now()),
                null,
                null,
                request.unitCost(),
                request.reason()));
    }

    /**
     * Locks a material until the end of the transaction, so its weighted average cannot change while a run is being
     * costed. Locks are taken in the same order as stock postings, so they cannot deadlock.
     */
    @Transactional
    public void lockForCosting(ItemType itemType, Long itemId) {
        lockItem(itemType, itemId);
    }

    /** A customer returns finished goods. The optional dispatch link records which delivery the goods came from. */
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public StockMovementResponse recordSalesReturn(SalesReturnRequest request) {
        Long dispatchId = request.dispatchId();
        if (dispatchId != null && !dispatches.existsById(dispatchId)) {
            throw new ResourceNotFoundException("Dispatch " + dispatchId + " was not found.");
        }
        return record(new MovementCommand(
                ItemType.FINISHED_PRODUCT,
                request.productId(),
                StockMovementType.SALES_RETURN,
                request.quantity(),
                "SR-" + DOCUMENT_STAMP.format(Instant.now()),
                dispatchId,
                request.reason()));
    }

    /**
     * Compares physical counts with book balances. Each difference becomes one STOCK_ADJUSTMENT row, all under one
     * document number. Items whose count matches the book get no movement.
     */
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public ReconciliationResponse reconcile(ReconciliationRequest request) {
        Set<Long> seen = new HashSet<>();
        for (CountLine line : request.lines()) {
            if (!seen.add(line.itemId())) {
                throw new BusinessRuleException("An item appears more than once in this count.");
            }
            Values.requireQuantityScale(line.countedQuantity(), "Counted quantity");
        }
        // Lock in a fixed order so two counts running at once cannot deadlock.
        List<CountLine> ordered = new ArrayList<>(request.lines());
        ordered.sort(Comparator.comparing(CountLine::itemId));

        String documentNo = "REC-" + DOCUMENT_STAMP.format(Instant.now());
        String remarks = "Physical count" + (Values.nullIfBlank(request.remarks()) == null
                ? "" : ": " + request.remarks().trim());
        List<ReconciliationLineResponse> report = new ArrayList<>();
        int adjusted = 0;
        for (CountLine line : ordered) {
            LockedItem item = lockItem(request.itemType(), line.itemId());
            BigDecimal book = balanceOf(request.itemType(), line.itemId());
            BigDecimal difference = line.countedQuantity().subtract(book);
            if (difference.signum() != 0) {
                record(new MovementCommand(request.itemType(), line.itemId(), StockMovementType.STOCK_ADJUSTMENT,
                        difference, documentNo, null, remarks + " (book " + book.toPlainString()
                        + ", counted " + line.countedQuantity().toPlainString() + ")"));
                adjusted++;
            }
            report.add(new ReconciliationLineResponse(line.itemId(), item.code(), item.name(), item.unit().getCode(),
                    book, line.countedQuantity(), difference));
        }
        String reported = adjusted == 0 ? null : documentNo;
        audit.record("STOCK_RECONCILED", "STOCK", reported == null ? "none" : reported,
                request.itemType() + ": " + ordered.size() + " items counted, " + adjusted + " adjusted");
        return new ReconciliationResponse(reported, request.itemType(), adjusted, report);
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public List<StockBalanceResponse> balances(ItemType itemType) {
        return itemType == null ? balances.findAllBalances() : balances.findBalances(itemType);
    }

    /**
     * Current balance of one item, read from the ledger without a lock. Used to check availability before a
     * document is posted. The posting itself re-checks under the item lock.
     */
    @Transactional(readOnly = true)
    public BigDecimal currentBalance(ItemType itemType, Long itemId) {
        return balanceOf(itemType, itemId);
    }

    /** Counts per item kind, plus every item at or below its reorder level. */
    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public InventorySummaryResponse summary() {
        List<StockBalanceResponse> all = balances.findAllBalances();
        List<StockBalanceResponse> low = all.stream().filter(StockBalanceResponse::lowStock).toList();
        return new InventorySummaryResponse(
                countOf(all, ItemType.RAW_MATERIAL),
                countOf(all, ItemType.PACKAGING_MATERIAL),
                countOf(all, ItemType.FINISHED_PRODUCT),
                low.size(),
                low);
    }

    /**
     * Ledger of one item in date order, with a running balance on every row.
     * The running balance is computed from the full history, so page boundaries do not change it.
     */
    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public PageResponse<LedgerEntryResponse> ledger(ItemType itemType, Long itemId, int page, int size) {
        List<StockMovement> history = switch (itemType) {
            case RAW_MATERIAL -> movements.findByRawMaterialIdOrderByRecordedAtAscIdAsc(itemId);
            case PACKAGING_MATERIAL -> movements.findByPackagingMaterialIdOrderByRecordedAtAscIdAsc(itemId);
            case FINISHED_PRODUCT -> movements.findByProductIdOrderByRecordedAtAscIdAsc(itemId);
        };
        ItemInfo info = describe(itemType, itemId);
        List<BigDecimal> running = StockCalculations.runningBalances(
                history.stream().map(StockMovement::getQuantity).toList());

        int total = history.size();
        int from = (int) Math.min((long) page * size, total);
        int to = Math.min(from + size, total);
        List<LedgerEntryResponse> rows = IntStream.range(from, to)
                .mapToObj(i -> toLedgerEntry(history.get(i), running.get(i), itemType, itemId, info))
                .toList();
        int totalPages = (int) Math.ceil((double) total / size);
        return new PageResponse<>(rows, page, size, total, totalPages);
    }

    private static long countOf(List<StockBalanceResponse> all, ItemType type) {
        return all.stream().filter(b -> b.itemType() == type).count();
    }

    private void validate(MovementCommand command) {
        if (command.itemType() == null || command.itemId() == null) {
            throw new BusinessRuleException("A stock movement must reference one item.");
        }
        if (command.movementType() == null) {
            throw new BusinessRuleException("A stock movement must have a movement type.");
        }
        if (command.sourceDocumentNo() == null || command.sourceDocumentNo().isBlank()) {
            throw new BusinessRuleException("A stock movement must reference a source document number.");
        }
        BigDecimal quantity = Values.requireQuantityScale(command.quantity(), "Quantity");
        if (quantity.signum() == 0) {
            throw new BusinessRuleException("Quantity must not be zero.");
        }
        if (command.unitCost() != null && command.unitCost().signum() < 0) {
            throw new BusinessRuleException("Unit cost must not be negative.");
        }
        switch (command.movementType().sign()) {
            case IN -> {
                if (quantity.signum() < 0) {
                    throw new BusinessRuleException(command.movementType() + " requires a positive quantity.");
                }
            }
            case OUT -> {
                if (quantity.signum() > 0) {
                    throw new BusinessRuleException(command.movementType() + " requires a negative quantity.");
                }
            }
            case ANY -> {
                // Adjustments may add or remove stock.
            }
        }
    }

    private BigDecimal balanceOf(ItemType itemType, Long itemId) {
        return switch (itemType) {
            case RAW_MATERIAL -> movements.sumForRawMaterial(itemId);
            case PACKAGING_MATERIAL -> movements.sumForPackagingMaterial(itemId);
            case FINISHED_PRODUCT -> movements.sumForProduct(itemId);
        };
    }

    private LockedItem lockItem(ItemType itemType, Long itemId) {
        return switch (itemType) {
            case RAW_MATERIAL -> lockRawMaterial(itemId);
            case PACKAGING_MATERIAL -> lockPackagingMaterial(itemId);
            case FINISHED_PRODUCT -> lockProduct(itemId);
        };
    }

    private LockedItem lockRawMaterial(Long id) {
        RawMaterial material = rawMaterials.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Raw material " + id + " was not found."));
        requireActive(material.isActive(), material.getName());
        return new LockedItem(material.getCode(), material.getName(), material.getUnit(),
                m -> m.setRawMaterial(material));
    }

    private LockedItem lockPackagingMaterial(Long id) {
        PackagingMaterial material = packagingMaterials.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Packaging material " + id + " was not found."));
        requireActive(material.isActive(), material.getName());
        return new LockedItem(material.getCode(), material.getName(), material.getUnit(),
                m -> m.setPackagingMaterial(material));
    }

    private LockedItem lockProduct(Long id) {
        Product product = products.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product " + id + " was not found."));
        requireActive(product.isActive(), product.getName());
        return new LockedItem(product.getSku(), product.getName(), product.getUnit(), m -> m.setProduct(product));
    }

    /** Reads an item without locking it. Used for display only. */
    private ItemInfo describe(ItemType itemType, Long itemId) {
        return switch (itemType) {
            case RAW_MATERIAL -> rawMaterials.findById(itemId)
                    .map(m -> new ItemInfo(m.getCode(), m.getName()))
                    .orElseThrow(() -> new ResourceNotFoundException("Raw material " + itemId + " was not found."));
            case PACKAGING_MATERIAL -> packagingMaterials.findById(itemId)
                    .map(m -> new ItemInfo(m.getCode(), m.getName()))
                    .orElseThrow(() -> new ResourceNotFoundException("Packaging material " + itemId + " was not found."));
            case FINISHED_PRODUCT -> products.findById(itemId)
                    .map(p -> new ItemInfo(p.getSku(), p.getName()))
                    .orElseThrow(() -> new ResourceNotFoundException("Product " + itemId + " was not found."));
        };
    }

    private void requireActive(boolean active, String name) {
        if (!active) {
            throw new BusinessRuleException(name + " is inactive and cannot take stock movements.");
        }
    }

    private LedgerEntryResponse toLedgerEntry(StockMovement m, BigDecimal runningBalance, ItemType itemType,
                                              Long itemId, ItemInfo info) {
        BigDecimal quantity = m.getQuantity();
        BigDecimal in = quantity.signum() > 0 ? quantity : BigDecimal.ZERO;
        BigDecimal out = quantity.signum() < 0 ? quantity.negate() : BigDecimal.ZERO;
        return new LedgerEntryResponse(
                m.getId(),
                m.getRecordedAt(),
                itemType,
                itemId,
                info.code(),
                info.name(),
                m.getMovementType(),
                m.getSourceDocumentNo(),
                m.getSourceType(),
                m.getSourceId(),
                in,
                out,
                runningBalance,
                m.getUnit().getCode(),
                m.getRecordedBy().getUsername(),
                m.getRemarks());
    }

    private StockMovementResponse toResponse(StockMovement m) {
        ItemType type;
        Long itemId;
        String code;
        if (m.getRawMaterial() != null) {
            type = ItemType.RAW_MATERIAL;
            itemId = m.getRawMaterial().getId();
            code = m.getRawMaterial().getCode();
        } else if (m.getPackagingMaterial() != null) {
            type = ItemType.PACKAGING_MATERIAL;
            itemId = m.getPackagingMaterial().getId();
            code = m.getPackagingMaterial().getCode();
        } else {
            type = ItemType.FINISHED_PRODUCT;
            itemId = m.getProduct().getId();
            code = m.getProduct().getSku();
        }
        return new StockMovementResponse(
                m.getId(),
                m.getMovementType(),
                m.getQuantity(),
                m.getUnit().getCode(),
                type,
                itemId,
                code,
                m.getSourceType(),
                m.getSourceDocumentNo(),
                m.getSourceId(),
                m.getSourceLineId(),
                m.getUnitCost(),
                m.getRecordedAt(),
                m.getRecordedBy().getUsername(),
                m.getRemarks());
    }

    /** A locked item, plus the callback that links a new movement to it. */
    private record LockedItem(String code, String name, UnitOfMeasure unit, Consumer<StockMovement> attach) {
    }

    private record ItemInfo(String code, String name) {
    }
}
