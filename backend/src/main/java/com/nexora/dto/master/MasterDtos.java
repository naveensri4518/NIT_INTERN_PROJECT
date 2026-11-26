package com.nexora.dto.master;

import com.nexora.entity.Customer;
import com.nexora.entity.PackagingMaterial;
import com.nexora.entity.Product;
import com.nexora.entity.ProductCategory;
import com.nexora.entity.RawMaterial;
import com.nexora.entity.Supplier;
import com.nexora.entity.UnitOfMeasure;
import com.nexora.enums.CustomerType;
import com.nexora.enums.UnitType;
import com.nexora.enums.ValuationMethod;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/**
 * Request and response records for master data. Format rules are enforced here. Rules that need other data (state
 * code against GSTIN, duplicates, referenced records) are enforced in the services.
 *
 * <p>Money fields are BigDecimal. Quantities and rates are never double or float.
 */
public final class MasterDtos {

    public static final String GSTIN_PATTERN = "^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$";
    public static final String STATE_CODE_PATTERN = "^[0-9]{2}$";
    public static final String PHONE_PATTERN = "^\\+?[0-9 ()-]{6,20}$";
    public static final String HSN_PATTERN = "^[0-9]{4,8}$";

    private MasterDtos() {
    }

    // ----- Units and product categories ------------------------------------------

    public record UnitRequest(
            @NotBlank @Size(max = 10) @Pattern(regexp = "^[A-Z0-9]+$", message = "must be upper case letters or digits")
            String code,
            @NotBlank @Size(max = 50) String name,
            @NotNull UnitType unitType) {
    }

    /** The unit code cannot be changed after creation, because stock and documents refer to it. */
    public record UnitUpdateRequest(
            @NotBlank @Size(max = 50) String name,
            @NotNull UnitType unitType) {
    }

    public record UnitResponse(Long id, String code, String name, UnitType unitType, boolean active) {

        public static UnitResponse from(UnitOfMeasure unit) {
            return new UnitResponse(unit.getId(), unit.getCode(), unit.getName(), unit.getUnitType(), unit.isActive());
        }
    }

    public record CategoryRequest(
            @NotBlank @Size(max = 20) @Pattern(regexp = "^[A-Z0-9]+$", message = "must be upper case letters or digits")
            String code,
            @NotBlank @Size(max = 100) String name,
            @Size(max = 255) String description) {
    }

    public record CategoryUpdateRequest(
            @NotBlank @Size(max = 100) String name,
            @Size(max = 255) String description) {
    }

    public record CategoryResponse(Long id, String code, String name, String description, boolean active) {

        public static CategoryResponse from(ProductCategory category) {
            return new CategoryResponse(category.getId(), category.getCode(), category.getName(),
                    category.getDescription(), category.isActive());
        }
    }

    // ----- Customers ----------------------------------------------------------

    /**
     * Customer master. GSTIN is optional for unregistered customers. The state code must match the GSTIN prefix when a
     * GSTIN is given, and the service checks that.
     */
    public record CustomerRequest(
            @NotBlank @Size(max = 20) String code,
            @NotBlank @Size(max = 150) String name,
            @NotNull CustomerType customerType,
            @Pattern(regexp = GSTIN_PATTERN, message = "must be a valid 15-character GSTIN") String gstin,
            @NotBlank @Size(max = 255) String billingAddress,
            @NotBlank @Size(max = 60) String state,
            @NotBlank @Pattern(regexp = STATE_CODE_PATTERN, message = "must be a two-digit state code") String stateCode,
            @Size(max = 100) String city,
            @Pattern(regexp = PHONE_PATTERN, message = "must be a valid phone number") String phone,
            @Email @Size(max = 255) String email,
            @NotNull @PositiveOrZero BigDecimal creditLimit,
            Boolean active) {
    }

    public record CustomerResponse(
            Long id,
            String code,
            String name,
            CustomerType customerType,
            String gstin,
            String billingAddress,
            String state,
            String stateCode,
            String city,
            String phone,
            String email,
            BigDecimal creditLimit,
            boolean active) {

        public static CustomerResponse from(Customer c) {
            return new CustomerResponse(c.getId(), c.getCode(), c.getName(), c.getCustomerType(), c.getGstin(),
                    c.getBillingAddress(), c.getStateName(), c.getStateCode(), c.getCity(), c.getPhone(),
                    c.getEmail(), c.getCreditLimit(), c.isActive());
        }
    }

    // ----- Suppliers ----------------------------------------------------------

    public record SupplierRequest(
            @NotBlank @Size(max = 20) String code,
            @NotBlank @Size(max = 150) String name,
            @Pattern(regexp = GSTIN_PATTERN, message = "must be a valid 15-character GSTIN") String gstin,
            @NotBlank @Size(max = 255) String address,
            @NotBlank @Size(max = 60) String state,
            @NotBlank @Pattern(regexp = STATE_CODE_PATTERN, message = "must be a two-digit state code") String stateCode,
            @Size(max = 100) String city,
            @Size(max = 120) String contactPerson,
            @Pattern(regexp = PHONE_PATTERN, message = "must be a valid phone number") String phone,
            @Email @Size(max = 255) String email,
            Boolean active) {
    }

    public record SupplierResponse(
            Long id,
            String code,
            String name,
            String gstin,
            String address,
            String state,
            String stateCode,
            String city,
            String contactPerson,
            String phone,
            String email,
            boolean active) {

        public static SupplierResponse from(Supplier s) {
            return new SupplierResponse(s.getId(), s.getCode(), s.getName(), s.getGstin(), s.getAddress(),
                    s.getStateName(), s.getStateCode(), s.getCity(), s.getContactPerson(), s.getPhone(),
                    s.getEmail(), s.isActive());
        }
    }

    // ----- Products -----------------------------------------------------------

    /** packSize is the net weight of one packet in grams. unitId is the stock and sales unit. */
    public record ProductRequest(
            @NotBlank @Size(max = 30) @Pattern(regexp = "^[A-Za-z0-9-]+$", message = "may contain letters, digits and hyphens")
            String sku,
            @NotBlank @Size(max = 150) String name,
            @NotNull Long categoryId,
            @NotNull Long unitId,
            @NotNull @Positive BigDecimal packSize,
            @NotBlank @Pattern(regexp = HSN_PATTERN, message = "must be a 4 to 8 digit HSN code") String hsnCode,
            @NotNull @DecimalMin("0") @DecimalMax("100") BigDecimal gstRate,
            @NotNull @PositiveOrZero BigDecimal sellingPrice,
            Boolean active) {
    }

    public record ProductResponse(
            Long id,
            String sku,
            String name,
            Long categoryId,
            String categoryName,
            Long unitId,
            String unitCode,
            BigDecimal packSize,
            String hsnCode,
            BigDecimal gstRate,
            BigDecimal sellingPrice,
            boolean active) {

        public static ProductResponse from(Product p) {
            return new ProductResponse(p.getId(), p.getSku(), p.getName(),
                    p.getCategory().getId(), p.getCategory().getName(),
                    p.getUnit().getId(), p.getUnit().getCode(),
                    p.getPackSize(), p.getHsnCode(), p.getGstRate(), p.getSellingPrice(), p.isActive());
        }
    }

    // ----- Raw and packaging materials ---------------------------------------

    /** Shared request for raw materials and packaging materials (examples: 200 g pouch, carton, label). */
    public record MaterialRequest(
            @NotBlank @Size(max = 30) String sku,
            @NotBlank @Size(max = 150) String name,
            @NotNull Long unitId,
            @NotNull @PositiveOrZero BigDecimal reorderLevel,
            @NotNull ValuationMethod valuationMethod,
            @NotNull @PositiveOrZero BigDecimal standardCost,
            @Pattern(regexp = HSN_PATTERN, message = "must be a 4 to 8 digit HSN code") String hsnCode,
            @DecimalMin("0") @DecimalMax("100") BigDecimal gstRate,
            Boolean active) {
    }

    public record MaterialResponse(
            Long id,
            String sku,
            String name,
            Long unitId,
            String unitCode,
            BigDecimal reorderLevel,
            ValuationMethod valuationMethod,
            BigDecimal standardCost,
            String hsnCode,
            BigDecimal gstRate,
            boolean active) {

        public static MaterialResponse from(RawMaterial m) {
            return new MaterialResponse(m.getId(), m.getCode(), m.getName(), m.getUnit().getId(), m.getUnit().getCode(),
                    m.getReorderLevel(), m.getValuationMethod(), m.getStandardCost(), m.getHsnCode(), m.getGstRate(),
                    m.isActive());
        }

        public static MaterialResponse from(PackagingMaterial m) {
            return new MaterialResponse(m.getId(), m.getCode(), m.getName(), m.getUnit().getId(), m.getUnit().getCode(),
                    m.getReorderLevel(), m.getValuationMethod(), m.getStandardCost(), m.getHsnCode(), m.getGstRate(),
                    m.isActive());
        }
    }
}
