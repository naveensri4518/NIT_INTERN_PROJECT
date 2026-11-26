package com.nexora.service;

import com.nexora.dto.production.ProductionReportDtos.FlaggedRun;
import com.nexora.dto.production.ProductionReportDtos.MaterialSummary;
import com.nexora.dto.production.ProductionReportDtos.ProductSummary;
import com.nexora.dto.production.ProductionReportDtos.ProductionReportResponse;
import com.nexora.entity.ProductionRun;
import com.nexora.entity.ProductionRunLine;
import com.nexora.enums.ItemType;
import com.nexora.enums.ProductionRunStatus;
import com.nexora.repository.ProductionRunRepository;
import com.nexora.security.Access;
import com.nexora.util.ProductionVariance;
import jakarta.persistence.criteria.Predicate;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Production report over completed runs in a date range. Each product shows its yield against the expected output,
 * the consumption of every material against plan, the damaged quantities, and the expense per good unit.
 * Runs that raised an alert are listed with their alerts.
 */
@Service
public class ProductionReportService {

    private final ProductionRunRepository runs;

    public ProductionReportService(ProductionRunRepository runs) {
        this.runs = runs;
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public ProductionReportResponse report(LocalDate from, LocalDate to, Long productId) {
        Specification<ProductionRun> spec = (root, query, cb) -> {
            List<Predicate> conditions = new ArrayList<>();
            conditions.add(cb.equal(root.get("status"), ProductionRunStatus.COMPLETED));
            if (from != null) {
                conditions.add(cb.greaterThanOrEqualTo(root.get("runDate"), from));
            }
            if (to != null) {
                conditions.add(cb.lessThanOrEqualTo(root.get("runDate"), to));
            }
            if (productId != null) {
                conditions.add(cb.equal(root.get("bom").get("product").get("id"), productId));
            }
            return cb.and(conditions.toArray(new Predicate[0]));
        };
        List<ProductionRun> completed = runs.findAll(spec);

        Map<Long, List<ProductionRun>> byProduct = new LinkedHashMap<>();
        completed.stream()
                .sorted(Comparator.comparing((ProductionRun r) -> r.getBom().getProduct().getSku())
                        .thenComparing(ProductionRun::getRunDate))
                .forEach(run -> byProduct.computeIfAbsent(run.getBom().getProduct().getId(), k -> new ArrayList<>()).add(run));

        List<ProductSummary> products = new ArrayList<>();
        for (List<ProductionRun> group : byProduct.values()) {
            products.add(summarise(group));
        }

        List<FlaggedRun> flagged = completed.stream()
                .filter(ProductionRun::isFlagged)
                .map(this::flaggedRun)
                .toList();

        return new ProductionReportResponse(from, to, completed.size(), flagged.size(), products, flagged);
    }

    private ProductSummary summarise(List<ProductionRun> group) {
        ProductionRun first = group.get(0);
        BigDecimal expected = BigDecimal.ZERO;
        BigDecimal good = BigDecimal.ZERO;
        BigDecimal expenses = BigDecimal.ZERO;
        Map<String, MaterialAccumulator> materials = new LinkedHashMap<>();
        for (ProductionRun run : group) {
            expected = expected.add(run.getExpectedOutput());
            good = good.add(run.getProducedQuantity());
            expenses = expenses.add(run.getLabourExpense()).add(run.getGasPowerExpense())
                    .add(run.getElectricityExpense()).add(run.getOtherOverheadExpense());
            for (ProductionRunLine line : run.getLines()) {
                materials.computeIfAbsent(materialKey(line), k -> new MaterialAccumulator(line)).add(line);
            }
        }
        List<MaterialSummary> materialSummaries = materials.values().stream()
                .map(MaterialAccumulator::toSummary)
                .toList();
        return new ProductSummary(
                first.getBom().getProduct().getId(),
                first.getBom().getProduct().getSku(),
                first.getBom().getProduct().getName(),
                group.size(),
                expected,
                good,
                ProductionVariance.variancePercent(expected, good),
                expenses,
                ProductionVariance.costPerGoodUnit(expenses, good),
                materialSummaries);
    }

    private FlaggedRun flaggedRun(ProductionRun run) {
        List<String> consumptionAlerts = new ArrayList<>();
        for (ProductionRunLine line : run.getLines()) {
            if (line.isConsumptionAlert()) {
                consumptionAlerts.add(codeOf(line) + " " + formatPercent(line.getConsumptionVariancePct()));
            }
        }
        return new FlaggedRun(
                run.getId(),
                run.getRunNo(),
                run.getBom().getProduct().getSku(),
                run.getRunDate(),
                run.getYieldVariancePct(),
                ProductionVariance.yieldAlert(run.getExpectedOutput(), run.getProducedQuantity(), run.getYieldTolerancePct()),
                consumptionAlerts);
    }

    private static String materialKey(ProductionRunLine line) {
        return (line.getRawMaterial() != null ? ItemType.RAW_MATERIAL : ItemType.PACKAGING_MATERIAL) + ":" + itemIdOf(line);
    }

    private static Long itemIdOf(ProductionRunLine line) {
        return line.getRawMaterial() != null ? line.getRawMaterial().getId() : line.getPackagingMaterial().getId();
    }

    private static String codeOf(ProductionRunLine line) {
        return line.getRawMaterial() != null ? line.getRawMaterial().getCode() : line.getPackagingMaterial().getCode();
    }

    private static String formatPercent(BigDecimal value) {
        return value == null ? "n/a" : (value.signum() > 0 ? "+" : "") + value.toPlainString() + "%";
    }

    /** Totals for one material across the runs of one product. */
    private static final class MaterialAccumulator {
        private final ItemType type;
        private final Long itemId;
        private final String code;
        private final String name;
        private final String unitCode;
        private BigDecimal planned = BigDecimal.ZERO;
        private BigDecimal actual = BigDecimal.ZERO;
        private BigDecimal damaged = BigDecimal.ZERO;
        private long alertRuns;

        MaterialAccumulator(ProductionRunLine line) {
            this.type = line.getRawMaterial() != null ? ItemType.RAW_MATERIAL : ItemType.PACKAGING_MATERIAL;
            this.itemId = itemIdOf(line);
            this.code = codeOf(line);
            this.name = line.getRawMaterial() != null ? line.getRawMaterial().getName() : line.getPackagingMaterial().getName();
            this.unitCode = line.getUnit().getCode();
        }

        void add(ProductionRunLine line) {
            planned = planned.add(line.getPlannedQuantity());
            if (line.getActualIssuedQuantity() != null) {
                actual = actual.add(line.getActualIssuedQuantity());
                damaged = damaged.add(line.getDamagedQuantity());
            }
            if (line.isConsumptionAlert()) {
                alertRuns++;
            }
        }

        MaterialSummary toSummary() {
            return new MaterialSummary(type, itemId, code, name, unitCode, planned, actual, damaged,
                    ProductionVariance.variancePercent(planned, actual), alertRuns);
        }
    }
}
