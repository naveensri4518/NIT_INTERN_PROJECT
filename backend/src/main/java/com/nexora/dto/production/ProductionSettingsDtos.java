package com.nexora.dto.production;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;
import java.math.BigDecimal;
import java.time.Instant;

public final class ProductionSettingsDtos {

    private ProductionSettingsDtos() {
    }

    /** Tolerances apply to runs planned after the change. Existing runs keep the values they were planned with. */
    public record SettingsResponse(
            BigDecimal consumptionTolerancePct,
            BigDecimal yieldTolerancePct,
            String updatedBy,
            Instant updatedAt) {
    }

    public record SettingsRequest(
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal consumptionTolerancePct,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal yieldTolerancePct) {
    }
}