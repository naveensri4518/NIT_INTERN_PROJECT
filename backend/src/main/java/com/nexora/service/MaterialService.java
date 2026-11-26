package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.master.MasterDtos.MaterialRequest;
import com.nexora.dto.master.MasterDtos.MaterialResponse;
import com.nexora.entity.PackagingMaterial;
import com.nexora.entity.RawMaterial;
import com.nexora.entity.UnitOfMeasure;
import com.nexora.enums.ValuationMethod;
import com.nexora.exception.ConflictException;
import com.nexora.exception.FieldValidationException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.PackagingMaterialRepository;
import com.nexora.repository.RawMaterialRepository;
import com.nexora.repository.UnitOfMeasureRepository;
import com.nexora.security.Access;
import com.nexora.util.MasterSpecifications;
import com.nexora.util.Values;
import java.math.BigDecimal;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Raw materials and packaging materials. Both share one shape: SKU, name, unit, reorder level, valuation method and
 * standard cost. Each record is identified by its SKU, which the database keeps in the code column.
 */
@Service
public class MaterialService {

    private final RawMaterialRepository rawMaterials;
    private final PackagingMaterialRepository packagingMaterials;
    private final UnitOfMeasureRepository units;
    private final MasterReferenceGuard references;
    private final AuditService audit;

    public MaterialService(RawMaterialRepository rawMaterials,
                           PackagingMaterialRepository packagingMaterials,
                           UnitOfMeasureRepository units,
                           MasterReferenceGuard references,
                           AuditService audit) {
        this.rawMaterials = rawMaterials;
        this.packagingMaterials = packagingMaterials;
        this.units = units;
        this.references = references;
        this.audit = audit;
    }

    // ----- Raw materials -------------------------------------------------------

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public PageResponse<MaterialResponse> listRaw(String query, ValuationMethod method, Boolean active, Pageable pageable) {
        Specification<RawMaterial> spec = MasterSpecifications.<RawMaterial>textContains(query, "name", "code")
                .and(MasterSpecifications.<RawMaterial>equalTo("valuationMethod", method))
                .and(MasterSpecifications.<RawMaterial>activeEquals(active));
        return PageResponse.from(rawMaterials.findAll(spec, pageable).map(MaterialResponse::from));
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public MaterialResponse getRaw(Long id) {
        return MaterialResponse.from(findRaw(id));
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public MaterialResponse createRaw(MaterialRequest request) {
        String sku = MasterRules.code(request.sku());
        String name = request.name().trim();
        if (rawMaterials.existsByCode(sku)) {
            throw new ConflictException("Raw material SKU " + sku + " already exists.");
        }
        if (rawMaterials.existsByNameIgnoreCase(name)) {
            throw new ConflictException("Raw material " + name + " already exists.");
        }
        RawMaterial material = new RawMaterial();
        material.setCode(sku);
        apply(material, request, name);
        RawMaterial saved = rawMaterials.save(material);
        audit.record("RAW_MATERIAL_CREATED", "RAW_MATERIAL", String.valueOf(saved.getId()), "SKU " + sku);
        return MaterialResponse.from(saved);
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public MaterialResponse updateRaw(Long id, MaterialRequest request) {
        RawMaterial material = findRaw(id);
        String name = request.name().trim();
        if (rawMaterials.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ConflictException("Raw material " + name + " already exists.");
        }
        apply(material, request, name);
        audit.record("RAW_MATERIAL_UPDATED", "RAW_MATERIAL", String.valueOf(id), "SKU " + material.getCode());
        return MaterialResponse.from(material);
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public MaterialResponse setRawActive(Long id, boolean active) {
        RawMaterial material = findRaw(id);
        material.setActive(active);
        audit.record(active ? "RAW_MATERIAL_ACTIVATED" : "RAW_MATERIAL_DEACTIVATED", "RAW_MATERIAL", String.valueOf(id),
                "SKU " + material.getCode());
        return MaterialResponse.from(material);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public void deleteRaw(Long id) {
        RawMaterial material = findRaw(id);
        references.requireUnreferenced(MasterReferenceGuard.Master.RAW_MATERIAL, id, "Raw material " + material.getCode());
        rawMaterials.delete(material);
        audit.record("RAW_MATERIAL_DELETED", "RAW_MATERIAL", String.valueOf(id), "SKU " + material.getCode());
    }

    // ----- Packaging materials -------------------------------------------------

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public PageResponse<MaterialResponse> listPackaging(String query, ValuationMethod method, Boolean active,
                                                        Pageable pageable) {
        Specification<PackagingMaterial> spec = MasterSpecifications.<PackagingMaterial>textContains(query, "name", "code")
                .and(MasterSpecifications.<PackagingMaterial>equalTo("valuationMethod", method))
                .and(MasterSpecifications.<PackagingMaterial>activeEquals(active));
        return PageResponse.from(packagingMaterials.findAll(spec, pageable).map(MaterialResponse::from));
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public MaterialResponse getPackaging(Long id) {
        return MaterialResponse.from(findPackaging(id));
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public MaterialResponse createPackaging(MaterialRequest request) {
        String sku = MasterRules.code(request.sku());
        String name = request.name().trim();
        if (packagingMaterials.existsByCode(sku)) {
            throw new ConflictException("Packaging material SKU " + sku + " already exists.");
        }
        if (packagingMaterials.existsByNameIgnoreCase(name)) {
            throw new ConflictException("Packaging material " + name + " already exists.");
        }
        PackagingMaterial material = new PackagingMaterial();
        material.setCode(sku);
        apply(material, request, name);
        PackagingMaterial saved = packagingMaterials.save(material);
        audit.record("PACKAGING_MATERIAL_CREATED", "PACKAGING_MATERIAL", String.valueOf(saved.getId()), "SKU " + sku);
        return MaterialResponse.from(saved);
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public MaterialResponse updatePackaging(Long id, MaterialRequest request) {
        PackagingMaterial material = findPackaging(id);
        String name = request.name().trim();
        if (packagingMaterials.existsByNameIgnoreCaseAndIdNot(name, id)) {
            throw new ConflictException("Packaging material " + name + " already exists.");
        }
        apply(material, request, name);
        audit.record("PACKAGING_MATERIAL_UPDATED", "PACKAGING_MATERIAL", String.valueOf(id), "SKU " + material.getCode());
        return MaterialResponse.from(material);
    }

    @PreAuthorize(Access.ADMIN_OR_PRODUCTION)
    @Transactional
    public MaterialResponse setPackagingActive(Long id, boolean active) {
        PackagingMaterial material = findPackaging(id);
        material.setActive(active);
        audit.record(active ? "PACKAGING_MATERIAL_ACTIVATED" : "PACKAGING_MATERIAL_DEACTIVATED", "PACKAGING_MATERIAL",
                String.valueOf(id), "SKU " + material.getCode());
        return MaterialResponse.from(material);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public void deletePackaging(Long id) {
        PackagingMaterial material = findPackaging(id);
        references.requireUnreferenced(MasterReferenceGuard.Master.PACKAGING_MATERIAL, id,
                "Packaging material " + material.getCode());
        packagingMaterials.delete(material);
        audit.record("PACKAGING_MATERIAL_DELETED", "PACKAGING_MATERIAL", String.valueOf(id),
                "SKU " + material.getCode());
    }

    // ----- Shared rules --------------------------------------------------------

    private void apply(RawMaterial material, MaterialRequest request, String name) {
        UnitOfMeasure unit = activeUnit(request.unitId());
        material.setName(name);
        material.setUnit(unit);
        material.setReorderLevel(request.reorderLevel());
        material.setValuationMethod(request.valuationMethod());
        material.setStandardCost(request.standardCost());
        material.setHsnCode(Values.nullIfBlank(request.hsnCode()));
        material.setGstRate(gstRate(request));
        if (request.active() != null) {
            material.setActive(request.active());
        }
    }

    private void apply(PackagingMaterial material, MaterialRequest request, String name) {
        UnitOfMeasure unit = activeUnit(request.unitId());
        material.setName(name);
        material.setUnit(unit);
        material.setReorderLevel(request.reorderLevel());
        material.setValuationMethod(request.valuationMethod());
        material.setStandardCost(request.standardCost());
        material.setHsnCode(Values.nullIfBlank(request.hsnCode()));
        material.setGstRate(gstRate(request));
        if (request.active() != null) {
            material.setActive(request.active());
        }
    }

    private BigDecimal gstRate(MaterialRequest request) {
        BigDecimal rate = request.gstRate() == null ? BigDecimal.ZERO : request.gstRate();
        MasterRules.requireGstRate(rate, "gstRate");
        return rate;
    }

    private UnitOfMeasure activeUnit(Long unitId) {
        UnitOfMeasure unit = units.findById(unitId)
                .orElseThrow(() -> new FieldValidationException("unitId", "unit " + unitId + " does not exist"));
        MasterRules.requireActive(unit.isActive(), "unitId", "The unit");
        return unit;
    }

    private RawMaterial findRaw(Long id) {
        return rawMaterials.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Raw material " + id + " was not found."));
    }

    private PackagingMaterial findPackaging(Long id) {
        return packagingMaterials.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Packaging material " + id + " was not found."));
    }
}