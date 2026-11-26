package com.nexora.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * One material of a production run. The standard and planned quantities are copied from the BOM when the run is
 * planned. The actual issue, damage and variance are filled in when the run is completed.
 * Exactly one of rawMaterial or packagingMaterial is set.
 */
@Entity
@Table(name = "production_run_lines")
@Getter
@Setter
@NoArgsConstructor
public class ProductionRunLine extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "production_run_id", nullable = false)
    private ProductionRun productionRun;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "raw_material_id")
    private RawMaterial rawMaterial;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "packaging_material_id")
    private PackagingMaterial packagingMaterial;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unit_id", nullable = false)
    private UnitOfMeasure unit;

    /** BOM quantity for the batch count, before wastage allowance. */
    @Column(name = "standard_quantity", nullable = false, precision = 15, scale = 3)
    private BigDecimal standardQuantity;

    @Column(name = "wastage_percent", nullable = false, precision = 5, scale = 2)
    private BigDecimal wastagePercent = BigDecimal.ZERO;

    @Column(name = "planned_quantity", nullable = false, precision = 15, scale = 3)
    private BigDecimal plannedQuantity;

    /** Total quantity taken from stock for this line, including damaged units. */
    @Column(name = "actual_issued_quantity", precision = 15, scale = 3)
    private BigDecimal actualIssuedQuantity;

    /** Part of the issue that was damaged or wasted. It is posted as PRODUCTION_WASTAGE. */
    @Column(name = "damaged_quantity", precision = 15, scale = 3)
    private BigDecimal damagedQuantity;

    @Column(name = "consumption_variance_pct", precision = 9, scale = 2)
    private BigDecimal consumptionVariancePct;

    /** Weighted average cost per stock unit at the time the run consumed this material. */
    @Column(name = "unit_cost_applied", precision = 15, scale = 4)
    private BigDecimal unitCostApplied;

    /** Cost of the material consumed by the run, including damaged units: actual issued × unitCostApplied. */
    @Column(name = "material_cost", precision = 15, scale = 2)
    private BigDecimal materialCost;

    @Column(name = "consumption_alert", nullable = false)
    private boolean consumptionAlert;
}