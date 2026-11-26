package com.nexora.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Single row of production tolerances. A run copies the values in force when it is planned. */
@Entity
@Table(name = "production_settings")
@Getter
@Setter
@NoArgsConstructor
public class ProductionSettings {

    public static final int SINGLETON_ID = 1;

    @Id
    private Integer id = SINGLETON_ID;

    @Column(name = "consumption_tolerance_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal consumptionTolerancePct;

    @Column(name = "yield_tolerance_pct", nullable = false, precision = 5, scale = 2)
    private BigDecimal yieldTolerancePct;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "updated_by")
    private User updatedBy;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}