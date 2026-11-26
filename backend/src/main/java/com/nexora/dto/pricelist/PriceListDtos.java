package com.nexora.dto.pricelist;

import com.nexora.entity.PriceList;
import com.nexora.entity.PriceListItem;
import com.nexora.enums.CustomerType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

public final class PriceListDtos {

    private PriceListDtos() {
    }

    public record PriceListItemRequest(
            @NotNull Long productId,
            @NotNull @PositiveOrZero BigDecimal unitPrice) {
    }

    /**
     * Price list header and lines. The code cannot change after creation. The item list replaces the existing lines
     * on update.
     */
    public record PriceListRequest(
            @NotBlank @Size(max = 30) String code,
            @NotBlank @Size(max = 120) String name,
            CustomerType customerType,
            @NotNull LocalDate effectiveFrom,
            LocalDate effectiveTo,
            @Size(max = 500) String notes,
            Boolean active,
            @NotEmpty List<@Valid PriceListItemRequest> items) {
    }

    public record PriceListUpdateRequest(
            @NotBlank @Size(max = 120) String name,
            CustomerType customerType,
            @NotNull LocalDate effectiveFrom,
            LocalDate effectiveTo,
            @Size(max = 500) String notes,
            Boolean active,
            @NotEmpty List<@Valid PriceListItemRequest> items) {
    }

    public record PriceListLineResponse(
            Long id,
            Long productId,
            String sku,
            String productName,
            BigDecimal unitPrice) {

        public static PriceListLineResponse from(PriceListItem item) {
            return new PriceListLineResponse(item.getId(), item.getProduct().getId(), item.getProduct().getSku(),
                    item.getProduct().getName(), item.getUnitPrice());
        }
    }

    public record PriceListResponse(
            Long id,
            String code,
            String name,
            CustomerType customerType,
            LocalDate effectiveFrom,
            LocalDate effectiveTo,
            boolean active,
            String notes,
            List<PriceListLineResponse> items) {

        public static PriceListResponse from(PriceList list) {
            return new PriceListResponse(list.getId(), list.getCode(), list.getName(), list.getCustomerType(),
                    list.getEffectiveFrom(), list.getEffectiveTo(), list.isActive(), list.getNotes(),
                    list.getItems().stream().map(PriceListLineResponse::from).toList());
        }
    }
}
