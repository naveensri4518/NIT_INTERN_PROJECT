package com.nexora.controller;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.purchase.PurchaseDtos.PurchaseRequest;
import com.nexora.dto.purchase.PurchaseDtos.PurchaseResponse;
import com.nexora.security.Access;
import com.nexora.service.PurchaseService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/purchases")
public class PurchaseController {

    private final PurchaseService purchases;

    public PurchaseController(PurchaseService purchases) {
        this.purchases = purchases;
    }

    @GetMapping
    @PreAuthorize(Access.OPERATIONS_READERS)
    public PageResponse<PurchaseResponse> list(@PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return purchases.list(pageable);
    }

    @GetMapping("/{id}")
    @PreAuthorize(Access.OPERATIONS_READERS)
    public PurchaseResponse get(@PathVariable Long id) {
        return purchases.get(id);
    }

    @PostMapping
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @ResponseStatus(HttpStatus.CREATED)
    public PurchaseResponse create(@Valid @RequestBody PurchaseRequest request) {
        return purchases.create(request);
    }

    /** Posts the receipt to stock. Only a draft can be received. */
    @PostMapping("/{id}/receive")
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    public PurchaseResponse receive(@PathVariable Long id) {
        return purchases.receive(id);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    public PurchaseResponse cancel(@PathVariable Long id) {
        return purchases.cancel(id);
    }
}
