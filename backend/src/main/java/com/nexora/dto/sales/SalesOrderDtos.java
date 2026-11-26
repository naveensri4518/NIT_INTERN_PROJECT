package com.nexora.dto.sales;

import com.nexora.entity.SalesOrder;
import com.nexora.entity.SalesOrderEvent;
import com.nexora.entity.SalesOrderItem;
import com.nexora.enums.CustomerType;
import com.nexora.enums.SalesOrderStatus;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

public final class SalesOrderDtos {

    private SalesOrderDtos() {
    }

    /**
     * Salesman's order line. The unit price and GST rate are not accepted. They come from the price list for the
     * customer, or from the product master.
     */
    public record LineRequest(
            @NotNull Long productId,
            @NotNull @Positive BigDecimal quantity) {
    }

    public record SalesOrderRequest(
            @NotNull Long customerId,
            @NotNull LocalDate orderDate,
            LocalDate expectedDispatchDate,
            @Size(max = 500) String notes,
            @NotEmpty List<@Valid LineRequest> items) {
    }

    /**
     * Administrator's edit of a submitted order. unitPrice is optional. When it is given and differs from the price
     * list, the edit must carry a reason.
     */
    public record EditLineRequest(
            @NotNull Long productId,
            @NotNull @Positive BigDecimal quantity,
            @PositiveOrZero BigDecimal unitPrice) {
    }

    public record EditLinesRequest(
            @NotEmpty List<@Valid EditLineRequest> lines,
            @Size(max = 255) String reason) {
    }

    /**
     * Approval. When stock is short, the order is approved only if partialFulfilmentAuthorised is true and a reason is
     * given. The short lines are then reduced to what is available, and the original quantity is kept.
     */
    public record ApproveRequest(
            Boolean partialFulfilmentAuthorised,
            @Size(max = 255) String partialFulfilmentReason) {
    }

    public record RejectRequest(
            @Size(max = 255) String reason) {
    }

    public record LineResponse(
            Long id,
            Long productId,
            String sku,
            String productName,
            String unitCode,
            BigDecimal quantity,
            BigDecimal unitPrice,
            BigDecimal gstRate,
            BigDecimal taxableAmount,
            BigDecimal taxAmount,
            BigDecimal lineTotal,
            BigDecimal originalQuantity,
            BigDecimal originalUnitPrice) {

        public static LineResponse from(SalesOrderItem item) {
            return new LineResponse(item.getId(), item.getProduct().getId(), item.getProduct().getSku(),
                    item.getProduct().getName(), item.getProduct().getUnit().getCode(), item.getQuantity(),
                    item.getUnitPrice(), item.getGstRate(), item.getTaxableAmount(), item.getTaxAmount(),
                    item.getLineTotal(), item.getOriginalQuantity(), item.getOriginalUnitPrice());
        }
    }

    public record EventResponse(String eventType, String actor, Instant occurredAt, String details) {

        public static EventResponse from(SalesOrderEvent event) {
            return new EventResponse(event.getEventType().name(), event.getActorUsername(), event.getOccurredAt(),
                    event.getDetails());
        }
    }

    /**
     * One order. Lists leave out events and the invoice number, so they stay small. The detail view includes both.
     */
    public record SalesOrderResponse(
            Long id,
            String orderNo,
            Long customerId,
            String customerName,
            CustomerType customerType,
            LocalDate orderDate,
            LocalDate expectedDispatchDate,
            Instant submittedAt,
            SalesOrderStatus status,
            BigDecimal taxableTotal,
            BigDecimal taxTotal,
            BigDecimal grandTotal,
            String createdBy,
            String approvedBy,
            Instant approvedAt,
            String rejectionReason,
            boolean partialFulfilmentAuthorised,
            String partialFulfilmentReason,
            String invoiceNo,
            String notes,
            List<LineResponse> items,
            List<EventResponse> events) {

        public static SalesOrderResponse from(SalesOrder order, String invoiceNo, boolean withEvents) {
            return new SalesOrderResponse(order.getId(), order.getOrderNo(), order.getCustomer().getId(),
                    order.getCustomer().getName(), order.getCustomer().getCustomerType(), order.getOrderDate(),
                    order.getExpectedDispatchDate(), order.getSubmittedAt(), order.getStatus(),
                    order.getTaxableTotal(), order.getTaxTotal(), order.getGrandTotal(),
                    order.getCreatedBy().getUsername(),
                    order.getApprovedBy() == null ? null : order.getApprovedBy().getUsername(),
                    order.getApprovedAt(), order.getRejectionReason(), order.isPartialFulfilmentAuthorised(),
                    order.getPartialFulfilmentReason(), invoiceNo, order.getNotes(),
                    order.getItems().stream().map(LineResponse::from).toList(),
                    withEvents ? order.getEvents().stream().map(EventResponse::from).toList() : null);
        }
    }

    /** Stock check for one order. sufficient is false when any line exceeds the available quantity. */
    public record AvailabilityLine(
            Long productId,
            String sku,
            String productName,
            String unitCode,
            BigDecimal requested,
            BigDecimal onHand,
            BigDecimal reservedByOtherOrders,
            BigDecimal available,
            BigDecimal shortage) {
    }

    public record AvailabilityResponse(
            Long orderId,
            String orderNo,
            SalesOrderStatus status,
            boolean sufficient,
            List<AvailabilityLine> lines) {
    }

    /** A product a salesman can order, priced for one customer. */
    public record ProductQuoteResponse(
            Long productId,
            String sku,
            String name,
            String unitCode,
            BigDecimal packSize,
            BigDecimal gstRate,
            BigDecimal unitPrice,
            String priceSource,
            BigDecimal availableQuantity,
            boolean inStock) {
    }

    /** Sales by customer. salesValue counts approved and later orders. Pending counts submitted orders. */
    public record CustomerSalesRow(
            Long customerId,
            String customerName,
            CustomerType customerType,
            String stateName,
            long orderCount,
            long pendingCount,
            BigDecimal salesValue,
            LocalDate lastOrderDate) {
    }

    public record CustomerSalesResponse(
            LocalDate from,
            LocalDate to,
            long totalOrders,
            BigDecimal totalSalesValue,
            List<CustomerSalesRow> customers) {
    }
}
