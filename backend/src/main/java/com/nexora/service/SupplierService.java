package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.master.MasterDtos.SupplierRequest;
import com.nexora.dto.master.MasterDtos.SupplierResponse;
import com.nexora.entity.Supplier;
import com.nexora.exception.ConflictException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.SupplierRepository;
import com.nexora.security.Access;
import com.nexora.util.MasterSpecifications;
import com.nexora.util.Values;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SupplierService {

    private final SupplierRepository suppliers;
    private final MasterReferenceGuard references;
    private final AuditService audit;

    public SupplierService(SupplierRepository suppliers, MasterReferenceGuard references, AuditService audit) {
        this.suppliers = suppliers;
        this.references = references;
        this.audit = audit;
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public PageResponse<SupplierResponse> list(String query, String stateCode, Boolean active, Pageable pageable) {
        Specification<Supplier> spec = MasterSpecifications.<Supplier>textContains(query, "name", "code", "city")
                .and(MasterSpecifications.<Supplier>equalTo("stateCode", stateCode))
                .and(MasterSpecifications.<Supplier>activeEquals(active));
        return PageResponse.from(suppliers.findAll(spec, pageable).map(SupplierResponse::from));
    }

    @PreAuthorize(Access.OPERATIONS_READERS)
    @Transactional(readOnly = true)
    public SupplierResponse get(Long id) {
        return SupplierResponse.from(find(id));
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public SupplierResponse create(SupplierRequest request) {
        String code = MasterRules.code(request.code());
        if (suppliers.existsByCode(code)) {
            throw new ConflictException("Supplier code " + code + " already exists.");
        }
        String gstin = MasterRules.gstin(request.gstin());
        String name = request.name().trim();
        validate(request, gstin);
        if (gstin != null && suppliers.existsByGstin(gstin)) {
            throw new ConflictException("GSTIN " + gstin + " is already registered to another supplier.");
        }
        if (suppliers.existsByNameIgnoreCaseAndStateCode(name, request.stateCode())) {
            throw new ConflictException("A supplier named " + name + " already exists in " + request.state().trim() + ".");
        }
        Supplier supplier = new Supplier();
        supplier.setCode(code);
        apply(supplier, request, gstin);
        Supplier saved = suppliers.save(supplier);
        audit.record("SUPPLIER_CREATED", "SUPPLIER", String.valueOf(saved.getId()), "Supplier " + code);
        return SupplierResponse.from(saved);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public SupplierResponse update(Long id, SupplierRequest request) {
        Supplier supplier = find(id);
        String gstin = MasterRules.gstin(request.gstin());
        String name = request.name().trim();
        validate(request, gstin);
        if (gstin != null && !gstin.equals(supplier.getGstin()) && suppliers.existsByGstin(gstin)) {
            throw new ConflictException("GSTIN " + gstin + " is already registered to another supplier.");
        }
        if (suppliers.existsByNameIgnoreCaseAndStateCodeAndIdNot(name, request.stateCode(), id)) {
            throw new ConflictException("A supplier named " + name + " already exists in " + request.state().trim() + ".");
        }
        apply(supplier, request, gstin);
        audit.record("SUPPLIER_UPDATED", "SUPPLIER", String.valueOf(id), "Supplier " + supplier.getCode());
        return SupplierResponse.from(supplier);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public SupplierResponse setActive(Long id, boolean active) {
        Supplier supplier = find(id);
        supplier.setActive(active);
        audit.record(active ? "SUPPLIER_ACTIVATED" : "SUPPLIER_DEACTIVATED", "SUPPLIER", String.valueOf(id),
                "Supplier " + supplier.getCode());
        return SupplierResponse.from(supplier);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public void delete(Long id) {
        Supplier supplier = find(id);
        references.requireUnreferenced(MasterReferenceGuard.Master.SUPPLIER, id, "Supplier " + supplier.getCode());
        suppliers.delete(supplier);
        audit.record("SUPPLIER_DELETED", "SUPPLIER", String.valueOf(id), "Supplier " + supplier.getCode());
    }

    private void validate(SupplierRequest request, String gstin) {
        MasterRules.requireStateMatchesCode(request.stateCode(), request.state());
        MasterRules.requireGstinMatchesState(gstin, request.stateCode());
        MasterRules.requireContact(request.phone(), request.email());
    }

    private void apply(Supplier supplier, SupplierRequest request, String gstin) {
        supplier.setName(request.name().trim());
        supplier.setGstin(gstin);
        supplier.setAddress(request.address().trim());
        supplier.setStateName(request.state().trim());
        supplier.setStateCode(request.stateCode());
        supplier.setCity(Values.nullIfBlank(request.city()));
        supplier.setContactPerson(Values.nullIfBlank(request.contactPerson()));
        supplier.setPhone(Values.nullIfBlank(request.phone()));
        supplier.setEmail(Values.nullIfBlank(request.email()));
        if (request.active() != null) {
            supplier.setActive(request.active());
        }
    }

    private Supplier find(Long id) {
        return suppliers.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Supplier " + id + " was not found."));
    }
}