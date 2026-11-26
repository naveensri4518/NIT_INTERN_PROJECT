package com.nexora.controller;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.master.MasterDtos.CategoryRequest;
import com.nexora.dto.master.MasterDtos.CategoryResponse;
import com.nexora.dto.master.MasterDtos.CategoryUpdateRequest;
import com.nexora.dto.master.MasterDtos.UnitRequest;
import com.nexora.dto.master.MasterDtos.UnitResponse;
import com.nexora.dto.master.MasterDtos.UnitUpdateRequest;
import com.nexora.enums.UnitType;
import com.nexora.service.ReferenceDataService;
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

/** Units of measure and product categories. */
@RestController
@RequestMapping("/api/reference")
public class ReferenceDataController {

    private final ReferenceDataService referenceData;

    public ReferenceDataController(ReferenceDataService referenceData) {
        this.referenceData = referenceData;
    }

    @GetMapping("/units")
    public PageResponse<UnitResponse> units(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UnitType unitType,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 50, sort = "code") Pageable pageable) {
        return referenceData.listUnits(q, unitType, active, pageable);
    }

    @GetMapping("/units/{id}")
    public UnitResponse unit(@PathVariable Long id) {
        return referenceData.getUnit(id);
    }

    @PostMapping("/units")
    @ResponseStatus(HttpStatus.CREATED)
    public UnitResponse createUnit(@Valid @RequestBody UnitRequest request) {
        return referenceData.createUnit(request);
    }

    @PutMapping("/units/{id}")
    public UnitResponse updateUnit(@PathVariable Long id, @Valid @RequestBody UnitUpdateRequest request) {
        return referenceData.updateUnit(id, request);
    }

    @PostMapping("/units/{id}/activate")
    public UnitResponse activateUnit(@PathVariable Long id) {
        return referenceData.setUnitActive(id, true);
    }

    @PostMapping("/units/{id}/deactivate")
    public UnitResponse deactivateUnit(@PathVariable Long id) {
        return referenceData.setUnitActive(id, false);
    }

    @DeleteMapping("/units/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteUnit(@PathVariable Long id) {
        referenceData.deleteUnit(id);
    }

    @GetMapping("/product-categories")
    public PageResponse<CategoryResponse> categories(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 50, sort = "name") Pageable pageable) {
        return referenceData.listCategories(q, active, pageable);
    }

    @GetMapping("/product-categories/{id}")
    public CategoryResponse category(@PathVariable Long id) {
        return referenceData.getCategory(id);
    }

    @PostMapping("/product-categories")
    @ResponseStatus(HttpStatus.CREATED)
    public CategoryResponse createCategory(@Valid @RequestBody CategoryRequest request) {
        return referenceData.createCategory(request);
    }

    @PutMapping("/product-categories/{id}")
    public CategoryResponse updateCategory(@PathVariable Long id, @Valid @RequestBody CategoryUpdateRequest request) {
        return referenceData.updateCategory(id, request);
    }

    @PostMapping("/product-categories/{id}/activate")
    public CategoryResponse activateCategory(@PathVariable Long id) {
        return referenceData.setCategoryActive(id, true);
    }

    @PostMapping("/product-categories/{id}/deactivate")
    public CategoryResponse deactivateCategory(@PathVariable Long id) {
        return referenceData.setCategoryActive(id, false);
    }

    @DeleteMapping("/product-categories/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteCategory(@PathVariable Long id) {
        referenceData.deleteCategory(id);
    }
}