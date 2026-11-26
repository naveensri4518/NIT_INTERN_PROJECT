package com.nexora.controller;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.master.MasterDtos.MaterialRequest;
import com.nexora.dto.master.MasterDtos.MaterialResponse;
import com.nexora.enums.ValuationMethod;
import com.nexora.service.MaterialService;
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

/** Raw materials and packaging materials. Both use the same shape and the same endpoints under separate paths. */
@RestController
@RequestMapping("/api")
public class MaterialController {

    private final MaterialService materials;

    public MaterialController(MaterialService materials) {
        this.materials = materials;
    }

    @GetMapping("/raw-materials")
    public PageResponse<MaterialResponse> listRaw(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ValuationMethod valuationMethod,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return materials.listRaw(q, valuationMethod, active, pageable);
    }

    @GetMapping("/raw-materials/{id}")
    public MaterialResponse getRaw(@PathVariable Long id) {
        return materials.getRaw(id);
    }

    @PostMapping("/raw-materials")
    @ResponseStatus(HttpStatus.CREATED)
    public MaterialResponse createRaw(@Valid @RequestBody MaterialRequest request) {
        return materials.createRaw(request);
    }

    @PutMapping("/raw-materials/{id}")
    public MaterialResponse updateRaw(@PathVariable Long id, @Valid @RequestBody MaterialRequest request) {
        return materials.updateRaw(id, request);
    }

    @PostMapping("/raw-materials/{id}/activate")
    public MaterialResponse activateRaw(@PathVariable Long id) {
        return materials.setRawActive(id, true);
    }

    @PostMapping("/raw-materials/{id}/deactivate")
    public MaterialResponse deactivateRaw(@PathVariable Long id) {
        return materials.setRawActive(id, false);
    }

    @DeleteMapping("/raw-materials/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRaw(@PathVariable Long id) {
        materials.deleteRaw(id);
    }

    @GetMapping("/packaging-materials")
    public PageResponse<MaterialResponse> listPackaging(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) ValuationMethod valuationMethod,
            @RequestParam(required = false) Boolean active,
            @PageableDefault(size = 20, sort = "name") Pageable pageable) {
        return materials.listPackaging(q, valuationMethod, active, pageable);
    }

    @GetMapping("/packaging-materials/{id}")
    public MaterialResponse getPackaging(@PathVariable Long id) {
        return materials.getPackaging(id);
    }

    @PostMapping("/packaging-materials")
    @ResponseStatus(HttpStatus.CREATED)
    public MaterialResponse createPackaging(@Valid @RequestBody MaterialRequest request) {
        return materials.createPackaging(request);
    }

    @PutMapping("/packaging-materials/{id}")
    public MaterialResponse updatePackaging(@PathVariable Long id, @Valid @RequestBody MaterialRequest request) {
        return materials.updatePackaging(id, request);
    }

    @PostMapping("/packaging-materials/{id}/activate")
    public MaterialResponse activatePackaging(@PathVariable Long id) {
        return materials.setPackagingActive(id, true);
    }

    @PostMapping("/packaging-materials/{id}/deactivate")
    public MaterialResponse deactivatePackaging(@PathVariable Long id) {
        return materials.setPackagingActive(id, false);
    }

    @DeleteMapping("/packaging-materials/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deletePackaging(@PathVariable Long id) {
        materials.deletePackaging(id);
    }
}