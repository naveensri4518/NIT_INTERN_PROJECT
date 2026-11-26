package com.nexora.service;

import com.nexora.dto.inventory.InventoryDtos.UnitConversionRequest;
import com.nexora.dto.inventory.InventoryDtos.UnitConversionResponse;
import com.nexora.entity.ItemUnitConversion;
import com.nexora.entity.PackagingMaterial;
import com.nexora.entity.Product;
import com.nexora.entity.RawMaterial;
import com.nexora.entity.UnitOfMeasure;
import com.nexora.enums.ItemType;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.ConflictException;
import com.nexora.exception.FieldValidationException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.ItemUnitConversionRepository;
import com.nexora.repository.PackagingMaterialRepository;
import com.nexora.repository.ProductRepository;
import com.nexora.repository.RawMaterialRepository;
import com.nexora.repository.UnitOfMeasureRepository;
import com.nexora.security.Access;
import com.nexora.util.UnitConverter;
import com.nexora.util.UnitConverter.ItemRule;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Item unit rules. Units of the same dimension convert through their base factors and need no rule here.
 * Packets, cartons and other item-dependent units need a rule per item, such as 1 CTN = 24 PCS.
 */
@Service
public class UnitConversionService {

    private final ItemUnitConversionRepository conversions;
    private final UnitOfMeasureRepository units;
    private final RawMaterialRepository rawMaterials;
    private final PackagingMaterialRepository packagingMaterials;
    private final ProductRepository products;
    private final AuditService audit;

    public UnitConversionService(ItemUnitConversionRepository conversions,
                                 UnitOfMeasureRepository units,
                                 RawMaterialRepository rawMaterials,
                                 PackagingMaterialRepository packagingMaterials,
                                 ProductRepository products,
                                 AuditService audit) {
        this.conversions = conversions;
        this.units = units;
        this.rawMaterials = rawMaterials;
        this.packagingMaterials = packagingMaterials;
        this.products = products;
        this.audit = audit;
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public List<UnitConversionResponse> list(ItemType itemType, Long itemId) {
        return conversions.findByItemTypeAndItemIdOrderByIdAsc(itemType, itemId).stream()
                .map(UnitConversionService::toResponse)
                .toList();
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public UnitConversionResponse create(UnitConversionRequest request) {
        UnitOfMeasure from = unit(request.fromUnitId(), "fromUnitId");
        UnitOfMeasure to = unit(request.toUnitId(), "toUnitId");
        if (from.getId().equals(to.getId())) {
            throw new FieldValidationException("toUnitId", "must differ from the source unit");
        }
        UnitOfMeasure stock = stockUnit(request.itemType(), request.itemId());
        if (!from.getId().equals(stock.getId()) && !to.getId().equals(stock.getId())) {
            throw new FieldValidationException("toUnitId", "one of the two units must be the item's stock unit "
                    + stock.getCode());
        }
        if (UnitConverter.hasGlobalRule(from, to)) {
            throw new BusinessRuleException(from.getCode() + " and " + to.getCode()
                    + " already convert through the global unit rule. No item rule is needed.");
        }
        if (conversions.findByItemTypeAndItemIdAndFromUnitIdAndToUnitId(
                request.itemType(), request.itemId(), from.getId(), to.getId()).isPresent()
                || conversions.findByItemTypeAndItemIdAndFromUnitIdAndToUnitId(
                request.itemType(), request.itemId(), to.getId(), from.getId()).isPresent()) {
            throw new ConflictException("This item already has a conversion between " + from.getCode()
                    + " and " + to.getCode() + ".");
        }

        ItemUnitConversion rule = new ItemUnitConversion();
        rule.setItemType(request.itemType());
        rule.setItemId(request.itemId());
        rule.setFromUnit(from);
        rule.setToUnit(to);
        rule.setFactor(request.factor());
        ItemUnitConversion saved = conversions.save(rule);
        audit.record("UNIT_CONVERSION_CREATED", request.itemType().name(), String.valueOf(request.itemId()),
                "1 " + from.getCode() + " = " + request.factor().toPlainString() + " " + to.getCode());
        return toResponse(saved);
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public void delete(Long id) {
        ItemUnitConversion rule = conversions.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Unit conversion " + id + " was not found."));
        conversions.delete(rule);
        audit.record("UNIT_CONVERSION_DELETED", rule.getItemType().name(), String.valueOf(rule.getItemId()),
                "Removed 1 " + rule.getFromUnit().getCode() + " = " + rule.getFactor().toPlainString()
                        + " " + rule.getToUnit().getCode());
    }

    /**
     * Converts a quantity into an item's stock unit, using the global rule first and then the item rule.
     * Used by purchase receipts and production runs. Throws a business error when no rule applies.
     */
    @Transactional(readOnly = true)
    public BigDecimal toStockUnit(ItemType itemType, Long itemId, BigDecimal quantity, UnitOfMeasure from,
                                  UnitOfMeasure stock) {
        return UnitConverter.convert(quantity, from, stock, itemRule(itemType, itemId, from, stock).orElse(null));
    }

    private Optional<ItemRule> itemRule(ItemType itemType, Long itemId, UnitOfMeasure from, UnitOfMeasure to) {
        Optional<ItemUnitConversion> direct = conversions.findByItemTypeAndItemIdAndFromUnitIdAndToUnitId(
                itemType, itemId, from.getId(), to.getId());
        if (direct.isPresent()) {
            return Optional.of(new ItemRule(direct.get().getFactor(), false));
        }
        return conversions.findByItemTypeAndItemIdAndFromUnitIdAndToUnitId(itemType, itemId, to.getId(), from.getId())
                .map(rule -> new ItemRule(rule.getFactor(), true));
    }

    private UnitOfMeasure unit(Long id, String field) {
        return units.findById(id)
                .filter(UnitOfMeasure::isActive)
                .orElseThrow(() -> new FieldValidationException(field, "unit " + id + " does not exist or is inactive"));
    }

    /** The stock unit of the item, read from the item master. Also checks that the item exists and is active. */
    private UnitOfMeasure stockUnit(ItemType itemType, Long itemId) {
        switch (itemType) {
            case RAW_MATERIAL -> {
                RawMaterial material = rawMaterials.findById(itemId)
                        .orElseThrow(() -> new ResourceNotFoundException("Raw material " + itemId + " was not found."));
                requireActive(material.isActive(), material.getName());
                return material.getUnit();
            }
            case PACKAGING_MATERIAL -> {
                PackagingMaterial material = packagingMaterials.findById(itemId)
                        .orElseThrow(() -> new ResourceNotFoundException("Packaging material " + itemId + " was not found."));
                requireActive(material.isActive(), material.getName());
                return material.getUnit();
            }
            case FINISHED_PRODUCT -> {
                Product product = products.findById(itemId)
                        .orElseThrow(() -> new ResourceNotFoundException("Product " + itemId + " was not found."));
                requireActive(product.isActive(), product.getName());
                return product.getUnit();
            }
            default -> throw new IllegalStateException("Unhandled item type " + itemType);
        }
    }

    private static void requireActive(boolean active, String name) {
        if (!active) {
            throw new BusinessRuleException(name + " is inactive.");
        }
    }

    private static UnitConversionResponse toResponse(ItemUnitConversion rule) {
        return new UnitConversionResponse(
                rule.getId(),
                rule.getItemType(),
                rule.getItemId(),
                rule.getFromUnit().getId(),
                rule.getFromUnit().getCode(),
                rule.getToUnit().getId(),
                rule.getToUnit().getCode(),
                rule.getFactor());
    }
}
