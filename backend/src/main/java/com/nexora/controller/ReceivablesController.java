package com.nexora.controller;

import com.nexora.dto.receivable.ReceivableDtos.CustomerStatement;
import com.nexora.dto.receivable.ReceivableDtos.ReceivablesSummary;
import com.nexora.security.Access;
import com.nexora.service.ReceivablesService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/receivables")
public class ReceivablesController {

    private final ReceivablesService receivables;

    public ReceivablesController(ReceivablesService receivables) {
        this.receivables = receivables;
    }

    /** Outstanding, overdue and advance balance for every customer. */
    @GetMapping
    @PreAuthorize(Access.INVOICE_READERS)
    public ReceivablesSummary summary() {
        return receivables.summary();
    }

    @GetMapping("/customers/{customerId}/statement")
    @PreAuthorize(Access.INVOICE_READERS)
    public CustomerStatement statement(@PathVariable Long customerId) {
        return receivables.statement(customerId);
    }
}