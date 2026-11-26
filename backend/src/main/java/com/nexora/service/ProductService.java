package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.master.MasterDtos.ProductRequest;
import com.nexora.dto.master.MasterDtos.ProductResponse;
import com.nexora.entity.Product;
import com.nexora.entity.ProductCategory;
import com.nexora.entity.UnitOfMeasure;
import com.nexora.exception.ConflictException;
import com.nexora.exception.FieldValidationException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.ProductCategoryRepository;
import com.nexora.repository.ProductRepository;
import com.nexora.repository.UnitOfMeasureRepository;
import com.nexora.security.Access;
import com.nexora.util.MasterSpecifications;
import java.math.BigDecimal;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Finished goods. A product is unique by SKU, and by name together with its pack size. */
@Service
public class ProductService {

    private final ProductRepository products;
    private final ProductCategoryRepository categories;
    private final UnitOfMeasureRepository units;
    private final MasterReferenceGuard references;
    private final AuditService audit;

    public ProductService(ProductRepository products,
                          ProductCategoryRepository categories,
                          UnitOfMeasureRepository units,
                          MasterReferenceGuard references,
                          AuditService audit) {
        this.products = products;
        this.categories = categories;
        this.units = units;
        this.references = references;
        this.audit = audit;
    }

    @PreAuthorize(Access.ANY_ROLE)
    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> list(String query, Long categoryId, Boolean active, Pageable pageable) {
        Specification<Product> spec = MasterSpecifications.<Product>textContains(query, "name", "sku")
                .and(MasterSpecifications.<Product>relatedIdEquals("category", categoryId))
                .and(MasterSpecifications.<Product>activeEquals(active));
        return PageResponse.from(products.findAll(spec, pageable).map(ProductResponse::from));
    }

    @PreAuthorize(Access.ANY_ROLE)
    @Transactional(readOnly = true)
    public ProductResponse get(Long id) {
        return ProductResponse.from(find(id));
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public ProductResponse create(ProductRequest request) {
        String sku = MasterRules.code(request.sku());
        if (products.existsBySku(sku)) {
            throw new ConflictException("A product with SKU " + sku + " already exists.");
        }
        String name = request.name().trim();
        if (products.existsByNameIgnoreCaseAndPackSize(name, request.packSize())) {
            throw new ConflictException("A product named " + name + " with this pack size already exists.");
        }
        Product product = new Product();
        product.setSku(sku);
        apply(product, request);
        Product saved = products.save(product);
        audit.record("PRODUCT_CREATED", "PRODUCT", String.valueOf(saved.getId()), "SKU " + sku);
        return ProductResponse.from(saved);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public ProductResponse update(Long id, ProductRequest request) {
        Product product = find(id);
        String sku = MasterRules.code(request.sku());
        String name = request.name().trim();
        if (!sku.equals(product.getSku()) && products.existsBySku(sku)) {
            throw new ConflictException("A product with SKU " + sku + " already exists.");
        }
        if (products.existsByNameIgnoreCaseAndPackSizeAndIdNot(name, request.packSize(), id)) {
            throw new ConflictException("A product named " + name + " with this pack size already exists.");
        }
        product.setSku(sku);
        apply(product, request);
        audit.record("PRODUCT_UPDATED", "PRODUCT", String.valueOf(id), "SKU " + sku);
        return ProductResponse.from(product);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public ProductResponse setActive(Long id, boolean active) {
        Product product = find(id);
        product.setActive(active);
        audit.record(active ? "PRODUCT_ACTIVATED" : "PRODUCT_DEACTIVATED", "PRODUCT", String.valueOf(id),
                "SKU " + product.getSku());
        return ProductResponse.from(product);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public void delete(Long id) {
        Product product = find(id);
        references.requireUnreferenced(MasterReferenceGuard.Master.PRODUCT, id, "Product " + product.getSku());
        products.delete(product);
        audit.record("PRODUCT_DELETED", "PRODUCT", String.valueOf(id), "SKU " + product.getSku());
    }

    private void apply(Product product, ProductRequest request) {
        MasterRules.requireGstRate(request.gstRate(), "gstRate");
        ProductCategory category = categories.findById(request.categoryId())
                .orElseThrow(() -> new FieldValidationException("categoryId", "category " + request.categoryId() + " does not exist"));
        MasterRules.requireActive(category.isActive(), "categoryId", "The category");
        UnitOfMeasure unit = units.findById(request.unitId())
                .orElseThrow(() -> new FieldValidationException("unitId", "unit " + request.unitId() + " does not exist"));
        MasterRules.requireActive(unit.isActive(), "unitId", "The unit");

        product.setName(request.name().trim());
        product.setCategory(category);
        product.setUnit(unit);
        product.setPackSize(request.packSize());
        product.setHsnCode(request.hsnCode().trim());
        product.setGstRate(request.gstRate());
        product.setSellingPrice(request.sellingPrice() == null ? BigDecimal.ZERO : request.sellingPrice());
        if (request.active() != null) {
            product.setActive(request.active());
        }
    }

    private Product find(Long id) {
        return products.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Product " + id + " was not found."));
    }
}