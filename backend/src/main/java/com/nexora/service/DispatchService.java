package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.dispatch.DispatchDtos.DispatchLineRequest;
import com.nexora.dto.dispatch.DispatchDtos.DispatchLineResponse;
import com.nexora.dto.dispatch.DispatchDtos.DispatchRequest;
import com.nexora.dto.dispatch.DispatchDtos.DispatchResponse;
import com.nexora.dto.dispatch.DispatchDtos.OpenInvoiceResponse;
import com.nexora.dto.dispatch.DispatchDtos.RemainingLineResponse;
import com.nexora.entity.Dispatch;
import com.nexora.entity.DispatchItem;
import com.nexora.entity.Invoice;
import com.nexora.entity.InvoiceItem;
import com.nexora.enums.DispatchStatus;
import com.nexora.enums.InvoiceStatus;
import com.nexora.enums.ItemType;
import com.nexora.enums.SalesOrderEventType;
import com.nexora.enums.SalesOrderStatus;
import com.nexora.enums.StockMovementType;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.FieldValidationException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.CreditNoteItemRepository;
import com.nexora.repository.DispatchItemRepository;
import com.nexora.repository.DispatchRepository;
import com.nexora.repository.InvoiceItemRepository;
import com.nexora.repository.InvoiceRepository;
import com.nexora.security.Access;
import com.nexora.service.InventoryService.MovementCommand;
import com.nexora.util.Values;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Dispatch of goods against invoices.
 *
 * <p>A dispatch is recorded against invoice lines. Each line is limited to what is still due on it: invoiced, minus
 * credited, minus already dispatched. Stock is reduced in the same transaction through the inventory ledger, which
 * refuses any movement that would make stock negative, so a short dispatch is rolled back as a whole. The invoice is
 * locked while dispatches are recorded, so two dispatches cannot both use the same remaining quantity.
 */
@Service
public class DispatchService {

    private static final DateTimeFormatter DISPATCH_STAMP =
            DateTimeFormatter.ofPattern("yyyyMMddHHmmssSSS").withZone(ZoneOffset.UTC);

    private final DispatchRepository dispatches;
    private final DispatchItemRepository dispatchItems;
    private final InvoiceRepository invoices;
    private final InvoiceItemRepository invoiceItems;
    private final CreditNoteItemRepository creditNoteItems;
    private final InventoryService inventory;
    private final CurrentUserService currentUser;
    private final AuditService audit;
    private final SalesOrderEvents events;

    public DispatchService(DispatchRepository dispatches,
                           DispatchItemRepository dispatchItems,
                           InvoiceRepository invoices,
                           InvoiceItemRepository invoiceItems,
                           CreditNoteItemRepository creditNoteItems,
                           InventoryService inventory,
                           CurrentUserService currentUser,
                           AuditService audit,
                           SalesOrderEvents events) {
        this.dispatches = dispatches;
        this.dispatchItems = dispatchItems;
        this.invoices = invoices;
        this.invoiceItems = invoiceItems;
        this.creditNoteItems = creditNoteItems;
        this.inventory = inventory;
        this.currentUser = currentUser;
        this.audit = audit;
        this.events = events;
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public PageResponse<DispatchResponse> list(Long invoiceId, Long salesOrderId, Pageable pageable) {
        var page = invoiceId != null ? dispatches.findByInvoiceId(invoiceId, pageable)
                : salesOrderId != null ? dispatches.findBySalesOrderId(salesOrderId, pageable)
                : dispatches.findAll(pageable);
        return PageResponse.from(page.map(this::toResponse));
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public DispatchResponse get(Long id) {
        return toResponse(dispatches.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Dispatch " + id + " was not found.")));
    }

    /** Invoices that still have goods to ship. Cancelled invoices are left out. */
    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public List<OpenInvoiceResponse> openInvoices() {
        List<OpenInvoiceResponse> open = new ArrayList<>();
        for (Invoice invoice : invoices.findAll()) {
            if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
                continue;
            }
            BigDecimal remaining = BigDecimal.ZERO;
            for (RemainingLineResponse line : remainingLines(invoice)) {
                remaining = remaining.add(line.remainingQuantity().max(BigDecimal.ZERO));
            }
            if (remaining.signum() > 0) {
                open.add(new OpenInvoiceResponse(invoice.getId(), invoice.getInvoiceNo(),
                        invoice.getCustomer().getName(), invoice.getInvoiceDate(), invoice.getStatus(), remaining));
            }
        }
        open.sort(Comparator.comparing(OpenInvoiceResponse::invoiceDate).thenComparing(OpenInvoiceResponse::invoiceNo));
        return open;
    }

    /** Quantity still to ship on each line of an invoice, for the dispatch form. */
    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public List<RemainingLineResponse> remaining(Long invoiceId) {
        Invoice invoice = invoices.findById(invoiceId)
                .orElseThrow(() -> new ResourceNotFoundException("Invoice " + invoiceId + " was not found."));
        return remainingLines(invoice);
    }

    /**
     * Records a dispatch and reduces stock. Lines are posted in product order, so two dispatches cannot lock stock in
     * opposite orders. A dispatch that completes every line moves the order to DISPATCHED, otherwise PARTIALLY_DISPATCHED.
     */
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public DispatchResponse create(DispatchRequest request) {
        Invoice invoice = invoices.findByIdForUpdate(request.invoiceId())
                .orElseThrow(() -> new ResourceNotFoundException("Invoice " + request.invoiceId() + " was not found."));
        if (invoice.getStatus() == InvoiceStatus.CANCELLED) {
            throw new BusinessRuleException("Invoice " + invoice.getInvoiceNo() + " is cancelled. Nothing can be dispatched.");
        }

        Dispatch dispatch = new Dispatch();
        dispatch.setDispatchNo("DSP-" + DISPATCH_STAMP.format(Instant.now()));
        dispatch.setInvoice(invoice);
        dispatch.setSalesOrder(invoice.getSalesOrder());
        dispatch.setDispatchDate(request.dispatchDate());
        dispatch.setVehicleNo(Values.nullIfBlank(request.vehicleNo()));
        dispatch.setTransporter(Values.nullIfBlank(request.transporter()));
        dispatch.setStatus(DispatchStatus.DISPATCHED);
        dispatch.setDispatchedBy(currentUser.current());

        Set<Long> seen = new HashSet<>();
        for (DispatchLineRequest line : request.items()) {
            if (!seen.add(line.invoiceItemId())) {
                throw new FieldValidationException("items", "an invoice line appears more than once in this dispatch");
            }
            InvoiceItem invoiceLine = invoiceItems.findById(line.invoiceItemId())
                    .orElseThrow(() -> new FieldValidationException("items", "invoice line " + line.invoiceItemId() + " does not exist"));
            if (!invoiceLine.getInvoice().getId().equals(invoice.getId())) {
                throw new FieldValidationException("items", "invoice line " + line.invoiceItemId() + " belongs to another invoice");
            }
            BigDecimal quantity = Values.requireQuantityScale(line.quantity(), "Quantity");
            BigDecimal remaining = remainingOf(invoiceLine).remainingQuantity();
            if (quantity.compareTo(remaining) > 0) {
                throw new BusinessRuleException("Dispatch quantity " + quantity.toPlainString() + " of "
                        + invoiceLine.getProductName() + " exceeds the " + remaining.toPlainString()
                        + " still due on " + invoice.getInvoiceNo() + ".");
            }

            DispatchItem item = new DispatchItem();
            item.setDispatch(dispatch);
            item.setSalesOrderItem(invoiceLine.getSalesOrderItem());
            item.setInvoiceItem(invoiceLine);
            item.setQuantity(quantity);
            dispatch.getItems().add(item);
        }

        Dispatch saved = dispatches.saveAndFlush(dispatch);
        List<DispatchItem> lines = new ArrayList<>(saved.getItems());
        lines.sort(Comparator.comparing((DispatchItem d) -> d.getInvoiceItem().getProduct().getId()));
        for (DispatchItem line : lines) {
            inventory.record(new MovementCommand(
                    ItemType.FINISHED_PRODUCT,
                    line.getInvoiceItem().getProduct().getId(),
                    StockMovementType.SALES_DISPATCH,
                    line.getQuantity().negate(),
                    saved.getDispatchNo(),
                    saved.getId(),
                    line.getId(),
                    null,
                    "Dispatched against " + invoice.getInvoiceNo()));
        }

        boolean complete = invoice.getItems().stream()
                .allMatch(item -> remainingOf(item).remainingQuantity().signum() <= 0);
        if (invoice.getSalesOrder() != null) {
            var order = invoice.getSalesOrder();
            order.setStatus(complete ? SalesOrderStatus.DISPATCHED : SalesOrderStatus.PARTIALLY_DISPATCHED);
            events.record(order, complete ? SalesOrderEventType.DISPATCHED : SalesOrderEventType.PARTIALLY_DISPATCHED,
                    saved.getDispatchNo() + " against " + invoice.getInvoiceNo() + ": " + lines.size() + " line(s)");
        }
        audit.record("DISPATCH_CREATED", "DISPATCH", String.valueOf(saved.getId()),
                saved.getDispatchNo() + " against " + invoice.getInvoiceNo() + ", " + lines.size() + " lines"
                        + (complete ? ", invoice fully dispatched" : ", partial"));
        return toResponse(saved);
    }

    /** Remaining quantity on each line of an invoice. */
    private List<RemainingLineResponse> remainingLines(Invoice invoice) {
        return invoice.getItems().stream().map(this::remainingOf).toList();
    }

    private RemainingLineResponse remainingOf(InvoiceItem line) {
        BigDecimal credited = creditNoteItems.sumCreditedForInvoiceItem(line.getId());
        BigDecimal dispatched = line.getSalesOrderItem() == null ? BigDecimal.ZERO
                : dispatchItems.sumDispatchedForLine(line.getSalesOrderItem().getId());
        BigDecimal remaining = line.getQuantity().subtract(credited).subtract(dispatched);
        return new RemainingLineResponse(
                line.getId(),
                line.getProduct().getId(),
                line.getProduct().getSku(),
                line.getProductName(),
                line.getUnitCode(),
                line.getQuantity(),
                credited,
                dispatched,
                remaining);
    }

    private DispatchResponse toResponse(Dispatch dispatch) {
        List<DispatchLineResponse> lines = dispatch.getItems().stream()
                .sorted(Comparator.comparing(DispatchItem::getId))
                .map(line -> new DispatchLineResponse(
                        line.getId(),
                        line.getInvoiceItem() == null ? null : line.getInvoiceItem().getId(),
                        line.getSalesOrderItem().getProduct().getId(),
                        line.getSalesOrderItem().getProduct().getSku(),
                        line.getSalesOrderItem().getProduct().getName(),
                        line.getSalesOrderItem().getProduct().getUnit().getCode(),
                        line.getQuantity()))
                .toList();
        return new DispatchResponse(
                dispatch.getId(),
                dispatch.getDispatchNo(),
                dispatch.getInvoice() == null ? null : dispatch.getInvoice().getId(),
                dispatch.getInvoice() == null ? null : dispatch.getInvoice().getInvoiceNo(),
                dispatch.getSalesOrder().getId(),
                dispatch.getSalesOrder().getOrderNo(),
                dispatch.getDispatchDate(),
                dispatch.getVehicleNo(),
                dispatch.getTransporter(),
                dispatch.getStatus(),
                dispatch.getDispatchedBy() == null ? null : dispatch.getDispatchedBy().getUsername(),
                lines);
    }
}
