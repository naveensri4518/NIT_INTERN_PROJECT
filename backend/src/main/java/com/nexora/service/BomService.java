package com.nexora.service;

import com.nexora.dto.bom.BomDtos.BomItemRequest;
import com.nexora.dto.bom.BomDtos.BomRequest;
import com.nexora.dto.bom.BomDtos.BomResponse;
import com.nexora.dto.common.PageResponse;
import com.nexora.entity.BillOfMaterial;
import com.nexora.entity.BomItem;
import com.nexora.entity.PackagingMaterial;
import com.nexora.entity.Product;
import com.nexora.entity.RawMaterial;
import com.nexora.enums.BomStatus;
import com.nexora.enums.ItemType;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.FieldValidationException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.BillOfMaterialRepository;
import com.nexora.repository.PackagingMaterialRepository;
import com.nexora.repository.ProductRepository;
import com.nexora.repository.RawMaterialRepository;
import com.nexora.security.Access;
import com.nexora.util.MasterSpecifications;
import com.nexora.util.Values;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.Predicate;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * BOM master. A BOM version is a DRAFT while it is being built. It can be edited only as a draft. Activating a version
 * retires the previous active one. A BOM used by production runs cannot be deleted.
 */
@Service
public class BomService {

    private final BillOfMaterialRepository boms;
    private final ProductRepository products;
    private final RawMaterialRepository rawMaterials;
    private final PackagingMaterialRepository packagingMaterials;
    private final MasterReferenceGuard references;
    private final AuditService audit;

    public BomService(BillOfMaterialRepository boms,
                      ProductRepository products,
                      RawMaterialRepository rawMaterials,
                      PackagingMaterialRepository packagingMaterials,
                      MasterReferenceGuard references,
                      AuditService audit) {
        this.boms = boms;
        this.products = products;
        this.rawMaterials = rawMaterials;
        this.packagingMaterials = packagingMaterials;
        this.references = references;
        this.audit = audit;
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public PageResponse<BomResponse> list(String query, BomStatus status, Long productId, Pageable pageable) {
        Specification<BillOfMaterial> spec = productTextContains(query)
                .and(MasterSpecifications.<BillOfMaterial>equalTo("status", status))
                .and(MasterSpecifications.<BillOfMaterial>relatedIdEquals("product", productId));
        return PageResponse.from(boms.findAll(spec, pageable).map(this::toResponse));
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public BomResponse get(Long id) {
        return toResponse(find(id));
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public BomResponse create(BomRequest request) {
        Product product = findActiveProduct(request.productId());
        BillOfMaterial bom = new BillOfMaterial();
        bom.setProduct(product);
        bom.setVersion(boms.findMaxVersion(product.getId()) + 1);
        bom.setStatus(BomStatus.DRAFT);
        apply(bom, request);
        BillOfMaterial saved = boms.save(bom);
        audit.record("BOM_CREATED", "BILL_OF_MATERIAL", String.valueOf(saved.getId()),
                "Product " + product.getSku() + ", version " + saved.getVersion() + ", " + saved.getItems().size() + " lines");
        return toResponse(saved);
    }

    /** Edits a draft. Non-draft versions are immutable, so changes to a live recipe go into a new version. */
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public BomResponse update(Long id, BomRequest request) {
        BillOfMaterial bom = find(id);
        if (bom.getStatus() != BomStatus.DRAFT) {
            throw new BusinessRuleException("Only draft BOMs can be edited. Create a new version to change a live recipe.");
        }
        if (!bom.getProduct().getId().equals(request.productId())) {
            throw new FieldValidationException("productId", "a BOM version belongs to one product and cannot be moved");
        }
        bom.getItems().clear();
        boms.saveAndFlush(bom);
        apply(bom, request);
        BillOfMaterial saved = boms.saveAndFlush(bom);
        audit.record("BOM_UPDATED", "BILL_OF_MATERIAL", String.valueOf(id),
                "Product " + bom.getProduct().getSku() + " version " + bom.getVersion());
        return toResponse(saved);
    }

    /** Makes this version the one used for production. The previously active version is set to INACTIVE. */
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public BomResponse activate(Long id) {
        BillOfMaterial bom = find(id);
        if (bom.getStatus() == BomStatus.ACTIVE) {
            return toResponse(bom);
        }
        // A product recipe needs its materials and packaging. Production plans use only active versions.
        boolean hasRaw = bom.getItems().stream().anyMatch(item -> item.getRawMaterial() != null);
        boolean hasPackaging = bom.getItems().stream().anyMatch(item -> item.getPackagingMaterial() != null);
        if (!hasRaw || !hasPackaging) {
            throw new BusinessRuleException("A BOM needs at least one raw material and one packaging material before it can be activated.");
        }
        for (BillOfMaterial previous : boms.findByProductIdAndStatus(bom.getProduct().getId(), BomStatus.ACTIVE)) {
            previous.setStatus(BomStatus.INACTIVE);
            boms.saveAndFlush(previous);
        }
        bom.setStatus(BomStatus.ACTIVE);
        boms.saveAndFlush(bom);
        audit.record("BOM_ACTIVATED", "BILL_OF_MATERIAL", String.valueOf(bom.getId()),
                "Product " + bom.getProduct().getSku() + " now uses version " + bom.getVersion());
        return toResponse(bom);
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public BomResponse deactivate(Long id) {
        BillOfMaterial bom = find(id);
        if (bom.getStatus() != BomStatus.ACTIVE) {
            throw new BusinessRuleException("Only the active BOM version can be deactivated.");
        }
        bom.setStatus(BomStatus.INACTIVE);
        audit.record("BOM_DEACTIVATED", "BILL_OF_MATERIAL", String.valueOf(id),
                "Product " + bom.getProduct().getSku() + " version " + bom.getVersion());
        return toResponse(bom);
    }

    /** Only versions that are not active and have never run in production can be deleted. Others are deactivated. */
    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public void delete(Long id) {
        BillOfMaterial bom = find(id);
        if (bom.getStatus() == BomStatus.ACTIVE) {
            throw new BusinessRuleException("An active BOM cannot be deleted. Activate another version or deactivate this one first.");
        }
        references.requireUnreferenced(MasterReferenceGuard.Master.BOM, id,
                "BOM " + bom.getProduct().getSku() + " version " + bom.getVersion());
        boms.delete(bom);
        audit.record("BOM_DELETED", "BILL_OF_MATERIAL", String.valueOf(id),
                "Product " + bom.getProduct().getSku() + " version " + bom.getVersion());
    }

    private void apply(BillOfMaterial bom, BomRequest request) {
        bom.setBatchOutputQuantity(Values.requireQuantityScale(request.batchOutputQuantity(), "Batch output quantity"));
        bom.setEffectiveFrom(request.effectiveFrom());
        bom.setNotes(Values.nullIfBlank(request.notes()));
        Set<String> seen = new HashSet<>();
        for (BomItemRequest line : request.items()) {
            if (!seen.add(line.itemType() + ":" + line.itemId())) {
                throw new BusinessRuleException("A material appears more than once in this BOM.");
            }
            bom.getItems().add(buildItem(bom, line));
        }
    }

    private BomItem buildItem(BillOfMaterial bom, BomItemRequest line) {
        BomItem item = new BomItem();
        item.setBom(bom);
        item.setQuantity(Values.requireQuantityScale(line.quantity(), "BOM line quantity"));
        item.setWastagePercent(line.wastagePercent() == null ? java.math.BigDecimal.ZERO : line.wastagePercent());
        if (line.itemType() == ItemType.RAW_MATERIAL) {
            RawMaterial material = rawMaterials.findById(line.itemId())
                    .orElseThrow(() -> new FieldValidationException("items", "raw material " + line.itemId() + " does not exist"));
            MasterRules.requireActive(material.isActive(), "items", material.getName());
            item.setRawMaterial(material);
            item.setUnit(material.getUnit());
        } else if (line.itemType() == ItemType.PACKAGING_MATERIAL) {
            PackagingMaterial material = packagingMaterials.findById(line.itemId())
                    .orElseThrow(() -> new FieldValidationException("items", "packaging material " + line.itemId() + " does not exist"));
            MasterRules.requireActive(material.isActive(), "items", material.getName());
            item.setPackagingMaterial(material);
            item.setUnit(material.getUnit());
        } else {
            throw new FieldValidationException("items", "a BOM line must reference a raw material or a packaging material");
        }
        return item;
    }

    private Product findActiveProduct(Long productId) {
        Product product = products.findById(productId)
                .orElseThrow(() -> new FieldValidationException("productId", "product " + productId + " does not exist"));
        MasterRules.requireActive(product.isActive(), "productId", "The product");
        return product;
    }

    /** Matches the product SKU or name on the BOM's product, without loading the product rows separately. */
    private static Specification<BillOfMaterial> productTextContains(String text) {
        String term = Values.nullIfBlank(text);
        if (term == null) {
            return (root, query, cb) -> cb.conjunction();
        }
        String pattern = "%" + term.toLowerCase(java.util.Locale.ROOT) + "%";
        return (root, query, cb) -> {
            Join<Object, Object> product = root.join("product");
            List<Predicate> options = new ArrayList<>();
            options.add(cb.like(cb.lower(product.get("sku")), pattern));
            options.add(cb.like(cb.lower(product.get("name")), pattern));
            return cb.or(options.toArray(new Predicate[0]));
        };
    }

    private BillOfMaterial find(Long id) {
        return boms.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("BOM " + id + " was not found."));
    }

    private BomResponse toResponse(BillOfMaterial bom) {
        return BomResponse.from(bom, bom.getItems().stream().map(BomResponse::itemResponse).toList());
    }
}