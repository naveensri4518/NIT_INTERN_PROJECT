package com.nexora.dto.bom;

import com.nexora.entity.BillOfMaterial;
import com.nexora.entity.BomItem;
import com.nexora.enums.BomStatus;
import com.nexora.enums.ItemType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class BomDtos {

    private BomDtos() {
    }

    /** itemType must be RAW_MATERIAL or PACKAGING_MATERIAL. The service rejects other values. */
    public record BomItemRequest(
            @NotNull ItemType itemType,
            @NotNull Long itemId,
            @NotNull @Positive BigDecimal quantity,
            @DecimalMin("0") @DecimalMax("100") BigDecimal wastagePercent) {
    }

    public record BomRequest(
            @NotNull Long productId,
            @NotNull @Positive BigDecimal batchOutputQuantity,
            LocalDate effectiveFrom,
            @Size(max = 500) String notes,
            @NotEmpty List<@Valid BomItemRequest> items) {
    }

    public record BomItemResponse(
            Long id,
            ItemType itemType,
            Long itemId,
            String itemCode,
            String itemName,
            BigDecimal quantity,
            String unitCode,
            BigDecimal wastagePercent) {
    }

    public record BomResponse(
            Long id,
            Long productId,
            String productSku,
            String productName,
            int version,
            BomStatus status,
            BigDecimal batchOutputQuantity,
            LocalDate effectiveFrom,
            String notes,
            List<BomItemResponse> items) {

        public static BomResponse from(BillOfMaterial bom, List<BomItemResponse> items) {
            return new BomResponse(bom.getId(), bom.getProduct().getId(), bom.getProduct().getSku(),
                    bom.getProduct().getName(), bom.getVersion(), bom.getStatus(), bom.getBatchOutputQuantity(),
                    bom.getEffectiveFrom(), bom.getNotes(), items);
        }

        public static BomItemResponse itemResponse(BomItem item) {
            if (item.getRawMaterial() != null) {
                return new BomItemResponse(item.getId(), ItemType.RAW_MATERIAL, item.getRawMaterial().getId(),
                        item.getRawMaterial().getCode(), item.getRawMaterial().getName(), item.getQuantity(),
                        item.getUnit().getCode(), item.getWastagePercent());
            }
            return new BomItemResponse(item.getId(), ItemType.PACKAGING_MATERIAL, item.getPackagingMaterial().getId(),
                    item.getPackagingMaterial().getCode(), item.getPackagingMaterial().getName(), item.getQuantity(),
                    item.getUnit().getCode(), item.getWastagePercent());
        }
    }
}
