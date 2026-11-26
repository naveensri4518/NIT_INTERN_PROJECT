package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.costing.CostingDtos.BackfillResponse;
import com.nexora.dto.costing.CostingDtos.CostedMaterial;
import com.nexora.dto.costing.CostingDtos.ProductProfitability;
import com.nexora.dto.costing.CostingDtos.RunCostDetail;
import com.nexora.dto.costing.CostingDtos.RunCostSummary;
import com.nexora.entity.PackagingMaterial;
import com.nexora.entity.Product;
import com.nexora.entity.ProductionRun;
import com.nexora.entity.ProductionRunLine;
import com.nexora.entity.RawMaterial;
import com.nexora.entity.StockMovement;
import com.nexora.enums.ItemType;
import com.nexora.enums.ProductionRunStatus;
import com.nexora.enums.StockSourceType;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.ProductionRunRepository;
import com.nexora.repository.StockMovementRepository;
import com.nexora.security.Access;
import com.nexora.util.ProductCosting;
import com.nexora.util.WeightedAverageCosting;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Product costing. A completed run is costed once, when it is posted. Each material it consumes is valued at the
 * weighted average cost of that material at that moment. The run stores the rate, the cost of each line and the
 * overheads, so later purchases do not change it.
 *
 * <p>Weighted average is the moving average of the item's ledger: opening stock and receipts add quantity and value,
 * and issues take value out at the average in force. Ledger rows are replayed in id order. The replay uses only the
 * rows that were posted before the run's own postings, so a run is costed at the rate in force when it ran.
 */
@Service
public class CostingService {

    /** Cost method stored on runs costed when they were posted. */
    public static final String WEIGHTED_AVERAGE = "WEIGHTED_AVERAGE";
    /**
     * Cost method stored on runs costed by the backfill. The rate is the same as at posting time. The selling price
     * is the current product price, because the price in force at posting was not recorded.
     */
    public static final String WEIGHTED_AVERAGE_BACKFILLED = "WEIGHTED_AVERAGE_BACKFILLED";

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ProductionRunRepository productionRuns;
    private final StockMovementRepository movements;
    private final InventoryService inventory;
    private final AuditService audit;

    public CostingService(ProductionRunRepository productionRuns,
                          StockMovementRepository movements,
                          InventoryService inventory,
                          AuditService audit) {
        this.productionRuns = productionRuns;
        this.movements = movements;
        this.inventory = inventory;
        this.audit = audit;
    }

    /**
     * Locks every material on the run, then returns the weighted average rate of each run line. Only ledger rows with
     * an id below beforeMovementId are counted. Call this before the run posts its own stock. The locks keep the rates
     * stable until the transaction ends.
     *
     * @return rate per run line id
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public Map<Long, BigDecimal> valueLines(ProductionRun run, long beforeMovementId) {
        List<Material> materials = materialsOf(run);
        for (Material material : materials) {
            inventory.lockForCosting(material.type(), material.itemId());
        }
        Map<Long, BigDecimal> rates = new HashMap<>();
        for (Material material : materials) {
            rates.put(material.lineId(), rateBefore(material, beforeMovementId));
        }
        return rates;
    }

    /**
     * Stores the cost on the run and on each line. The run must already hold its actual issue, good output, labour,
     * gas, electricity and other overheads, and unitCosts must come from valueLines.
     */
    public void snapshot(ProductionRun run, Map<Long, BigDecimal> unitCosts, String method) {
        BigDecimal raw = BigDecimal.ZERO.setScale(2);
        BigDecimal packaging = BigDecimal.ZERO.setScale(2);
        for (ProductionRunLine line : run.getLines()) {
            BigDecimal rate = unitCosts.get(line.getId());
            if (rate == null) {
                throw new IllegalStateException("No unit cost was valued for run line " + line.getId());
            }
            BigDecimal cost = ProductCosting.lineCost(line.getActualIssuedQuantity(), rate);
            line.setUnitCostApplied(rate);
            line.setMaterialCost(cost);
            if (line.getRawMaterial() != null) {
                raw = raw.add(cost);
            } else {
                packaging = packaging.add(cost);
            }
        }
        BigDecimal overheads = run.getLabourExpense()
                .add(run.getGasPowerExpense())
                .add(run.getElectricityExpense())
                .add(run.getOtherOverheadExpense());
        BigDecimal total = raw.add(packaging).add(overheads);

        run.setRawMaterialCost(raw);
        run.setPackagingCost(packaging);
        run.setTotalRunCost(total);
        run.setCostPerPacket(ProductCosting.costPerPacket(total, run.getProducedQuantity()));
        run.setSellingPriceSnapshot(run.getBom().getProduct().getSellingPrice());
        run.setCostingMethod(method);
        run.setCostedAt(Instant.now());
    }

    /**
     * Costs every completed run that has no snapshot. This covers runs completed before the costing migration. Each run
     * is valued from the ledger rows posted before its first posting, which gives the same rates it would have had
     * when it ran.
     */
    @PreAuthorize(Access.ADMIN)
    @Transactional
    public BackfillResponse backfill() {
        Specification<ProductionRun> uncosted = (root, query, cb) -> cb.and(
                cb.equal(root.get("status"), ProductionRunStatus.COMPLETED),
                cb.isNull(root.get("costedAt")));
        List<ProductionRun> pending = productionRuns.findAll(uncosted, Sort.by("id"));

        int costed = 0;
        for (ProductionRun candidate : pending) {
            ProductionRun run = productionRuns.findByIdForUpdate(candidate.getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Production run " + candidate.getId() + " was not found."));
            if (run.getCostedAt() != null) {
                continue;
            }
            Long firstPosting = movements.findFirstIdBySource(StockSourceType.PRODUCTION_RUN, run.getId());
            long cutoff = firstPosting == null ? Long.MAX_VALUE : firstPosting;
            Map<Long, BigDecimal> unitCosts = valueLines(run, cutoff);
            snapshot(run, unitCosts, WEIGHTED_AVERAGE_BACKFILLED);
            costed++;
        }
        audit.record("PRODUCTION_RUNS_COSTED", "PRODUCTION_RUN", "backfill",
                costed + " completed run(s) costed from the ledger");
        return new BackfillResponse(costed);
    }

    /** Completed runs, newest first, with their cost summary. Filters are optional. */
    @PreAuthorize(Access.COSTING_READERS)
    @Transactional(readOnly = true)
    public PageResponse<RunCostSummary> runs(Long productId, LocalDate from, LocalDate to, Pageable pageable) {
        return PageResponse.from(productionRuns.findAll(completedRuns(productId, from, to), pageable)
                .map(this::summary));
    }

    /** One completed run, with each material's rate and cost and the overheads. */
    @PreAuthorize(Access.COSTING_READERS)
    @Transactional(readOnly = true)
    public RunCostDetail detail(Long runId) {
        ProductionRun run = productionRuns.findById(runId)
                .filter(r -> r.getStatus() == ProductionRunStatus.COMPLETED)
                .orElseThrow(() -> new ResourceNotFoundException("Completed production run " + runId + " was not found."));
        List<CostedMaterial> materials = run.getLines().stream().map(this::costedMaterial).toList();
        return new RunCostDetail(summary(run), run.getLabourExpense(), run.getGasPowerExpense(),
                run.getElectricityExpense(), run.getOtherOverheadExpense(), materials);
    }

    /** Profitability of each product over the costed runs in the date range. */
    @PreAuthorize(Access.COSTING_READERS)
    @Transactional(readOnly = true)
    public List<ProductProfitability> products(LocalDate from, LocalDate to) {
        Map<Long, ProductAccumulator> byProduct = new TreeMap<>();
        for (ProductionRun run : productionRuns.findAll(completedRuns(null, from, to), Sort.by("id"))) {
            if (run.getCostedAt() == null) {
                continue;
            }
            Product product = run.getBom().getProduct();
            byProduct.computeIfAbsent(product.getId(), id -> new ProductAccumulator(product)).add(run);
        }
        return byProduct.values().stream()
                .map(ProductAccumulator::toResponse)
                .sorted(Comparator.comparing(ProductProfitability::productSku))
                .toList();
    }

    // ----- Internals -----------------------------------------------------------

    /** Weighted average rate of one material from the ledger rows with id below beforeMovementId. */
    private BigDecimal rateBefore(Material material, long beforeMovementId) {
        WeightedAverageCosting average = new WeightedAverageCosting(material.standardCost());
        for (StockMovement row : historyOf(material.type(), material.itemId())) {
            if (row.getId() >= beforeMovementId) {
                break;
            }
            average.apply(row.getQuantity(), row.getUnitCost());
        }
        return average.rate();
    }

    /** Ledger rows of one material, in id order. */
    private List<StockMovement> historyOf(ItemType type, Long itemId) {
        List<StockMovement> rows = switch (type) {
            case RAW_MATERIAL -> movements.findByRawMaterialIdOrderByRecordedAtAscIdAsc(itemId);
            case PACKAGING_MATERIAL -> movements.findByPackagingMaterialIdOrderByRecordedAtAscIdAsc(itemId);
            case FINISHED_PRODUCT -> throw new IllegalArgumentException("Finished products are not valued from the ledger.");
        };
        return rows.stream().sorted(Comparator.comparing(StockMovement::getId)).toList();
    }

    /** Materials of a run, in the same order stock postings use, so the locks cannot deadlock. */
    private static List<Material> materialsOf(ProductionRun run) {
        List<Material> materials = new ArrayList<>();
        for (ProductionRunLine line : run.getLines()) {
            if (line.getRawMaterial() != null) {
                RawMaterial raw = line.getRawMaterial();
                materials.add(new Material(line.getId(), ItemType.RAW_MATERIAL, raw.getId(), raw.getStandardCost()));
            } else {
                PackagingMaterial packaging = line.getPackagingMaterial();
                materials.add(new Material(line.getId(), ItemType.PACKAGING_MATERIAL, packaging.getId(),
                        packaging.getStandardCost()));
            }
        }
        materials.sort(Comparator.comparing((Material m) -> m.type().ordinal()).thenComparing(Material::itemId));
        return materials;
    }

    private Specification<ProductionRun> completedRuns(Long productId, LocalDate from, LocalDate to) {
        return (root, query, cb) -> {
            List<Predicate> conditions = new ArrayList<>();
            conditions.add(cb.equal(root.get("status"), ProductionRunStatus.COMPLETED));
            if (productId != null) {
                conditions.add(cb.equal(root.get("bom").get("product").get("id"), productId));
            }
            if (from != null) {
                conditions.add(cb.greaterThanOrEqualTo(root.get("runDate"), from));
            }
            if (to != null) {
                conditions.add(cb.lessThanOrEqualTo(root.get("runDate"), to));
            }
            return cb.and(conditions.toArray(new Predicate[0]));
        };
    }

    private RunCostSummary summary(ProductionRun run) {
        Product product = run.getBom().getProduct();
        boolean costed = run.getCostedAt() != null;
        BigDecimal overheads = run.getLabourExpense()
                .add(run.getGasPowerExpense())
                .add(run.getElectricityExpense())
                .add(run.getOtherOverheadExpense());
        BigDecimal price = run.getSellingPriceSnapshot();
        BigDecimal perPacket = run.getCostPerPacket();
        return new RunCostSummary(
                run.getId(),
                run.getRunNo(),
                product.getId(),
                product.getSku(),
                product.getName(),
                run.getRunDate(),
                run.getStatus(),
                costed,
                run.getProducedQuantity(),
                run.getRawMaterialCost(),
                run.getPackagingCost(),
                costed ? overheads : null,
                run.getTotalRunCost(),
                perPacket,
                price,
                ProductCosting.marginPerPacket(price, perPacket),
                ProductCosting.marginPercent(price, perPacket),
                run.getCostingMethod(),
                run.getCostedAt());
    }

    private CostedMaterial costedMaterial(ProductionRunLine line) {
        if (line.getRawMaterial() != null) {
            RawMaterial raw = line.getRawMaterial();
            return new CostedMaterial(line.getId(), ItemType.RAW_MATERIAL, raw.getId(), raw.getCode(), raw.getName(),
                    line.getUnit().getCode(), line.getActualIssuedQuantity(), line.getDamagedQuantity(),
                    line.getUnitCostApplied(), line.getMaterialCost());
        }
        PackagingMaterial packaging = line.getPackagingMaterial();
        return new CostedMaterial(line.getId(), ItemType.PACKAGING_MATERIAL, packaging.getId(), packaging.getCode(),
                packaging.getName(), line.getUnit().getCode(), line.getActualIssuedQuantity(),
                line.getDamagedQuantity(), line.getUnitCostApplied(), line.getMaterialCost());
    }

    /** A material of a run, with the standard cost used when it has no stock on hand. */
    private record Material(Long lineId, ItemType type, Long itemId, BigDecimal standardCost) {
    }

    /** Totals of one product over its costed runs. */
    private static final class ProductAccumulator {
        private final Product product;
        private long runs;
        private BigDecimal goodPackets = BigDecimal.ZERO;
        private BigDecimal totalCost = BigDecimal.ZERO;
        private BigDecimal revenue = BigDecimal.ZERO;

        ProductAccumulator(Product product) {
            this.product = product;
        }

        void add(ProductionRun run) {
            runs++;
            goodPackets = goodPackets.add(run.getProducedQuantity());
            totalCost = totalCost.add(run.getTotalRunCost());
            revenue = revenue.add(run.getSellingPriceSnapshot().multiply(run.getProducedQuantity()));
        }

        ProductProfitability toResponse() {
            BigDecimal margin = revenue.subtract(totalCost).setScale(2, RoundingMode.HALF_UP);
            BigDecimal percent = revenue.signum() == 0
                    ? null
                    : margin.multiply(HUNDRED).divide(revenue, 2, RoundingMode.HALF_UP);
            return new ProductProfitability(
                    product.getId(),
                    product.getSku(),
                    product.getName(),
                    runs,
                    goodPackets,
                    totalCost,
                    ProductCosting.costPerPacket(totalCost, goodPackets),
                    product.getSellingPrice(),
                    revenue.setScale(2, RoundingMode.HALF_UP),
                    margin,
                    percent);
        }
    }
}
