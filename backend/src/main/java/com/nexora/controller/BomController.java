package com.nexora.controller;

import com.nexora.dto.bom.BomDtos.BomRequest;
import com.nexora.dto.bom.BomDtos.BomResponse;
import com.nexora.dto.common.PageResponse;
import com.nexora.enums.BomStatus;
import com.nexora.service.BomService;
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
@RequestMapping("/api/boms")
public class BomController {

    private final BomService boms;

    public BomController(BomService boms) {
        this.boms = boms;
    }

    @GetMapping
    public PageResponse<BomResponse> list(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) BomStatus status,
            @RequestParam(required = false) Long productId,
            @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return boms.list(q, status, productId, pageable);
    }

    @GetMapping("/{id}")
    public BomResponse get(@PathVariable Long id) {
        return boms.get(id);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public BomResponse create(@Valid @RequestBody BomRequest request) {
        return boms.create(request);
    }

    @PutMapping("/{id}")
    public BomResponse update(@PathVariable Long id, @Valid @RequestBody BomRequest request) {
        return boms.update(id, request);
    }

    @PostMapping("/{id}/activate")
    public BomResponse activate(@PathVariable Long id) {
        return boms.activate(id);
    }

    @PostMapping("/{id}/deactivate")
    public BomResponse deactivate(@PathVariable Long id) {
        return boms.deactivate(id);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Long id) {
        boms.delete(id);
    }
}