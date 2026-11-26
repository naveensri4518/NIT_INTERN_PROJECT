package com.nexora.controller;

import com.nexora.dto.sales.SalesOrderDtos.ProductQuoteResponse;
import com.nexora.security.Access;
import com.nexora.service.SalesCatalogService;
import java.util.List;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/sales")
public class SalesCatalogController {

    private static final int MAX_RESULTS = 50;

    private final SalesCatalogService catalog;

    public SalesCatalogController(SalesCatalogService catalog) {
        this.catalog = catalog;
    }

    /** Products matching the text, priced for the customer. Returns at most 50 results. */
    @GetMapping("/products")
    @PreAuthorize(Access.COMMERCIAL_READERS)
    public List<ProductQuoteResponse> products(@RequestParam Long customerId,
                                               @RequestParam(required = false) String q,
                                               @RequestParam(defaultValue = "20") int limit) {
        int size = Math.max(1, Math.min(limit, MAX_RESULTS));
        return catalog.search(customerId, q, size);
    }
}