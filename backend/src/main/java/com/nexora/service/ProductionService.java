package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.production.ProductionRunDtos.CompleteRunRequest;
import com.nexora.dto.production.ProductionRunDtos.LineActualRequest;
import com.nexora.dto.production.ProductionRunDtos.PreviewLine;
import com.nexora.dto.production.ProductionRunDtos.PreviewResponse;
import com.nexora.dto.production.ProductionRunDtos.ProductionRunRequest;
import com.nexora.dto.production.ProductionRunDtos.ProductionRunResponse;
import com.nexora.dto.production.ProductionRunDtos.RunLineResponse;
import com.nexora.entity.BillOfMaterial;
import com.nexora.entity.BomItem;
import com.nexora.entity.PackagingMaterial;
import com.nexora.entity.ProductionRun;
import com.nexora.entity.ProductionRunLine;
import com.nexora.entity.ProductionSettings;
import com.nexora.entity.RawMaterial;
import com.nexora.enums.BomStatus;
import com.nexora.enums.ItemType;
import com.nexora.enums.ProductionRunStatus;
import com.nexora.enums.StockMovementType;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.FieldValidationException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.BillOfMaterialRepository;
import com.nexora.repository.ProductionRunRepository;
import com.nexora.security.Access;
import com.nexora.service.InventoryService.MovementCommand;
import com.nexora.util.ProductionVariance;
import com.nexora.util.Values;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production runs: plan from the active BOM, check availability, then complete with the actual results.
 *
 * <p>Completing a run is one transaction. It locks the run, validates every line, posts each material issue and
 * damaged quantity, posts the good output, and stores the variances. If any step fails, nothing is posted and the run
 * stays open. A completed run cannot be posted again: the status check runs under the run lock, and the stock ledger
 * rejects a duplicate document line.
 */
@Service
public class ProductionService {

    private static final DateTimeFormatter RUN_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS").withZone(ZoneOffset.UTC);
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ProductionRunRepository runs;
    private final BillOfMaterialRepository boms;
    private final InventoryService inventory;
    private final ProductionSettingsService settings;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final CostingService costing;

    public ProductionService(ProductionRunRepository runs,
                             BillOfMaterialRepository boms,
                             InventoryService inventory,
                             ProductionSettingsService settings,
                             CurrentUserService currentUser,
                             AuditService audit,
                             CostingService costing) {
        this.runs = runs;
        this.boms = boms;
        this.inventory = inventory;
        this.settings = settings;
        this.currentUser = currentUser;
        this.audit = audit;
        this.costing = costing;
    }

    /** Runs, newest first. Filters are optional. flaggedOnly returns runs with a yield or consumption alert. */
    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public PageResponse<ProductionRunResponse> list(Long productId, ProductionRunStatus status, LocalDate from,
                                                    LocalDate to, boolean flaggedOnly, Pageable pageable) {
        Specification<ProductionRun> spec = (root, query, cb) -> {
            List<Predicate> conditions = new ArrayList<>();
            if (productId != null) {
                conditions.add(cb.equal(root.get("bom").get("product").get("id"), productId));
            }
            if (status != null) {
                conditions.add(cb.equal(root.get("status"), status));
            }
            if (from != null) {
                conditions.add(cb.greaterThanOrEqualTo(root.get("runDate"), from));
            }
            if (to != null) {
                conditions.add(cb.lessThanOrEqualTo(root.get("runDate"), to));
            }
            if (flaggedOnly) {
                conditions.add(cb.isTrue(root.get("flagged")));
            }
            return cb.and(conditions.toArray(new Predicate[0]));
        };
        return PageResponse.from(runs.findAll(spec, pageable).map(this::toResponse));
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public ProductionRunResponse get(Long id) {
        return toResponse(find(id));
    }

    /** Planned consumption and stock on hand for a BOM and batch count. Moves no stock. */
    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public PreviewResponse preview(Long bomId, BigDecimal batchCount) {
        BillOfMaterial bom = findActiveBom(bomId);
        BigDecimal batches = Values.requireQuantityScale(batchCount, "Batch count");
        List<PreviewLine> lines = new ArrayList<>();
        boolean sufficient = true;
        for (PlannedLine planned : plan(bom, batches)) {
            BigDecimal available = inventory.currentBalance(planned.type(), planned.itemId());
            BigDecimal shortage = planned.planned().subtract(available).max(BigDecimal.ZERO);
            sufficient &= shortage.signum() == 0;
            lines.add(new PreviewLine(planned.type(), planned.itemId(), planned.code(), planned.name(),
                    planned.unitCode(), planned.standard(), planned.planned(), available, shortage));
        }
        return new PreviewResponse(bom.getId(), bom.getVersion(), batches,
                ProductionVariance.expectedOutput(bom.getBatchOutputQuantity(), batches), sufficient, lines);
    }

    /**
     * Plans a run. The run copies the BOM version, the standard and planned quantities of each line, and the
     * tolerances in force now. Later BOM or tolerance changes do not affect it.
     */
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public ProductionRunResponse create(ProductionRunRequest request) {
        BillOfMaterial bom = findActiveBom(request.bomId());
        BigDecimal batches = Values.requireQuantityScale(request.batchCount(), "Batch count");
        ProductionSettings tolerances = settings.current();

        ProductionRun run = new ProductionRun();
        run.setRunNo("RUN-" + RUN_STAMP.format(Instant.now()));
        run.setBom(bom);
        run.setBomVersion(bom.getVersion());
        run.setBatchCount(batches);
        run.setExpectedOutput(ProductionVariance.expectedOutput(bom.getBatchOutputQuantity(), batches));
        run.setRunDate(request.runDate());
        run.setSupervisorName(Values.nullIfBlank(request.supervisorName()));
        run.setStatus(ProductionRunStatus.PLANNED);
        run.setConsumptionTolerancePct(tolerances.getConsumptionTolerancePct());
        run.setYieldTolerancePct(tolerances.getYieldTolerancePct());
        run.setCreatedBy(currentUser.current());

        for (PlannedLine planned : plan(bom, batches)) {
            ProductionRunLine line = new ProductionRunLine();
            line.setProductionRun(run);
            if (planned.type() == ItemType.RAW_MATERIAL) {
                line.setRawMaterial(planned.bomItem().getRawMaterial());
            } else {
                line.setPackagingMaterial(planned.bomItem().getPackagingMaterial());
            }
            line.setUnit(planned.bomItem().getUnit());
            line.setStandardQuantity(planned.standard());
            line.setWastagePercent(planned.bomItem().getWastagePercent());
            line.setPlannedQuantity(planned.planned());
            line.setConsumptionAlert(false);
            run.getLines().add(line);
        }

        ProductionRun saved = runs.save(run);
        audit.recordChange("PRODUCTION_RUN_PLANNED", "PRODUCTION_RUN", String.valueOf(saved.getId()),
                saved.getRunNo() + " for " + bom.getProduct().getSku() + " using BOM version " + bom.getVersion()
                        + ", " + batches.toPlainString() + " batches, expected " + saved.getExpectedOutput().toPlainString(),
                null, AuditSnapshots.productionRun(saved));
        return toResponse(saved);
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public ProductionRunResponse start(Long id) {
        ProductionRun run = findForUpdate(id);
        if (run.getStatus() != ProductionRunStatus.PLANNED) {
            throw new BusinessRuleException("Only planned runs can be started.");
        }
        Map<String, Object> before = AuditSnapshots.productionRun(run);
        run.setStatus(ProductionRunStatus.IN_PROGRESS);
        run.setStartedAt(Instant.now());
        audit.recordChange("PRODUCTION_RUN_STARTED", "PRODUCTION_RUN", String.valueOf(id), run.getRunNo(),
                before, AuditSnapshots.productionRun(run));
        return toResponse(run);
    }

    /**
     * Posts the actual results of a run.
     *
     * <p>For each material, the stock issued is actualIssued. The damaged part is posted as PRODUCTION_WASTAGE and
     * the rest as PRODUCTION_ISSUE. The good output is posted as PRODUCTION_OUTPUT. Variances are stored on the run
     * and on each line. Any error, including a material that is short, rolls back the whole posting.
     */
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public ProductionRunResponse complete(Long id, CompleteRunRequest request) {
        ProductionRun run = findForUpdate(id);
        Map<String, Object> before = AuditSnapshots.productionRun(run);
        if (run.getStatus() != ProductionRunStatus.PLANNED && run.getStatus() != ProductionRunStatus.IN_PROGRESS) {
            throw new BusinessRuleException("Run " + run.getRunNo() + " is " + run.getStatus()
                    + ". Only open runs can be completed, and a run is posted once.");
        }
        BigDecimal good = Values.requireQuantityScale(request.goodOutput(), "Good output");
        BigDecimal labour = requireMoney(request.labourExpense(), "Labour expense");
        BigDecimal gasPower = requireMoney(request.gasPowerExpense(), "Gas expense");
        BigDecimal electricity = requireMoney(orZero(request.electricityExpense()), "Electricity expense");
        BigDecimal otherOverhead = requireMoney(orZero(request.otherOverheadExpense()), "Other overhead expense");
        Map<Long, LineActualRequest> actuals = indexActuals(run, request.lines());

        // Value every material at its weighted average before this run posts anything. The locks are held until commit.
        Map<Long, BigDecimal> unitCosts = costing.valueLines(run, Long.MAX_VALUE);

        List<MovementCommand> postings = new ArrayList<>();
        BigDecimal tolerance = run.getConsumptionTolerancePct();
        boolean flagged = false;
        for (ProductionRunLine line : run.getLines()) {
            LineActualRequest actual = actuals.get(line.getId());
            BigDecimal issued = Values.requireQuantityScale(actual.actualIssued(), "Actual issued for " + codeOf(line));
            BigDecimal damaged = Values.requireQuantityScale(actual.damagedQuantity(), "Damaged for " + codeOf(line));
            if (damaged.compareTo(issued) > 0) {
                throw new BusinessRuleException("Damaged quantity for " + codeOf(line) + " exceeds the quantity issued.");
            }

            line.setActualIssuedQuantity(issued);
            line.setDamagedQuantity(damaged);
            line.setConsumptionVariancePct(ProductionVariance.variancePercent(line.getPlannedQuantity(), issued));
            boolean alert = ProductionVariance.consumptionAlert(line.getPlannedQuantity(), issued, tolerance);
            line.setConsumptionAlert(alert);
            flagged |= alert;

            ItemType type = typeOf(line);
            Long itemId = itemIdOf(line);
            BigDecimal consumed = issued.subtract(damaged);
            if (consumed.signum() > 0) {
                postings.add(new MovementCommand(type, itemId, StockMovementType.PRODUCTION_ISSUE, consumed.negate(),
                        run.getRunNo(), run.getId(), line.getId(), null, "Issued to " + run.getRunNo()));
            }
            if (damaged.signum() > 0) {
                postings.add(new MovementCommand(type, itemId, StockMovementType.PRODUCTION_WASTAGE, damaged.negate(),
                        run.getRunNo(), run.getId(), line.getId(), null, "Damaged or wasted in " + run.getRunNo()));
            }
        }

        if (good.signum() > 0) {
            // The output line uses the run id as its source line, so one run has at most one output posting.
            postings.add(new MovementCommand(ItemType.FINISHED_PRODUCT, run.getBom().getProduct().getId(),
                    StockMovementType.PRODUCTION_OUTPUT, good, run.getRunNo(), run.getId(), run.getId(), null,
                    "Good output of " + run.getRunNo()));
        }

        BigDecimal yieldVariance = ProductionVariance.variancePercent(run.getExpectedOutput(), good);
        boolean yieldAlert = ProductionVariance.yieldAlert(run.getExpectedOutput(), good, run.getYieldTolerancePct());
        flagged |= yieldAlert;

        // Lock in item order, so two runs that use the same materials cannot deadlock.
        postings.sort(Comparator.comparing((MovementCommand c) -> c.itemType().ordinal())
                .thenComparing(MovementCommand::itemId));
        for (MovementCommand posting : postings) {
            inventory.record(posting);
        }

        run.setProducedQuantity(good);
        run.setLabourExpense(labour);
        run.setGasPowerExpense(gasPower);
        run.setElectricityExpense(electricity);
        run.setOtherOverheadExpense(otherOverhead);
        run.setYieldVariancePct(yieldVariance);
        run.setFlagged(flagged);
        run.setStatus(ProductionRunStatus.COMPLETED);
        if (run.getStartedAt() == null) {
            run.setStartedAt(Instant.now());
        }
        run.setCompletedAt(Instant.now());
        costing.snapshot(run, unitCosts, CostingService.WEIGHTED_AVERAGE);
        Map<String, Object> after = AuditSnapshots.productionRun(run);
        after.put("lines", AuditSnapshots.runLines(run));
        audit.recordChange("PRODUCTION_RUN_COMPLETED", "PRODUCTION_RUN", String.valueOf(id),
                run.getRunNo() + ": good output " + good.toPlainString() + " against expected "
                        + run.getExpectedOutput().toPlainString() + ", yield variance "
                        + (yieldVariance == null ? "n/a" : yieldVariance.toPlainString() + "%")
                        + (flagged ? " (flagged)" : ""),
                before, after);
        return toResponse(run);
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public ProductionRunResponse cancel(Long id) {
        ProductionRun run = findForUpdate(id);
        if (run.getStatus() != ProductionRunStatus.PLANNED && run.getStatus() != ProductionRunStatus.IN_PROGRESS) {
            throw new BusinessRuleException("Only open runs can be cancelled. Completed runs have already moved stock.");
        }
        Map<String, Object> before = AuditSnapshots.productionRun(run);
        run.setStatus(ProductionRunStatus.CANCELLED);
        audit.recordChange("PRODUCTION_RUN_CANCELLED", "PRODUCTION_RUN", String.valueOf(id), run.getRunNo(),
                before, AuditSnapshots.productionRun(run));
        return toResponse(run);
    }

    /** Checks the actuals cover every run line exactly once and nothing else. */
    private static Map<Long, LineActualRequest> indexActuals(ProductionRun run, List<LineActualRequest> lines) {
        Set<Long> runLines = new HashSet<>();
        run.getLines().forEach(line -> runLines.add(line.getId()));
        Map<Long, LineActualRequest> byLine = new HashMap<>();
        for (LineActualRequest line : lines) {
            if (!runLines.contains(line.lineId())) {
                throw new FieldValidationException("lines", "line " + line.lineId() + " does not belong to this run");
            }
            if (byLine.put(line.lineId(), line) != null) {
                throw new FieldValidationException("lines", "line " + line.lineId() + " appears more than once");
            }
        }
        if (byLine.size() != runLines.size()) {
            throw new FieldValidationException("lines", "enter the actual issue for every material on the run");
        }
        return byLine;
    }

    private static BigDecimal orZero(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    private static BigDecimal requireMoney(BigDecimal value, String field) {
        if (value == null || value.stripTrailingZeros().scale() > 2) {
            throw new BusinessRuleException(field + " supports at most 2 decimal places.");
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    /** One material of a planned run. */
    private record PlannedLine(BomItem bomItem, ItemType type, Long itemId, String code, String name, String unitCode,
                               BigDecimal standard, BigDecimal planned) {
    }

    /** Standard and planned quantity for every BOM line, for a batch count. */
    private static List<PlannedLine> plan(BillOfMaterial bom, BigDecimal batches) {
        List<PlannedLine> lines = new ArrayList<>();
        for (BomItem item : bom.getItems()) {
            BigDecimal standard = ProductionVariance.standardQuantity(item.getQuantity(), batches);
            BigDecimal planned = ProductionVariance.plannedQuantity(standard, item.getWastagePercent());
            if (item.getRawMaterial() != null) {
                RawMaterial material = item.getRawMaterial();
                lines.add(new PlannedLine(item, ItemType.RAW_MATERIAL, material.getId(), material.getCode(),
                        material.getName(), material.getUnit().getCode(), standard, planned));
            } else {
                PackagingMaterial material = item.getPackagingMaterial();
                lines.add(new PlannedLine(item, ItemType.PACKAGING_MATERIAL, material.getId(), material.getCode(),
                        material.getName(), material.getUnit().getCode(), standard, planned));
            }
        }
        return lines;
    }

    private BillOfMaterial findActiveBom(Long bomId) {
        BillOfMaterial bom = boms.findById(bomId)
                .orElseThrow(() -> new FieldValidationException("bomId", "BOM " + bomId + " does not exist"));
        if (bom.getStatus() != BomStatus.ACTIVE) {
            throw new BusinessRuleException("Runs use the active BOM version. BOM " + bom.getProduct().getSku()
                    + " version " + bom.getVersion() + " is not active.");
        }
        return bom;
    }

    private ProductionRun find(Long id) {
        return runs.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Production run " + id + " was not found."));
    }

    private ProductionRun findForUpdate(Long id) {
        return runs.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Production run " + id + " was not found."));
    }

    private static ItemType typeOf(ProductionRunLine line) {
        return line.getRawMaterial() != null ? ItemType.RAW_MATERIAL : ItemType.PACKAGING_MATERIAL;
    }

    private static Long itemIdOf(ProductionRunLine line) {
        return line.getRawMaterial() != null ? line.getRawMaterial().getId() : line.getPackagingMaterial().getId();
    }

    private static String codeOf(ProductionRunLine line) {
        return line.getRawMaterial() != null ? line.getRawMaterial().getCode() : line.getPackagingMaterial().getCode();
    }

    private ProductionRunResponse toResponse(ProductionRun run) {
        BillOfMaterial bom = run.getBom();
        boolean completed = run.getStatus() == ProductionRunStatus.COMPLETED;
        BigDecimal expenses = run.getLabourExpense().add(run.getGasPowerExpense())
                .add(run.getElectricityExpense()).add(run.getOtherOverheadExpense());
        List<RunLineResponse> lines = run.getLines().stream().map(this::toLine).toList();
        return new ProductionRunResponse(
                run.getId(),
                run.getRunNo(),
                bom.getProduct().getId(),
                bom.getProduct().getSku(),
                bom.getProduct().getName(),
                bom.getId(),
                run.getBomVersion(),
                bom.getBatchOutputQuantity(),
                run.getBatchCount(),
                run.getExpectedOutput(),
                completed ? run.getProducedQuantity() : null,
                completed ? run.getYieldVariancePct() : null,
                completed && ProductionVariance.yieldAlert(run.getExpectedOutput(), run.getProducedQuantity(),
                        run.getYieldTolerancePct()),
                run.getConsumptionTolerancePct(),
                run.getYieldTolerancePct(),
                run.getLabourExpense(),
                run.getGasPowerExpense(),
                completed ? ProductionVariance.costPerGoodUnit(expenses, run.getProducedQuantity()) : null,
                run.getRunDate(),
                run.getSupervisorName(),
                run.getStatus(),
                run.isFlagged(),
                run.getStartedAt(),
                run.getCompletedAt(),
                lines);
    }

    private RunLineResponse toLine(ProductionRunLine line) {
        ItemType type = typeOf(line);
        boolean raw = type == ItemType.RAW_MATERIAL;
        BigDecimal issued = line.getActualIssuedQuantity();
        BigDecimal damaged = line.getDamagedQuantity();
        return new RunLineResponse(
                line.getId(),
                type,
                itemIdOf(line),
                codeOf(line),
                raw ? line.getRawMaterial().getName() : line.getPackagingMaterial().getName(),
                line.getUnit().getCode(),
                line.getStandardQuantity(),
                line.getWastagePercent(),
                line.getPlannedQuantity(),
                issued,
                damaged,
                issued == null ? null : issued.subtract(damaged),
                line.getConsumptionVariancePct(),
                line.isConsumptionAlert());
    }
}
