package com.nexora.entity;

import com.nexora.enums.BomStatus;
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
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Bill of materials for one product version. Quantities are per batch of batchOutputQuantity units.
 * The table is named boms.
 */
@Entity
@Table(name = "boms")
@Getter
@Setter
@NoArgsConstructor
public class BillOfMaterial extends BaseEntity {

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(nullable = false)
    private int version;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private BomStatus status = BomStatus.DRAFT;

    @Column(name = "batch_output_quantity", nullable = false, precision = 15, scale = 3)
    private BigDecimal batchOutputQuantity;

    @Column(name = "effective_from")
    private LocalDate effectiveFrom;

    @Column(length = 500)
    private String notes;

    @OneToMany(mappedBy = "bom", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<BomItem> items = new ArrayList<>();
}
