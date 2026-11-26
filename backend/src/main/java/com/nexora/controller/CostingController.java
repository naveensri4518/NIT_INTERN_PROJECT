package com.nexora.controller;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.costing.CostingDtos.BackfillResponse;
import com.nexora.dto.costing.CostingDtos.ProductProfitability;
import com.nexora.dto.costing.CostingDtos.RunCostDetail;
import com.nexora.dto.costing.CostingDtos.RunCostSummary;
import com.nexora.service.CostingService;
import java.time.LocalDate;
import java.util.List;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Product costing reads and the costing backfill. Access rules are on the service methods. Production users cannot
 * read costs or margins.
 */
@RestController
@RequestMapping("/api/costing")
public class CostingController {

    private final CostingService costing;

    public CostingController(CostingService costing) {
        this.costing = costing;
    }

    /** Completed runs with their cost per packet and margin. */
    @GetMapping("/runs")
    public PageResponse<RunCostSummary> runs(
            @RequestParam(required = false) Long productId,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @PageableDefault(size = 20, sort = "runDate", direction = Sort.Direction.DESC) Pageable pageable) {
        return costing.runs(productId, from, to, pageable);
    }

    /** One run's cost breakdown, with the weighted average rate of each material. */
    @GetMapping("/runs/{id}")
    public RunCostDetail run(@PathVariable Long id) {
        return costing.detail(id);
    }

    /** Profitability of each product over the costed runs in the date range. */
    @GetMapping("/products")
    public List<ProductProfitability> products(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to) {
        return costing.products(from, to);
    }

    /**
     * Costs completed runs that have no cost snapshot. Safe to repeat: runs already costed are skipped. Admin only.
     */
    @PostMapping("/backfill")
    public BackfillResponse backfill() {
        return costing.backfill();
    }
}
