package com.nexora.controller;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.inventory.InventoryDtos.InventorySummaryResponse;
import com.nexora.dto.inventory.InventoryDtos.LedgerEntryResponse;
import com.nexora.dto.inventory.InventoryDtos.ReconciliationRequest;
import com.nexora.dto.inventory.InventoryDtos.ReconciliationResponse;
import com.nexora.dto.inventory.InventoryDtos.SalesReturnRequest;
import com.nexora.dto.inventory.InventoryDtos.StockAdjustmentRequest;
import com.nexora.dto.inventory.InventoryDtos.StockBalanceResponse;
import com.nexora.dto.inventory.InventoryDtos.StockMovementResponse;
import com.nexora.dto.inventory.InventoryDtos.UnitConversionRequest;
import com.nexora.dto.inventory.InventoryDtos.UnitConversionResponse;
import com.nexora.enums.ItemType;
import com.nexora.exception.FieldValidationException;
import com.nexora.security.Access;
import com.nexora.service.InventoryService;
import com.nexora.service.UnitConversionService;
import jakarta.validation.Valid;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Stock reads and manual stock postings. Purchases, production runs and dispatches have their own controllers,
 * because each one posts a whole document at once.
 */
@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private static final int MAX_PAGE_SIZE = 200;

    private final InventoryService inventory;
    private final UnitConversionService conversions;

    public InventoryController(InventoryService inventory, UnitConversionService conversions) {
        this.inventory = inventory;
        this.conversions = conversions;
    }

    /** Balances are derived from the ledger. Pass itemType to filter by one item kind. */
    @GetMapping("/balances")
    @PreAuthorize(Access.OPERATIONS_READERS)
    public List<StockBalanceResponse> balances(@RequestParam(required = false) ItemType itemType) {
        return inventory.balances(itemType);
    }

    @GetMapping("/summary")
    @PreAuthorize(Access.OPERATIONS_READERS)
    public InventorySummaryResponse summary() {
        return inventory.summary();
    }

    /** Item ledger in date order. Each row has the running balance after it. */
    @GetMapping("/ledger")
    @PreAuthorize(Access.OPERATIONS_READERS)
    public PageResponse<LedgerEntryResponse> ledger(
            @RequestParam ItemType itemType,
            @RequestParam Long itemId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "50") int size) {
        if (page < 0) {
            throw new FieldValidationException("page", "must be zero or more");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new FieldValidationException("size", "must be between 1 and " + MAX_PAGE_SIZE);
        }
        return inventory.ledger(itemType, itemId, page, size);
    }

    @PostMapping("/adjustments")
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @ResponseStatus(HttpStatus.CREATED)
    public StockMovementResponse adjust(@Valid @RequestBody StockAdjustmentRequest request) {
        return inventory.adjust(request);
    }

    @PostMapping("/sales-returns")
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @ResponseStatus(HttpStatus.CREATED)
    public StockMovementResponse salesReturn(@Valid @RequestBody SalesReturnRequest request) {
        return inventory.recordSalesReturn(request);
    }

    /** Physical stock count. Posts one adjustment per item that differs from the book balance. */
    @PostMapping("/reconciliations")
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @ResponseStatus(HttpStatus.CREATED)
    public ReconciliationResponse reconcile(@Valid @RequestBody ReconciliationRequest request) {
        return inventory.reconcile(request);
    }

    @GetMapping("/unit-conversions")
    @PreAuthorize(Access.OPERATIONS_READERS)
    public List<UnitConversionResponse> conversions(@RequestParam ItemType itemType, @RequestParam Long itemId) {
        return conversions.list(itemType, itemId);
    }

    @PostMapping("/unit-conversions")
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @ResponseStatus(HttpStatus.CREATED)
    public UnitConversionResponse createConversion(@Valid @RequestBody UnitConversionRequest request) {
        return conversions.create(request);
    }

    @DeleteMapping("/unit-conversions/{id}")
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteConversion(@PathVariable Long id) {
        conversions.delete(id);
    }
}
