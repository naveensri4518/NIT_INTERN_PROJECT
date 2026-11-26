package com.nexora.service;

import com.nexora.dto.production.ProductionSettingsDtos.SettingsRequest;
import com.nexora.dto.production.ProductionSettingsDtos.SettingsResponse;
import com.nexora.entity.ProductionSettings;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.ProductionSettingsRepository;
import com.nexora.security.Access;
import java.time.Instant;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Consumption and yield tolerances. Changing them affects only runs planned afterwards. */
@Service
public class ProductionSettingsService {

    private final ProductionSettingsRepository settings;
    private final CurrentUserService currentUser;
    private final AuditService audit;

    public ProductionSettingsService(ProductionSettingsRepository settings,
                                     CurrentUserService currentUser,
                                     AuditService audit) {
        this.settings = settings;
        this.currentUser = currentUser;
        this.audit = audit;
    }

    /** The settings row. The migration creates it, so it always exists. */
    @Transactional(readOnly = true)
    public ProductionSettings current() {
        return settings.findById(ProductionSettings.SINGLETON_ID)
                .orElseThrow(() -> new ResourceNotFoundException("Production settings are missing."));
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public SettingsResponse get() {
        return toResponse(current());
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public SettingsResponse update(SettingsRequest request) {
        ProductionSettings row = current();
        String before = row.getConsumptionTolerancePct().toPlainString() + "% / " + row.getYieldTolerancePct().toPlainString() + "%";
        row.setConsumptionTolerancePct(request.consumptionTolerancePct());
        row.setYieldTolerancePct(request.yieldTolerancePct());
        row.setUpdatedBy(currentUser.current());
        row.setUpdatedAt(Instant.now());
        audit.record("PRODUCTION_TOLERANCES_CHANGED", "PRODUCTION_SETTINGS", "1",
                before + " to " + request.consumptionTolerancePct().toPlainString() + "% / "
                        + request.yieldTolerancePct().toPlainString() + "%");
        return toResponse(row);
    }

    private static SettingsResponse toResponse(ProductionSettings row) {
        return new SettingsResponse(
                row.getConsumptionTolerancePct(),
                row.getYieldTolerancePct(),
                row.getUpdatedBy() == null ? null : row.getUpdatedBy().getUsername(),
                row.getUpdatedAt());
    }
}
