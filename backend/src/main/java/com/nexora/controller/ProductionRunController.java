package com.nexora.controller;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.production.ProductionReportDtos.ProductionReportResponse;
import com.nexora.dto.production.ProductionRunDtos.CompleteRunRequest;
import com.nexora.dto.production.ProductionRunDtos.PreviewResponse;
import com.nexora.dto.production.ProductionRunDtos.ProductionRunRequest;
import com.nexora.dto.production.ProductionRunDtos.ProductionRunResponse;
import com.nexora.enums.ProductionRunStatus;
import com.nexora.security.Access;
import com.nexora.service.ProductionReportService;
import com.nexora.service.ProductionService;
import jakarta.validation.Valid;
import java.math.BigDecimal;
import java.time.LocalDate;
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
@RequestMapping("/api/production-runs")
public class ProductionRunController {

    private final ProductionService production;
    private final ProductionReportService reports;

    public ProductionRunController(ProductionService production, ProductionReportService reports) {
        this.production = production;
        this.reports = reports;
    }

    /** Production history. Filter by product, status, run-date range, or only runs with an alert. */
    @GetMapping
    @PreAuthorize(Access.OPERATIONS_READERS)
    public PageResponse<ProductionRunResponse> list(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) ProductionRunStatus status,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(defaultValue = "false") boolean flaggedOnly,
            @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.DESC) Pageable pageable) {
        return production.list(productId, status, from, to, flaggedOnly, pageable);
    }

    /** Planned consumption and stock on hand for a BOM and batch count. */
    @GetMapping("/preview")
    @PreAuthorize(Access.OPERATIONS_READERS)
    public PreviewResponse preview(@RequestParam Long bomId, @RequestParam BigDecimal batchCount) {
        return production.preview(bomId, batchCount);
    }

    /** Production report over completed runs. Dates are run dates and both ends are optional. */
    @GetMapping("/report")
    @PreAuthorize(Access.OPERATIONS_READERS)
    public ProductionReportResponse report(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @RequestParam(required = false) Long productId) {
        return reports.report(from, to, productId);
    }

    @GetMapping("/{id}")
    @PreAuthorize(Access.OPERATIONS_READERS)
    public ProductionRunResponse get(@PathVariable Long id) {
        return production.get(id);
    }

    @PostMapping
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @ResponseStatus(HttpStatus.CREATED)
    public ProductionRunResponse create(@Valid @RequestBody ProductionRunRequest request) {
        return production.create(request);
    }

    @PostMapping("/{id}/start")
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    public ProductionRunResponse start(@PathVariable Long id) {
        return production.start(id);
    }

    /** Posts actual issues, damage, good output and expenses to stock. Runs once. */
    @PostMapping("/{id}/complete")
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    public ProductionRunResponse complete(@PathVariable Long id, @Valid @RequestBody CompleteRunRequest request) {
        return production.complete(id, request);
    }

    @PostMapping("/{id}/cancel")
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    public ProductionRunResponse cancel(@PathVariable Long id) {
        return production.cancel(id);
    }
}