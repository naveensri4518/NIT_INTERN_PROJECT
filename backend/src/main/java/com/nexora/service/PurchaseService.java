package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.purchase.PurchaseDtos.PurchaseLineRequest;
import com.nexora.dto.purchase.PurchaseDtos.PurchaseLineResponse;
import com.nexora.dto.purchase.PurchaseDtos.PurchaseRequest;
import com.nexora.dto.purchase.PurchaseDtos.PurchaseResponse;
import com.nexora.entity.PackagingMaterial;
import com.nexora.entity.Purchase;
import com.nexora.entity.PurchaseItem;
import com.nexora.entity.RawMaterial;
import com.nexora.entity.Supplier;
import com.nexora.entity.UnitOfMeasure;
import com.nexora.enums.ItemType;
import com.nexora.enums.PurchaseStatus;
import com.nexora.enums.StockMovementType;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.ConflictException;
import com.nexora.exception.FieldValidationException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.PackagingMaterialRepository;
import com.nexora.repository.PurchaseRepository;
import com.nexora.repository.RawMaterialRepository;
import com.nexora.repository.SupplierRepository;
import com.nexora.repository.UnitOfMeasureRepository;
import com.nexora.security.Access;
import com.nexora.service.InventoryService.MovementCommand;
import com.nexora.util.UnitConverter;
import com.nexora.util.Values;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Purchases of raw and packaging materials. A purchase is a DRAFT until it is received. Receiving posts one
 * PURCHASE_RECEIPT movement per line, all in one transaction, and records the purchase rate on each movement.
 */
@Service
public class PurchaseService {

    private static final DateTimeFormatter PURCHASE_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS").withZone(ZoneOffset.UTC);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final PurchaseRepository purchases;
    private final SupplierRepository suppliers;
    private final UnitOfMeasureRepository units;
    private final RawMaterialRepository rawMaterials;
    private final PackagingMaterialRepository packagingMaterials;
    private final UnitConversionService conversions;
    private final InventoryService inventory;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public PurchaseService(PurchaseRepository purchases,
                           SupplierRepository suppliers,
                           UnitOfMeasureRepository units,
                           RawMaterialRepository rawMaterials,
                           PackagingMaterialRepository packagingMaterials,
                           UnitConversionService conversions,
                           InventoryService inventory,
                           CurrentUserService currentUser,
                           AuditService audit) {
        this.purchases = purchases;
        this.suppliers = suppliers;
        this.units = units;
        this.rawMaterials = rawMaterials;
        this.packagingMaterials = packagingMaterials;
        this.conversions = conversions;
        this.inventory = inventory;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public PageResponse<PurchaseResponse> list(Pageable pageable) {
        return PageResponse.from(purchases.findAll(pageable).map(this::toResponse));
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public PurchaseResponse get(Long id) {
        return toResponse(find(id));
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public PurchaseResponse create(PurchaseRequest request) {
        Supplier supplier = suppliers.findById(request.supplierId())
                .orElseThrow(() -> new FieldValidationException("supplierId", "supplier " + request.supplierId() + " does not exist"));
        MasterRules.requireActive(supplier.isActive(), "supplierId", "The supplier");
        String invoiceNo = Values.nullIfBlank(request.supplierInvoiceNo());
        if (invoiceNo == null) {
            throw new FieldValidationException("supplierInvoiceNo", "is required");
        }
        if (purchases.existsBySupplierIdAndSupplierInvoiceNo(supplier.getId(), invoiceNo)) {
            throw new ConflictException("Supplier " + supplier.getCode() + " already has a purchase for invoice " + invoiceNo + ".");
        }

        Purchase purchase = new Purchase();
        purchase.setPurchaseNo("PUR-" + PURCHASE_STAMP.format(Instant.now()));
        purchase.setSupplier(supplier);
        purchase.setSupplierInvoiceNo(invoiceNo);
        purchase.setPurchaseDate(request.purchaseDate());
        purchase.setNotes(Values.nullIfBlank(request.notes()));
        purchase.setStatus(PurchaseStatus.DRAFT);
        purchase.setCreatedBy(currentUser.current());

        Set<String> seen = new HashSet<>();
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        for (PurchaseLineRequest line : request.items()) {
            if (!seen.add(line.itemType() + ":" + line.itemId())) {
                throw new BusinessRuleException("A material appears more than once on this purchase.");
            }
            PurchaseItem item = buildItem(purchase, line);
            purchase.getItems().add(item);
            taxable = taxable.add(item.getTaxableAmount());
            tax = tax.add(item.getTaxAmount());
        }
        purchase.setTaxableTotal(taxable);
        purchase.setTaxTotal(tax);
        purchase.setGrandTotal(taxable.add(tax));

        Purchase saved = purchases.save(purchase);
        audit.record("PURCHASE_CREATED", "PURCHASE", String.valueOf(saved.getId()),
                saved.getPurchaseNo() + " from " + supplier.getCode() + ", total " + saved.getGrandTotal());
        return toResponse(saved);
    }

    /**
     * Posts the receipt. Each line adds its quantity, converted to the material's stock unit, and records the
     * taxable rate per stock unit. Lines are posted in item order so concurrent receipts cannot deadlock.
     */
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public PurchaseResponse receive(Long id) {
        Purchase purchase = find(id);
        if (purchase.getStatus() != PurchaseStatus.DRAFT) {
            throw new BusinessRuleException("Only draft purchases can be received.");
        }

        List<PurchaseItem> lines = new ArrayList<>(purchase.getItems());
        lines.sort(Comparator.comparing((PurchaseItem line) -> itemTypeOf(line).ordinal())
                .thenComparing(line -> itemIdOf(line)));
        for (PurchaseItem line : lines) {
            ItemType type = itemTypeOf(line);
            Long itemId = itemIdOf(line);
            UnitOfMeasure stock = stockUnitOf(line);
            BigDecimal stockQuantity = Values.requireQuantityScale(
                    conversions.toStockUnit(type, itemId, line.getQuantity(), line.getUnit(), stock),
                    "Quantity in " + stock.getCode());
            BigDecimal unitCost = line.getTaxableAmount().divide(stockQuantity, 4, RoundingMode.HALF_UP);
            inventory.record(new MovementCommand(type, itemId, StockMovementType.PURCHASE_RECEIPT, stockQuantity,
                    purchase.getPurchaseNo(), purchase.getId(), line.getId(), unitCost,
                    "Supplier invoice " + purchase.getSupplierInvoiceNo()));
        }

        purchase.setStatus(PurchaseStatus.RECEIVED);
        audit.record("PURCHASE_RECEIVED", "PURCHASE", String.valueOf(id),
                purchase.getPurchaseNo() + ", " + lines.size() + " lines posted to stock");
        return toResponse(purchase);
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public PurchaseResponse cancel(Long id) {
        Purchase purchase = find(id);
        if (purchase.getStatus() != PurchaseStatus.DRAFT) {
            throw new BusinessRuleException("Only draft purchases can be cancelled. A received purchase has already moved stock.");
        }
        purchase.setStatus(PurchaseStatus.CANCELLED);
        audit.record("PURCHASE_CANCELLED", "PURCHASE", String.valueOf(id), purchase.getPurchaseNo());
        return toResponse(purchase);
    }

    private PurchaseItem buildItem(Purchase purchase, PurchaseLineRequest line) {
        if (line.itemType() != ItemType.RAW_MATERIAL && line.itemType() != ItemType.PACKAGING_MATERIAL) {
            throw new FieldValidationException("items", "a purchase line must be a raw or packaging material");
        }
        UnitOfMeasure unit = units.findById(line.unitId())
                .filter(UnitOfMeasure::isActive)
                .orElseThrow(() -> new FieldValidationException("items", "unit " + line.unitId() + " does not exist or is inactive"));
        BigDecimal quantity = Values.requireQuantityScale(line.quantity(), "Quantity");
        BigDecimal unitPrice = line.unitPrice().setScale(4, RoundingMode.HALF_UP);
        if (unitPrice.stripTrailingZeros().scale() > 4) {
            throw new FieldValidationException("items", "unit price supports at most 4 decimal places");
        }

        PurchaseItem item = new PurchaseItem();
        item.setPurchase(purchase);
        item.setQuantity(quantity);
        item.setUnit(unit);
        item.setUnitPrice(unitPrice);
        item.setGstRate(line.gstRate());

        if (line.itemType() == ItemType.RAW_MATERIAL) {
            RawMaterial material = rawMaterials.findById(line.itemId())
                    .orElseThrow(() -> new FieldValidationException("items", "raw material " + line.itemId() + " does not exist"));
            MasterRules.requireActive(material.isActive(), "items", material.getName());
            item.setRawMaterial(material);
            checkConvertible(line.itemType(), material.getId(), unit, material.getUnit());
        } else {
            PackagingMaterial material = packagingMaterials.findById(line.itemId())
                    .orElseThrow(() -> new FieldValidationException("items", "packaging material " + line.itemId() + " does not exist"));
            MasterRules.requireActive(material.isActive(), "items", material.getName());
            item.setPackagingMaterial(material);
            checkConvertible(line.itemType(), material.getId(), unit, material.getUnit());
        }

        // Same rounding as the invoice module: taxable per line, tax on the taxable amount, half up.
        BigDecimal taxable = quantity.multiply(unitPrice).setScale(2, RoundingMode.HALF_UP);
        BigDecimal tax = taxable.multiply(line.gstRate()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        item.setTaxableAmount(taxable);
        item.setTaxAmount(tax);
        item.setLineTotal(taxable.add(tax));
        return item;
    }

    /** Fails early when the unit cannot reach the stock unit, so the problem shows on the purchase, not at receipt. */
    private void checkConvertible(ItemType type, Long itemId, UnitOfMeasure from, UnitOfMeasure stock) {
        conversions.toStockUnit(type, itemId, BigDecimal.ONE, from, stock);
    }

    private UnitOfMeasure stockUnitOf(PurchaseItem line) {
        return line.getRawMaterial() != null ? line.getRawMaterial().getUnit() : line.getPackagingMaterial().getUnit();
    }

    private static ItemType itemTypeOf(PurchaseItem line) {
        return line.getRawMaterial() != null ? ItemType.RAW_MATERIAL : ItemType.PACKAGING_MATERIAL;
    }

    private static Long itemIdOf(PurchaseItem line) {
        return line.getRawMaterial() != null ? line.getRawMaterial().getId() : line.getPackagingMaterial().getId();
    }

    private Purchase find(Long id) {
        return purchases.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Purchase " + id + " was not found."));
    }

    private PurchaseResponse toResponse(Purchase p) {
        List<PurchaseLineResponse> lines = p.getItems().stream().map(this::toLine).toList();
        return new PurchaseResponse(
                p.getId(),
                p.getPurchaseNo(),
                p.getSupplier().getId(),
                p.getSupplier().getName(),
                p.getSupplierInvoiceNo(),
                p.getPurchaseDate(),
                p.getStatus(),
                p.getTaxableTotal(),
                p.getTaxTotal(),
                p.getGrandTotal(),
                p.getNotes(),
                lines);
    }

    private PurchaseLineResponse toLine(PurchaseItem line) {
        boolean raw = line.getRawMaterial() != null;
        return new PurchaseLineResponse(
                line.getId(),
                raw ? ItemType.RAW_MATERIAL : ItemType.PACKAGING_MATERIAL,
                itemIdOf(line),
                raw ? line.getRawMaterial().getCode() : line.getPackagingMaterial().getCode(),
                raw ? line.getRawMaterial().getName() : line.getPackagingMaterial().getName(),
                line.getQuantity(),
                line.getUnit().getCode(),
                line.getUnitPrice(),
                line.getGstRate(),
                line.getTaxableAmount(),
                line.getTaxAmount(),
                line.getLineTotal());
    }
}
