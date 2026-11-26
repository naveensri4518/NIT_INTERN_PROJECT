package com.nexora.controller;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.dispatch.DispatchDtos.DispatchRequest;
import com.nexora.dto.dispatch.DispatchDtos.DispatchResponse;
import com.nexora.dto.dispatch.DispatchDtos.OpenInvoiceResponse;
import com.nexora.dto.dispatch.DispatchDtos.RemainingLineResponse;
import com.nexora.security.Access;
import com.nexora.service.DispatchService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dispatches")
public class DispatchController {

    private final DispatchService dispatches;

    public DispatchController(DispatchService dispatches) {
        this.dispatches = dispatches;
    }

    /** Dispatch history. Filter by invoice or by sales order. */
    @GetMapping
    @PreAuthorize(Access.OPERATIONS_READERS)
    public PageResponse<DispatchResponse> list(@RequestParam(required = false) Long invoiceId,
                                               @RequestParam(required = false) Long salesOrderId,
                                               @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return dispatches.list(invoiceId, salesOrderId, pageable);
    }

    @GetMapping("/{id}")
    @PreAuthorize(Access.OPERATIONS_READERS)
    public DispatchResponse get(@PathVariable Long id) {
        return dispatches.get(id);
    }

    /** Invoices with goods still to ship. Readable by operations roles. */
    @GetMapping("/open-invoices")
    @PreAuthorize(Access.OPERATIONS_READERS)
    public List<OpenInvoiceResponse> openInvoices() {
        return dispatches.openInvoices();
    }

    /** Quantity still to ship on each line of an invoice. */
    @GetMapping("/remaining")
    @PreAuthorize(Access.OPERATIONS_READERS)
    public List<RemainingLineResponse> remaining(@RequestParam Long invoiceId) {
        return dispatches.remaining(invoiceId);
    }

    /** Records a dispatch against an invoice and reduces stock. */
    @PostMapping
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @ResponseStatus(HttpStatus.CREATED)
    public DispatchResponse create(@Valid @RequestBody DispatchRequest request) {
        return dispatches.create(request);
    }
}