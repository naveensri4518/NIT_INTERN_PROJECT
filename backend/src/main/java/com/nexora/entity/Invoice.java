package com.nexora.entity;

import com.nexora.enums.InvoiceStatus;
import com.nexora.enums.SupplyType;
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
 * GST tax invoice. Seller, buyer and place-of-supply details are snapshots taken at issue time, so a later change to a
 * master record does not alter a posted invoice. An invoice is never deleted. A correction is a cancellation (when
 * nothing has been paid, credited or dispatched) or a credit note.
 */
@Entity
@Table(name = "invoices")
@Getter
@Setter
@NoArgsConstructor
public class Invoice extends BaseEntity {

    @Column(name = "invoice_no", nullable = false, unique = true, length = 30)
    private String invoiceNo;

    @Column(name = "financial_year", nullable = false, length = 9)
    private String financialYear;

    @Column(name = "invoice_sequence", nullable = false)
    private int invoiceSequence;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sales_order_id")
    private SalesOrder salesOrder;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "customer_id", nullable = false)
    private Customer customer;

    @Column(name = "invoice_date", nullable = false)
    private LocalDate invoiceDate;

    @Column(name = "due_date", nullable = false)
    private LocalDate dueDate;

    @Column(name = "seller_name", length = 150)
    private String sellerName;

    @Column(name = "seller_gstin", length = 15)
    private String sellerGstin;

    @Column(name = "seller_address", length = 255)
    private String sellerAddress;

    @Column(name = "seller_state_code", length = 2)
    private String sellerStateCode;

    @Column(name = "seller_state_name", length = 60)
    private String sellerStateName;

    @Column(name = "buyer_name", length = 150)
    private String buyerName;

    @Column(name = "buyer_billing_address", length = 255)
    private String buyerBillingAddress;

    @Column(name = "buyer_state_name", length = 60)
    private String buyerStateName;

    @Column(name = "customer_gstin", length = 15, columnDefinition = "VARCHAR(15)")
    private String customerGstin;

    @Column(name = "place_of_supply", nullable = false, length = 2, columnDefinition = "VARCHAR(2)")
    private String placeOfSupply;

    @Column(name = "place_of_supply_name", length = 60)
    private String placeOfSupplyName;

    @Enumerated(EnumType.STRING)
    @Column(name = "supply_type", length = 12)
    private SupplyType supplyType;

    @Column(name = "taxable_total", nullable = false, precision = 15, scale = 2)
    private BigDecimal taxableTotal = BigDecimal.ZERO;

    @Column(name = "cgst_total", nullable = false, precision = 15, scale = 2)
    private BigDecimal cgstTotal = BigDecimal.ZERO;

    @Column(name = "sgst_total", nullable = false, precision = 15, scale = 2)
    private BigDecimal sgstTotal = BigDecimal.ZERO;

    @Column(name = "igst_total", nullable = false, precision = 15, scale = 2)
    private BigDecimal igstTotal = BigDecimal.ZERO;

    @Column(name = "grand_total", nullable = false, precision = 15, scale = 2)
    private BigDecimal grandTotal = BigDecimal.ZERO;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private InvoiceStatus status = InvoiceStatus.ISSUED;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    @Column(name = "cancelled_at")
    private Instant cancelledAt;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cancelled_by")
    private User cancelledBy;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "issued_by", nullable = false)
    private User issuedBy;

    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<InvoiceItem> items = new ArrayList<>();
}