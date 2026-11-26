package com.nexora.controller;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.pricelist.PriceListDtos.PriceListRequest;
import com.nexora.dto.pricelist.PriceListDtos.PriceListResponse;
import com.nexora.dto.pricelist.PriceListDtos.PriceListUpdateRequest;
import com.nexora.enums.CustomerType;
import com.nexora.service.PriceListService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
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
@RequestMapping("/api/price-lists")
public class PriceListController {

    private final PriceListService priceLists;

    public PriceListController(PriceListService priceLists) {
        this.priceLists = priceLists;
    }

    @GetMapping
    public PageResponse<PriceListResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) CustomerType customerType,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "effectiveFrom", direction = org.springframework.data.domain.Sort.Direction.DESC)
            Pageable pageable) {
        return priceLists.list(q, customerType, active, pageable);
    }

    @GetMapping("/{id}")
    public PriceListResponse get(@PathVariable Long id) {
        return priceLists.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PriceListResponse create(@Valid @RequestBody PriceListRequest request) {
        return priceLists.create(request);
    }

    @PutMapping("/{id}")
    public PriceListResponse update(@PathVariable Long id, @Valid @RequestBody PriceListUpdateRequest request) {
        return priceLists.update(id, request);
    }

    @PostMapping("/{id}/activate")
    public PriceListResponse activate(@PathVariable Long id) {
        return priceLists.setActive(id, true);
    }

    @PostMapping("/{id}/deactivate")
    public PriceListResponse deactivate(@PathVariable Long id) {
        return priceLists.setActive(id, false);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        priceLists.delete(id);
    }
}