package com.nexora.entity;

import com.nexora.enums.ProductionRunStatus;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One production batch. The run keeps the BOM version it was planned with, so a later BOM change never rewrites
 * its history. Quantities planned at creation are copied to the lines, and the actual results are added when the run
 * is completed.
 */
@Entity
@Table(name = "production_runs")
@Getter
@Setter
@NoArgsConstructor
public class ProductionRun extends BaseEntity {

    @Column(name = "run_no", nullable = false, unique = true, length = 30)
    private String runNo;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "bom_id", nullable = false)
    private BillOfMaterial bom;

    /** Version of the BOM at planning time. Stored separately so the history reads correctly even if the BOM changes. */
    @Column(name = "bom_version", nullable = false)
    private int bomVersion;

    @Column(name = "batch_count", nullable = false, precision = 15, scale = 3)
    private BigDecimal batchCount;

    @Column(name = "expected_output", nullable = false, precision = 15, scale = 3)
    private BigDecimal expectedOutput;

    /** Actual good output. Set when the run is completed. */
    @Column(name = "produced_quantity", nullable = false, precision = 15, scale = 3)
    private BigDecimal producedQuantity = BigDecimal.ZERO;

    @Column(name = "run_date", nullable = false)
    private LocalDate runDate;

    @Column(name = "supervisor_name", length = 120)
    private String supervisorName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private ProductionRunStatus status = ProductionRunStatus.PLANNED;

    @Column(name = "started_at")
    private Instant startedAt;

    @Column(name = "completed_at")
    private Instant completedAt;

    @Column(name = "labour_expense", nullable = false, precision = 15, scale = 2)
    private BigDecimal labourExpense = BigDecimal.ZERO;

    /** Gas. The column keeps its original name from before electricity and other overheads were split out. */
    @Column(name = "gas_power_expense", nullable = false, precision = 15, scale = 2)
    private BigDecimal gasPowerExpense = BigDecimal.ZERO;

    @Column(name = "electricity_expense", nullable = false, precision = 15, scale = 2)
    private BigDecimal electricityExpense = BigDecimal.ZERO;

    @Column(name = "other_overhead_expense", nullable = false, precision = 15, scale = 2)
    private BigDecimal otherOverheadExpense = BigDecimal.ZERO;

    /** Snapshot of the run cost. All of these are set together when the run is costed (see CostingService). */
    @Column(name = "costing_method", length = 40)
    private String costingMethod;

    @Column(name = "costed_at")
    private Instant costedAt;

    @Column(name = "raw_material_cost", precision = 15, scale = 2)
    private BigDecimal rawMaterialCost;

    @Column(name = "packaging_cost", precision = 15, scale = 2)
    private BigDecimal packagingCost;

    @Column(name = "total_run_cost", precision = 15, scale = 2)
    private BigDecimal totalRunCost;

    @Column(name = "cost_per_packet", precision = 15, scale = 4)
    private BigDecimal costPerPacket;

    /** Selling price of the product when the run was costed. Later price changes do not alter it. */
    @Column(name = "selling_price_snapshot", precision = 15, scale = 2)
    private BigDecimal sellingPriceSnapshot;

    @Column(name = "consumption_tolerance_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal consumptionTolerancePct;

    @Column(name = "yield_tolerance_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal yieldTolerancePct;

    @Column(name = "yield_variance_pct", precision = 9, scale = 2)
    private BigDecimal yieldVariancePct;

    /** True when any variance on the run exceeded its tolerance. */
    @Column(nullable = false)
    private boolean flagged;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "created_by", nullable = false)
    private User createdBy;

    @OneToMany(mappedBy = "productionRun", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<ProductionRunLine> lines = new ArrayList<>();
}
