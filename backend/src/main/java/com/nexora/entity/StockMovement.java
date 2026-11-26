package com.nexora.entity;

import com.nexora.enums.StockMovementType;
import com.nexora.enums.StockSourceType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.hibernate.annotations.Immutable;

/**
 * One row of the append-only stock ledger. Exactly one of rawMaterial, packagingMaterial or product is set.
 * The quantity is signed: positive adds stock, negative removes it.
 * Rows are immutable in JPA and blocked by database triggers, so balances are always reproducible.
 */
@Entity
@Table(name = "stock_movements")
@Immutable
@Getter
@Setter
@NoArgsConstructor
public class StockMovement {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "raw_material_id")
    private RawMaterial rawMaterial;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "packaging_material_id")
    private PackagingMaterial packagingMaterial;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id")
    private Product product;

    @Enumerated(EnumType.STRING)
    @Column(name = "movement_type", nullable = false, length = 30)
    private StockMovementType movementType;

    @Column(nullable = false, precision = 15, scale = 3)
    private BigDecimal quantity;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "unit_id", nullable = false)
    private UnitOfMeasure unit;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 30)
    private StockSourceType sourceType;

    @Column(name = "source_document_no", nullable = false, length = 40)
    private String sourceDocumentNo;

    @Column(name = "source_id")
    private Long sourceId;

    /** The document line that caused the movement, for example a purchase line or a dispatch line. */
    @Column(name = "source_line_id", updatable = false)
    private Long sourceLineId;

    @Column(name = "recorded_at", nullable = false, updatable = false)
    private Instant recordedAt;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "recorded_by", nullable = false, updatable = false)
    private User recordedBy;

    @Column(length = 255)
    private String remarks;

    /** Purchase rate per stock unit, set on purchase receipts only. */
    @Column(name = "unit_cost", precision = 15, scale = 4, updatable = false)
    private BigDecimal unitCost;
}
