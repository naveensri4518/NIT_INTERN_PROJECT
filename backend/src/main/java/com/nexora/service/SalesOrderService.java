package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.sales.SalesOrderDtos.ApproveRequest;
import com.nexora.dto.sales.SalesOrderDtos.AvailabilityLine;
import com.nexora.dto.sales.SalesOrderDtos.AvailabilityResponse;
import com.nexora.dto.sales.SalesOrderDtos.CustomerSalesResponse;
import com.nexora.dto.sales.SalesOrderDtos.CustomerSalesRow;
import com.nexora.dto.sales.SalesOrderDtos.EditLineRequest;
import com.nexora.dto.sales.SalesOrderDtos.EditLinesRequest;
import com.nexora.dto.sales.SalesOrderDtos.LineRequest;
import com.nexora.dto.sales.SalesOrderDtos.RejectRequest;
import com.nexora.dto.sales.SalesOrderDtos.SalesOrderRequest;
import com.nexora.dto.sales.SalesOrderDtos.SalesOrderResponse;
import com.nexora.entity.Customer;
import com.nexora.entity.Product;
import com.nexora.entity.SalesOrder;
import com.nexora.entity.SalesOrderItem;
import com.nexora.entity.User;
import com.nexora.enums.InvoiceStatus;
import com.nexora.enums.SalesOrderEventType;
import com.nexora.enums.SalesOrderStatus;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.FieldValidationException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.CustomerRepository;
import com.nexora.repository.InvoiceRepository;
import com.nexora.repository.ProductRepository;
import com.nexora.repository.SalesOrderRepository;
import com.nexora.security.Access;
import com.nexora.service.PriceListService.PriceQuote;
import com.nexora.util.SecurityUtils;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Sales orders, from submission by a salesman to approval by an administrator.
 *
 * <p>Access: a salesman sees and submits only orders they created. An administrator sees all orders and is the only
 * one who edits, approves, or rejects them. Approval checks finished-goods stock. A short order is not approved
 * unless the administrator authorises partial fulfilment with a reason, and the reduction is recorded on the line.
 */
@Service
public class SalesOrderService {

    private static final DateTimeFormatter ORDER_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS").withZone(ZoneOffset.UTC);
    /** Statuses that count as sales: approved and later. */
    private static final Set<SalesOrderStatus> SALES_STATUSES = Set.of(SalesOrderStatus.APPROVED,
            SalesOrderStatus.INVOICED, SalesOrderStatus.PARTIALLY_DISPATCHED, SalesOrderStatus.DISPATCHED);

    private final SalesOrderRepository orders;
    private final CustomerRepository customers;
    private final ProductRepository products;
    private final InvoiceRepository invoices;
    private final PriceListService priceLists;
    private final StockAvailabilityService availability;
    private final SalesOrderEvents events;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public SalesOrderService(SalesOrderRepository orders,
                             CustomerRepository customers,
                             ProductRepository products,
                             InvoiceRepository invoices,
                             PriceListService priceLists,
                             StockAvailabilityService availability,
                             SalesOrderEvents events,
                             CurrentUserService currentUser,
                             AuditService audit) {
        this.orders = orders;
        this.customers = customers;
        this.products = products;
        this.invoices = invoices;
        this.priceLists = priceLists;
        this.availability = availability;
        this.events = events;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    /** A salesman submits an order. Prices come from the price list for the customer, or from the product master. */
    @PreAuthorize(Access.ADMIN_OR_SALESMAN)
    @Transactional
    public SalesOrderResponse create(SalesOrderRequest request) {
        Customer customer = activeCustomer(request.customerId());
        SalesOrder order = new SalesOrder();
        order.setOrderNo("SO-" + ORDER_STAMP.format(Instant.now()));
        order.setCustomer(customer);
        order.setOrderDate(request.orderDate());
        order.setSubmittedAt(Instant.now());
        order.setExpectedDispatchDate(request.expectedDispatchDate());
        order.setNotes(Values.nullIfBlank(request.notes()));
        order.setStatus(SalesOrderStatus.SUBMITTED);
        order.setCreatedBy(currentUser.current());

        List<LineInput> inputs = new ArrayList<>();
        for (LineRequest line : request.items()) {
            inputs.add(new LineInput(line.productId(), line.quantity(), null));
        }
        buildLines(order, customer, request.orderDate(), inputs);

        events.record(order, SalesOrderEventType.SUBMITTED,
                "Submitted for " + order.getGrandTotal().toPlainString() + " including GST");
        SalesOrder saved = orders.save(order);
        audit.record("SALES_ORDER_SUBMITTED", "SALES_ORDER", String.valueOf(saved.getId()),
                saved.getOrderNo() + " for " + customer.getCode() + ", total " + saved.getGrandTotal());
        return SalesOrderResponse.from(saved, null, true);
    }

    /** Orders visible to the caller, newest first. Filters are optional. */
    @PreAuthorize(Access.COMMERCIAL_READERS)
    @Transactional(readOnly = true)
    public PageResponse<SalesOrderResponse> list(SalesOrderStatus status, Long customerId, LocalDate from,
                                                 LocalDate to, Pageable pageable) {
        Specification<SalesOrder> spec = visibleTo()
                .and((root, query, cb) -> {
                    List<Predicate> conditions = new ArrayList<>();
                    if (status != null) {
                        conditions.add(cb.equal(root.get("status"), status));
                    }
                    if (customerId != null) {
                        conditions.add(cb.equal(root.get("customer").get("id"), customerId));
                    }
                    if (from != null) {
                        conditions.add(cb.greaterThanOrEqualTo(root.get("orderDate"), from));
                    }
                    if (to != null) {
                        conditions.add(cb.lessThanOrEqualTo(root.get("orderDate"), to));
                    }
                    return cb.and(conditions.toArray(new Predicate[0]));
                });
        return PageResponse.from(orders.findAll(spec, pageable).map(order -> SalesOrderResponse.from(order, null, false)));
    }

    /** One order with its lines, history and invoice number. */
    @PreAuthorize(Access.COMMERCIAL_READERS)
    @Transactional(readOnly = true)
    public SalesOrderResponse get(Long id) {
        SalesOrder order = findVisible(id);
        return SalesOrderResponse.from(order, invoiceNoOf(order), true);
    }

    /**
     * Administrator edits a submitted order: replaces its lines, and optionally overrides prices. A price that differs
     * from the price list needs a reason. Every change is written to the order history.
     */
    @PreAuthorize(Access.ADMIN)
    @Transactional
    public SalesOrderResponse editLines(Long id, EditLinesRequest request) {
        SalesOrder order = findVisible(id);
        requireStatus(order, SalesOrderStatus.SUBMITTED, "Only submitted orders can be edited.");
        Customer customer = activeCustomer(order.getCustomer().getId());

        Map<Long, SalesOrderItem> before = new LinkedHashMap<>();
        for (SalesOrderItem line : order.getItems()) {
            before.put(line.getProduct().getId(), line);
        }
        List<LineInput> inputs = new ArrayList<>();
        for (EditLineRequest line : request.lines()) {
            inputs.add(new LineInput(line.productId(), line.quantity(), line.unitPrice()));
        }
        // Flush the removal of the old lines before the new ones are inserted. This keeps the unique product
        // constraint from failing when a product stays on the order.
        order.getItems().clear();
        orders.saveAndFlush(order);
        boolean priceChanged = buildLines(order, customer, order.getOrderDate(), inputs);
        String reason = Values.nullIfBlank(request.reason());
        if (priceChanged && reason == null) {
            throw new FieldValidationException("reason", "is required when a price differs from the price list");
        }

        String changes = describeChanges(before, order);
        events.record(order, SalesOrderEventType.EDITED,
                changes + (reason == null ? "" : ". Reason: " + reason));
        SalesOrder saved = orders.save(order);
        audit.record("SALES_ORDER_EDITED", "SALES_ORDER", String.valueOf(id), saved.getOrderNo() + ": " + changes);
        return SalesOrderResponse.from(saved, null, true);
    }

    /**
     * Approves a submitted order after the customer and products are checked and stock is confirmed.
     *
     * <p>If any line exceeds the available finished goods, approval fails with the shortage listed. It succeeds only
     * when partialFulfilmentAuthorised is true and a reason is given. Then each short line is cut to the available
     * quantity, the original is kept on the line, and the history records the change.
     */
    @PreAuthorize(Access.ADMIN)
    @Transactional
    public SalesOrderResponse approve(Long id, ApproveRequest request) {
        SalesOrder order = findVisible(id);
        requireStatus(order, SalesOrderStatus.SUBMITTED, "Only submitted orders can be approved.");
        activeCustomer(order.getCustomer().getId());

        // Lock the products in id order, so two approvals cannot both promise the same stock.
        List<SalesOrderItem> lines = new ArrayList<>(order.getItems());
        lines.sort(Comparator.comparing(line -> line.getProduct().getId()));
        Map<Long, BigDecimal> availableByLine = new HashMap<>();
        for (SalesOrderItem line : lines) {
            Product product = products.findByIdForUpdate(line.getProduct().getId())
                    .orElseThrow(() -> new ResourceNotFoundException("Product " + line.getProduct().getId() + " was not found."));
            if (!product.isActive()) {
                throw new BusinessRuleException(product.getSku() + " is inactive and cannot be approved.");
            }
            availableByLine.put(line.getId(), availability.available(product.getId(), null));
        }

        List<String> shortages = new ArrayList<>();
        for (SalesOrderItem line : lines) {
            BigDecimal available = availableByLine.get(line.getId());
            if (line.getQuantity().compareTo(available) > 0) {
                shortages.add(line.getProduct().getSku() + ": requested " + plain(line.getQuantity())
                        + ", available " + plain(available) + ", shortage "
                        + plain(line.getQuantity().subtract(available)));
            }
        }

        boolean authorised = request != null && Boolean.TRUE.equals(request.partialFulfilmentAuthorised());
        String reason = request == null ? null : Values.nullIfBlank(request.partialFulfilmentReason());
        if (!shortages.isEmpty()) {
            if (!authorised) {
                throw new BusinessRuleException("Insufficient finished-goods stock. " + String.join("; ", shortages)
                        + ". Authorise partial fulfilment with a reason, or edit the quantities.");
            }
            if (reason == null) {
                throw new FieldValidationException("partialFulfilmentReason",
                        "is required when partial fulfilment is authorised");
            }
            for (SalesOrderItem line : lines) {
                BigDecimal available = availableByLine.get(line.getId());
                if (line.getQuantity().compareTo(available) <= 0) {
                    continue;
                }
                if (available.signum() <= 0) {
                    throw new BusinessRuleException("No finished goods are available for " + line.getProduct().getSku()
                            + ". Remove the line or reject the order.");
                }
                if (line.getOriginalQuantity() == null) {
                    line.setOriginalQuantity(line.getQuantity());
                }
                line.setQuantity(available);
                recalculate(line);
            }
            order.setPartialFulfilmentAuthorised(true);
            order.setPartialFulfilmentReason(reason);
            order.setPartialAuthorisedBy(currentUser.current());
            recalculateTotals(order);
            events.record(order, SalesOrderEventType.PARTIALLY_APPROVED,
                    "Approved in part. " + String.join("; ", shortages) + ". Reason: " + reason);
        } else {
            order.setPartialFulfilmentAuthorised(false);
            order.setPartialFulfilmentReason(null);
            order.setPartialAuthorisedBy(null);
        }

        order.setStatus(SalesOrderStatus.APPROVED);
        order.setApprovedBy(currentUser.current());
        order.setApprovedAt(Instant.now());
        events.record(order, SalesOrderEventType.APPROVED, shortages.isEmpty()
                ? "Approved in full, " + order.getItems().size() + " lines"
                : "Approved with reduced quantities");
        audit.record("SALES_ORDER_APPROVED", "SALES_ORDER", String.valueOf(id), order.getOrderNo()
                + (shortages.isEmpty() ? "" : " (partial: " + String.join("; ", shortages) + ")"));
        return SalesOrderResponse.from(order, invoiceNoOf(order), true);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public SalesOrderResponse reject(Long id, RejectRequest request) {
        SalesOrder order = findVisible(id);
        requireStatus(order, SalesOrderStatus.SUBMITTED, "Only submitted orders can be rejected.");
        String reason = request == null ? null : Values.nullIfBlank(request.reason());
        order.setStatus(SalesOrderStatus.REJECTED);
        order.setRejectionReason(reason);
        events.record(order, SalesOrderEventType.REJECTED, reason == null ? "Rejected" : "Rejected. Reason: " + reason);
        audit.record("SALES_ORDER_REJECTED", "SALES_ORDER", String.valueOf(id), order.getOrderNo());
        return SalesOrderResponse.from(order, null, true);
    }

    /** Stock check for one order: requested, on hand, reserved by other orders, available and shortage per line. */
    @PreAuthorize(Access.ADMIN)
    @Transactional(readOnly = true)
    public AvailabilityResponse availability(Long id) {
        SalesOrder order = findVisible(id);
        List<AvailabilityLine> lines = new ArrayList<>();
        boolean sufficient = true;
        for (SalesOrderItem line : order.getItems()) {
            Long productId = line.getProduct().getId();
            BigDecimal onHand = availability.onHand(productId);
            BigDecimal reserved = availability.reserved(productId, order.getId());
            BigDecimal available = availability.available(productId, order.getId());
            BigDecimal shortage = line.getQuantity().subtract(available).max(BigDecimal.ZERO);
            sufficient &= shortage.signum() == 0;
            lines.add(new AvailabilityLine(productId, line.getProduct().getSku(), line.getProduct().getName(),
                    line.getProduct().getUnit().getCode(), line.getQuantity(), onHand, reserved, available, shortage));
        }
        return new AvailabilityResponse(order.getId(), order.getOrderNo(), order.getStatus(), sufficient, lines);
    }

    /**
     * Sales by customer over an order-date range. A salesman sees only the customers of their own orders.
     * Rejected orders are excluded. Pending counts orders still waiting for approval.
     */
    @PreAuthorize(Access.COMMERCIAL_READERS)
    @Transactional(readOnly = true)
    public CustomerSalesResponse customerSales(LocalDate from, LocalDate to) {
        Specification<SalesOrder> spec = visibleTo().and((root, query, cb) -> {
            List<Predicate> conditions = new ArrayList<>();
            conditions.add(cb.notEqual(root.get("status"), SalesOrderStatus.REJECTED));
            if (from != null) {
                conditions.add(cb.greaterThanOrEqualTo(root.get("orderDate"), from));
            }
            if (to != null) {
                conditions.add(cb.lessThanOrEqualTo(root.get("orderDate"), to));
            }
            return cb.and(conditions.toArray(new Predicate[0]));
        });
        Map<Long, CustomerAccumulator> byCustomer = new LinkedHashMap<>();
        for (SalesOrder order : orders.findAll(spec)) {
            Customer customer = order.getCustomer();
            CustomerAccumulator row = byCustomer.computeIfAbsent(customer.getId(), id -> new CustomerAccumulator(customer));
            row.add(order);
        }
        List<CustomerSalesRow> rows = byCustomer.values().stream()
                .map(CustomerAccumulator::toRow)
                .sorted(Comparator.comparing(CustomerSalesRow::salesValue).reversed()
                        .thenComparing(CustomerSalesRow::customerName))
                .toList();
        long totalOrders = rows.stream().mapToLong(CustomerSalesRow::orderCount).sum();
        BigDecimal totalValue = rows.stream().map(CustomerSalesRow::salesValue).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CustomerSalesResponse(from, to, totalOrders, totalValue, rows);
    }

    // ----- Lines and prices ----------------------------------------------------

    /** A requested line. unitPrice is null when the price comes from the price list. */
    private record LineInput(Long productId, BigDecimal quantity, BigDecimal unitPrice) {
    }

    /**
     * Adds lines to the order and sets its totals. Returns true when any line carries a price different from the price
     * list, which means a reason is required.
     */
    private boolean buildLines(SalesOrder order, Customer customer, LocalDate orderDate, List<LineInput> inputs) {
        Set<Long> seen = new HashSet<>();
        boolean priceChanged = false;
        for (LineInput input : inputs) {
            if (!seen.add(input.productId())) {
                throw new FieldValidationException("items", "a product appears more than once in this order");
            }
            Product product = products.findById(input.productId())
                    .orElseThrow(() -> new FieldValidationException("items", "product " + input.productId() + " does not exist"));
            if (!product.isActive()) {
                throw new BusinessRuleException(product.getSku() + " is inactive and cannot be ordered.");
            }
            BigDecimal quantity = Values.requireQuantityScale(input.quantity(), "Quantity");
            PriceQuote quote = priceQuote(product, customer, orderDate);
            BigDecimal price = quote.unitPrice();
            SalesOrderItem item = new SalesOrderItem();
            item.setSalesOrder(order);
            item.setProduct(product);
            item.setQuantity(quantity);
            item.setGstRate(product.getGstRate());
            if (input.unitPrice() != null && input.unitPrice().compareTo(quote.unitPrice()) != 0) {
                item.setOriginalUnitPrice(quote.unitPrice());
                price = input.unitPrice().setScale(2, RoundingMode.HALF_UP);
                priceChanged = true;
            }
            item.setUnitPrice(price);
            recalculate(item);
            order.getItems().add(item);
        }
        recalculateTotals(order);
        return priceChanged;
    }

    /** Price for the customer on the order date: the price list if one applies, otherwise the product's selling price. */
    private PriceQuote priceQuote(Product product, Customer customer, LocalDate orderDate) {
        return priceLists.resolveQuote(product.getId(), customer.getCustomerType(), orderDate)
                .orElseGet(() -> new PriceQuote(product.getSellingPrice(), null));
    }

    /** Taxable amount per line rounded half-up, then GST on it. Same rounding as the invoice. */
    private static void recalculate(SalesOrderItem item) {
        BigDecimal taxable = item.getQuantity().multiply(item.getUnitPrice()).setScale(2, RoundingMode.HALF_UP);
        BigDecimal tax = taxable.multiply(item.getGstRate()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        item.setTaxableAmount(taxable);
        item.setTaxAmount(tax);
        item.setLineTotal(taxable.add(tax));
    }

    private static void recalculateTotals(SalesOrder order) {
        BigDecimal taxable = BigDecimal.ZERO;
        BigDecimal tax = BigDecimal.ZERO;
        for (SalesOrderItem line : order.getItems()) {
            taxable = taxable.add(line.getTaxableAmount());
            tax = tax.add(line.getTaxAmount());
        }
        order.setTaxableTotal(taxable);
        order.setTaxTotal(tax);
        order.setGrandTotal(taxable.add(tax));
    }

    private static String describeChanges(Map<Long, SalesOrderItem> before, SalesOrder order) {
        List<String> parts = new ArrayList<>();
        Map<Long, SalesOrderItem> after = new LinkedHashMap<>();
        for (SalesOrderItem line : order.getItems()) {
            after.put(line.getProduct().getId(), line);
        }
        for (Map.Entry<Long, SalesOrderItem> entry : after.entrySet()) {
            SalesOrderItem now = entry.getValue();
            SalesOrderItem previous = before.get(entry.getKey());
            String sku = now.getProduct().getSku();
            if (previous == null) {
                parts.add("added " + sku + " x " + plain(now.getQuantity()));
                continue;
            }
            if (previous.getQuantity().compareTo(now.getQuantity()) != 0) {
                parts.add(sku + " quantity " + plain(previous.getQuantity()) + " to " + plain(now.getQuantity()));
            }
            if (previous.getUnitPrice().compareTo(now.getUnitPrice()) != 0) {
                parts.add(sku + " price " + plain(previous.getUnitPrice()) + " to " + plain(now.getUnitPrice()));
            }
        }
        for (Map.Entry<Long, SalesOrderItem> entry : before.entrySet()) {
            if (!after.containsKey(entry.getKey())) {
                parts.add("removed " + entry.getValue().getProduct().getSku());
            }
        }
        return parts.isEmpty() ? "No changes" : String.join("; ", parts);
    }

    // ----- Visibility ----------------------------------------------------------

    /** Salesmen see their own orders. Everyone else with a commercial role sees all orders. */
    private static Specification<SalesOrder> visibleTo() {
        return (root, query, cb) -> isOwnOrdersOnly()
                ? cb.equal(root.get("createdBy").get("username"), SecurityUtils.currentUsername().orElse(""))
                : cb.conjunction();
    }

    /**
     * Loads an order the caller may see. A salesman asking for another salesman's order gets "not found", not
     * "forbidden", so order numbers cannot be probed.
     */
    private SalesOrder findVisible(Long id) {
        SalesOrder order = orders.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Sales order " + id + " was not found."));
        if (isOwnOrdersOnly() && !isOwnedBy(order, SecurityUtils.currentUsername().orElse(""))) {
            throw new ResourceNotFoundException("Sales order " + id + " was not found.");
        }
        return order;
    }

    private static boolean isOwnedBy(SalesOrder order, String username) {
        User creator = order.getCreatedBy();
        return creator != null && creator.getUsername().equals(username);
    }

    /**
     * True when the caller is a salesman and holds no broader role. Users with several roles (for example salesman
     * plus auditor) see the wider view.
     */
    static boolean isOwnOrdersOnly() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null) {
            return true;
        }
        Set<String> authorities = new HashSet<>();
        for (GrantedAuthority authority : authentication.getAuthorities()) {
            authorities.add(authority.getAuthority());
        }
        return authorities.contains("ROLE_SALESMAN")
                && !authorities.contains("ROLE_ADMIN")
                && !authorities.contains("ROLE_AUDITOR")
                && !authorities.contains("ROLE_OWNER");
    }

    private String invoiceNoOf(SalesOrder order) {
        return invoices.findFirstBySalesOrderIdAndStatusNot(order.getId(), InvoiceStatus.CANCELLED)
                .map(invoice -> invoice.getInvoiceNo())
                .orElse(null);
    }

    private Customer activeCustomer(Long customerId) {
        Customer customer = customers.findById(customerId)
                .orElseThrow(() -> new ResourceNotFoundException("Customer " + customerId + " was not found."));
        if (!customer.isActive()) {
            throw new BusinessRuleException("Customer " + customer.getCode() + " is inactive.");
        }
        return customer;
    }

    private static void requireStatus(SalesOrder order, SalesOrderStatus expected, String message) {
        if (order.getStatus() != expected) {
            throw new BusinessRuleException(message + " " + order.getOrderNo() + " is " + order.getStatus() + ".");
        }
    }

    private static String plain(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    /** Running totals for one customer in the customer-sales report. */
    private static final class CustomerAccumulator {
        private final Customer customer;
        private long orders;
        private long pending;
        private BigDecimal sales = BigDecimal.ZERO;
        private LocalDate lastOrder;

        CustomerAccumulator(Customer customer) {
            this.customer = customer;
        }

        void add(SalesOrder order) {
            orders++;
            if (order.getStatus() == SalesOrderStatus.SUBMITTED) {
                pending++;
            }
            if (SALES_STATUSES.contains(order.getStatus())) {
                sales = sales.add(order.getGrandTotal());
            }
            if (lastOrder == null || order.getOrderDate().isAfter(lastOrder)) {
                lastOrder = order.getOrderDate();
            }
        }

        CustomerSalesRow toRow() {
            return new CustomerSalesRow(customer.getId(), customer.getName(), customer.getCustomerType(),
                    customer.getStateName(), orders, pending, sales, lastOrder);
        }
    }
}
