package com.nexora.entity;

import com.nexora.enums.UnitType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "units_of_measure")
@Getter
@Setter
@NoArgsConstructor
public class UnitOfMeasure extends BaseEntity {

    @Column(nullable = false, unique = true, length = 10)
    private String code;

    @Column(nullable = false, length = 50)
    private String name;

    @Enumerated(EnumType.STRING)
    @Column(name = "unit_type", nullable = false, length = 20)
    private UnitType unitType;

    @Column(nullable = false)
    private boolean active = true;

    /**
     * Size of one unit in the base of its dimension: G for MASS, ML for VOLUME, PCS for COUNT.
     * Null when the size depends on the item (packets, cartons). Those need an item unit conversion.
     */
    @Column(name = "base_factor", precision = 18, scale = 6)
    private BigDecimal baseFactor;
}