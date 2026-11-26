package com.nexora.controller;

import com.nexora.dto.production.ProductionSettingsDtos.SettingsRequest;
import com.nexora.dto.production.ProductionSettingsDtos.SettingsResponse;
import com.nexora.security.Access;
import com.nexora.service.ProductionSettingsService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/production-settings")
public class ProductionSettingsController {

    private final ProductionSettingsService settings;

    public ProductionSettingsController(ProductionSettingsService settings) {
        this.settings = settings;
    }

    @GetMapping
    @PreAuthorize(Access.OPERATIONS_READERS)
    public SettingsResponse get() {
        return settings.get();
    }

    @PutMapping
    @PreAuthorize(Access.ADMIN)
    public SettingsResponse update(@Valid @RequestBody SettingsRequest request) {
        return settings.update(request);
    }
}