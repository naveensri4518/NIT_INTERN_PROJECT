package com.nexora.controller;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.credit.CreditNoteDtos.CreditNoteRequest;
import com.nexora.dto.credit.CreditNoteDtos.CreditNoteResponse;
import com.nexora.dto.invoice.InvoiceDtos.InvoiceCancelRequest;
import com.nexora.dto.invoice.InvoiceDtos.InvoiceCreateRequest;
import com.nexora.dto.invoice.InvoiceDtos.InvoiceDetailResponse;
import com.nexora.dto.invoice.InvoiceDtos.InvoiceSummaryResponse;
import com.nexora.enums.InvoiceStatus;
import com.nexora.security.Access;
import com.nexora.service.CreditNoteService;
import com.nexora.service.InvoicePdfService;
import com.nexora.service.InvoiceService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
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
@RequestMapping("/api/invoices")
public class InvoiceController {

    private final InvoiceService invoices;
    private final CreditNoteService creditNotes;
    private final InvoicePdfService pdf;

    public InvoiceController(InvoiceService invoices, CreditNoteService creditNotes, InvoicePdfService pdf) {
        this.invoices = invoices;
        this.creditNotes = creditNotes;
        this.pdf = pdf;
    }

    @GetMapping
    @PreAuthorize(Access.INVOICE_READERS)
    public PageResponse<InvoiceSummaryResponse> list(
            @RequestParam(required = false) InvoiceStatus status,
            @RequestParam(required = false) Long customerId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return invoices.list(status, customerId, from, to, pageable);
    }

    @GetMapping("/{id}")
    @PreAuthorize(Access.INVOICE_READERS)
    public InvoiceDetailResponse get(@PathVariable Long id) {
        return invoices.get(id);
    }

    /** Issues an invoice from an approved order. The number is assigned from the financial-year sequence. */
    @PostMapping
    @PreAuthorize(Access.ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    public InvoiceDetailResponse create(@Valid @RequestBody InvoiceCreateRequest request) {
        return invoices.create(request);
    }

    /** Cancels an invoice with no payments, credit notes or dispatches. Otherwise use a credit note. */
    @PostMapping("/{id}/cancel")
    @PreAuthorize(Access.ADMIN)
    public InvoiceDetailResponse cancel(@PathVariable Long id, @Valid @RequestBody InvoiceCancelRequest request) {
        return invoices.cancel(id, request);
    }

    /** Credits part of an invoice. The credit note is numbered in the financial year and tax is reversed. */
    @PostMapping("/{id}/credit-notes")
    @PreAuthorize(Access.ADMIN)
    @ResponseStatus(HttpStatus.CREATED)
    public CreditNoteResponse creditNote(@PathVariable Long id, @Valid @RequestBody CreditNoteRequest request) {
        return creditNotes.create(id, request);
    }

    /** Downloadable A4 PDF of the invoice. */
    @GetMapping(value = "/{id}/pdf", produces = MediaType.APPLICATION_PDF_VALUE)
    @PreAuthorize(Access.INVOICE_READERS)
    public ResponseEntity<byte[]> pdf(@PathVariable Long id) {
        InvoiceDetailResponse invoice = invoices.get(id);
        byte[] document = pdf.render(id);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + invoice.invoiceNo().replace('/', '-') + ".pdf\"")
                .contentType(MediaType.APPLICATION_PDF)
                .body(document);
    }
}