package com.nexora.controller;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.sales.SalesOrderDtos.ApproveRequest;
import com.nexora.dto.sales.SalesOrderDtos.AvailabilityResponse;
import com.nexora.dto.sales.SalesOrderDtos.CustomerSalesResponse;
import com.nexora.dto.sales.SalesOrderDtos.EditLinesRequest;
import com.nexora.dto.sales.SalesOrderDtos.RejectRequest;
import com.nexora.dto.sales.SalesOrderDtos.SalesOrderRequest;
import com.nexora.dto.sales.SalesOrderDtos.SalesOrderResponse;
import com.nexora.enums.SalesOrderStatus;
import com.nexora.security.Access;
import com.nexora.service.SalesOrderService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sales-orders")
public class SalesOrderController {

    private final SalesOrderService orders;

    public SalesOrderController(SalesOrderService orders) {
        this.orders = orders;
    }

    /**
     * Order history. Salesmen get their own orders. Administrators get all of them, and can filter the incoming queue
     * with status=SUBMITTED.
     */
    @GetMapping
    @PreAuthorize(Access.COMMERCIAL_READERS)
    public PageResponse<SalesOrderResponse> list(
            @RequestParam(required = false) SalesOrderStatus status,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return orders.list(status, customerId, from, to, pageable);
    }

    /** Sales by customer over an order-date range. Salesmen see their own customers only. */
    @GetMapping("/customer-sales")
    @PreAuthorize(Access.COMMERCIAL_READERS)
    public CustomerSalesResponse customerSales(@RequestParam(required = false) LocalDate from,
                                               @RequestParam(required = false) LocalDate to) {
        return orders.customerSales(from, to);
    }

    @GetMapping("/{id}")
    @PreAuthorize(Access.COMMERCIAL_READERS)
    public SalesOrderResponse get(@PathVariable Long id) {
        return orders.get(id);
    }

    @PostMapping
    @PreAuthorize(Access.ADMIN_OR_SALESMAN)
    @ResponseStatus(HttpStatus.CREATED)
    public SalesOrderResponse create(@Valid @RequestBody SalesOrderRequest request) {
        return orders.create(request);
    }

    /** Administrator changes the lines of a submitted order, including prices, with a reason. */
    @PutMapping("/{id}/lines")
    @PreAuthorize(Access.ADMIN)
    public SalesOrderResponse editLines(@PathVariable Long id, @Valid @RequestBody EditLinesRequest request) {
        return orders.editLines(id, request);
    }

    /** Approves a submitted order. Short orders are refused unless partial fulfilment is authorised with a reason. */
    @PostMapping("/{id}/approve")
    @PreAuthorize(Access.ADMIN)
    public SalesOrderResponse approve(@PathVariable Long id,
                                      @RequestBody(required = false) ApproveRequest request) {
        return orders.approve(id, request);
    }

    @PostMapping("/{id}/reject")
    @PreAuthorize(Access.ADMIN)
    public SalesOrderResponse reject(@PathVariable Long id, @RequestBody(required = false) RejectRequest request) {
        return orders.reject(id, request);
    }

    /** Requested, on hand, reserved by other orders, available and shortage for each line. */
    @GetMapping("/{id}/availability")
    @PreAuthorize(Access.ADMIN)
    public AvailabilityResponse availability(@PathVariable Long id) {
        return orders.availability(id);
    }
}