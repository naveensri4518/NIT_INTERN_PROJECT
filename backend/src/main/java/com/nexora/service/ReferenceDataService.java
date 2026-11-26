package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.master.MasterDtos.CategoryRequest;
import com.nexora.dto.master.MasterDtos.CategoryResponse;
import com.nexora.dto.master.MasterDtos.CategoryUpdateRequest;
import com.nexora.dto.master.MasterDtos.UnitRequest;
import com.nexora.dto.master.MasterDtos.UnitResponse;
import com.nexora.dto.master.MasterDtos.UnitUpdateRequest;
import com.nexora.entity.ProductCategory;
import com.nexora.entity.UnitOfMeasure;
import com.nexora.enums.UnitType;
import com.nexora.exception.BusinessRuleException;
import com.nexora.exception.ConflictException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.ProductCategoryRepository;
import com.nexora.repository.UnitOfMeasureRepository;
import com.nexora.security.Access;
import com.nexora.util.MasterSpecifications;
import com.nexora.util.Values;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Units of measure and product categories. Both are deactivated rather than deleted once they are in use. */
@Service
public class ReferenceDataService {

    private final UnitOfMeasureRepository units;
    private final ProductCategoryRepository categories;
    private final MasterReferenceGuard references;
    private final AuditService audit;

    public ReferenceDataService(UnitOfMeasureRepository units,
                                ProductCategoryRepository categories,
                                MasterReferenceGuard references,
                                AuditService audit) {
        this.units = units;
        this.categories = categories;
        this.references = references;
        this.audit = audit;
    }

    // ----- Units ---------------------------------------------------------------

    @PreAuthorize(Access.ANY_ROLE)
    @Transactional(readOnly = true)
    public PageResponse<UnitResponse> listUnits(String query, UnitType unitType, Boolean active, Pageable pageable) {
        Specification<UnitOfMeasure> spec = MasterSpecifications.<UnitOfMeasure>textContains(query, "name", "code")
                .and(MasterSpecifications.<UnitOfMeasure>equalTo("unitType", unitType))
                .and(MasterSpecifications.<UnitOfMeasure>activeEquals(active));
        return PageResponse.from(units.findAll(spec, pageable).map(UnitResponse::from));
    }

    @PreAuthorize(Access.ANY_ROLE)
    @Transactional(readOnly = true)
    public UnitResponse getUnit(Long id) {
        return UnitResponse.from(findUnit(id));
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public UnitResponse createUnit(UnitRequest request) {
        String code = MasterRules.code(request.code());
        String name = request.name().trim();
        if (units.existsByCode(code)) {
            throw new ConflictException("Unit " + code + " already exists.");
        }
        if (units.existsByNameIgnoreCase(name)) {
            throw new ConflictException("Unit " + name + " already exists.");
        }
        UnitOfMeasure unit = new UnitOfMeasure();
        unit.setCode(code);
        unit.setName(name);
        unit.setUnitType(request.unitType());
        UnitOfMeasure saved = units.save(unit);
        audit.record("UNIT_CREATED", "UNIT_OF_MEASURE", String.valueOf(saved.getId()), "Unit " + code);
        return UnitResponse.from(saved);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public UnitResponse updateUnit(Long id, UnitUpdateRequest request) {
        UnitOfMeasure unit = findUnit(id);
        String name = request.name().trim();
        if (units.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ConflictException("Unit " + name + " already exists.");
        }
        if (request.unitType() != unit.getUnitType()
                && references.countReferences(MasterReferenceGuard.Master.UNIT, id) > 0) {
            throw new BusinessRuleException("The unit type cannot change while unit " + unit.getCode() + " is in use.");
        }
        unit.setName(name);
        unit.setUnitType(request.unitType());
        audit.record("UNIT_UPDATED", "UNIT_OF_MEASURE", String.valueOf(id), "Unit " + unit.getCode());
        return UnitResponse.from(unit);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public UnitResponse setUnitActive(Long id, boolean active) {
        UnitOfMeasure unit = findUnit(id);
        unit.setActive(active);
        audit.record(active ? "UNIT_ACTIVATED" : "UNIT_DEACTIVATED", "UNIT_OF_MEASURE", String.valueOf(id),
                "Unit " + unit.getCode());
        return UnitResponse.from(unit);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public void deleteUnit(Long id) {
        UnitOfMeasure unit = findUnit(id);
        references.requireUnreferenced(MasterReferenceGuard.Master.UNIT, id, "Unit " + unit.getCode());
        units.delete(unit);
        audit.record("UNIT_DELETED", "UNIT_OF_MEASURE", String.valueOf(id), "Unit " + unit.getCode());
    }

    // ----- Product categories --------------------------------------------------

    @PreAuthorize(Access.ANY_ROLE)
    @Transactional(readOnly = true)
    public PageResponse<CategoryResponse> listCategories(String query, Boolean active, Pageable pageable) {
        Specification<ProductCategory> spec = MasterSpecifications.<ProductCategory>textContains(query, "name", "code")
                .and(MasterSpecifications.<ProductCategory>activeEquals(active));
        return PageResponse.from(categories.findAll(spec, pageable).map(CategoryResponse::from));
    }

    @PreAuthorize(Access.ANY_ROLE)
    @Transactional(readOnly = true)
    public CategoryResponse getCategory(Long id) {
        return CategoryResponse.from(findCategory(id));
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public CategoryResponse createCategory(CategoryRequest request) {
        String code = MasterRules.code(request.code());
        String name = request.name().trim();
        if (categories.existsByCode(code)) {
            throw new ConflictException("Category code " + code + " already exists.");
        }
        if (categories.existsByNameIgnoreCase(name)) {
            throw new ConflictException("Category " + name + " already exists.");
        }
        ProductCategory category = new ProductCategory();
        category.setCode(code);
        category.setName(name);
        category.setDescription(Values.nullIfBlank(request.description()));
        ProductCategory saved = categories.save(category);
        audit.record("CATEGORY_CREATED", "PRODUCT_CATEGORY", String.valueOf(saved.getId()), "Category " + code);
        return CategoryResponse.from(saved);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public CategoryResponse updateCategory(Long id, CategoryUpdateRequest request) {
        ProductCategory category = findCategory(id);
        String name = request.name().trim();
        if (categories.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ConflictException("Category " + name + " already exists.");
        }
        category.setName(name);
        category.setDescription(Values.nullIfBlank(request.description()));
        audit.record("CATEGORY_UPDATED", "PRODUCT_CATEGORY", String.valueOf(id), "Category " + category.getCode());
        return CategoryResponse.from(category);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public CategoryResponse setCategoryActive(Long id, boolean active) {
        ProductCategory category = findCategory(id);
        category.setActive(active);
        audit.record(active ? "CATEGORY_ACTIVATED" : "CATEGORY_DEACTIVATED", "PRODUCT_CATEGORY", String.valueOf(id),
                "Category " + category.getCode());
        return CategoryResponse.from(category);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public void deleteCategory(Long id) {
        ProductCategory category = findCategory(id);
        references.requireUnreferenced(MasterReferenceGuard.Master.CATEGORY, id, "Category " + category.getCode());
        categories.delete(category);
        audit.record("CATEGORY_DELETED", "PRODUCT_CATEGORY", String.valueOf(id), "Category " + category.getCode());
    }

    private UnitOfMeasure findUnit(Long id) {
        return units.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Unit " + id + " was not found."));
    }

    private ProductCategory findCategory(Long id) {
        return categories.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Category " + id + " was not found."));
    }
}