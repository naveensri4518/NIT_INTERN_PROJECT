package com.nexora.service;

import com.nexora.dto.common.PageResponse;
import com.nexora.dto.master.MasterDtos.CustomerRequest;
import com.nexora.dto.master.MasterDtos.CustomerResponse;
import com.nexora.entity.Customer;
import com.nexora.enums.CustomerType;
import com.nexora.exception.ConflictException;
import com.nexora.exception.ResourceNotFoundException;
import com.nexora.repository.CustomerRepository;
import com.nexora.security.Access;
import com.nexora.util.MasterSpecifications;
import com.nexora.util.Values;
import java.math.BigDecimal;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Customer master. Deactivate instead of deleting once a customer has transactions. */
@Service
public class CustomerService {

    private final CustomerRepository customers;
    private final MasterReferenceGuard references;
    private final AuditService audit;

    public CustomerService(CustomerRepository customers, MasterReferenceGuard references, AuditService audit) {
        this.customers = customers;
        this.references = references;
        this.audit = audit;
    }

    @PreAuthorize(Access.COMMERCIAL_READERS)
    @Transactional(readOnly = true)
    public PageResponse<CustomerResponse> list(String query, CustomerType type, String stateCode, Boolean active,
                                               Pageable pageable) {
        Specification<Customer> spec = MasterSpecifications.<Customer>textContains(query, "name", "code", "city")
                .and(MasterSpecifications.<Customer>equalTo("customerType", type))
                .and(MasterSpecifications.<Customer>equalTo("stateCode", stateCode))
                .and(MasterSpecifications.<Customer>activeEquals(active));
        return PageResponse.from(customers.findAll(spec, pageable).map(CustomerResponse::from));
    }

    @PreAuthorize(Access.COMMERCIAL_READERS)
    @Transactional(readOnly = true)
    public CustomerResponse get(Long id) {
        return CustomerResponse.from(find(id));
    }

    @PreAuthorize(Access.ADMIN_OR_SALESMAN)
    @Transactional
    public CustomerResponse create(CustomerRequest request) {
        String code = MasterRules.code(request.code());
        if (customers.existsByCode(code)) {
            throw new ConflictException("Customer code " + code + " already exists.");
        }
        String gstin = MasterRules.gstin(request.gstin());
        String name = request.name().trim();
        validateParty(request, gstin);
        if (gstin != null && customers.existsByGstin(gstin)) {
            throw new ConflictException("GSTIN " + gstin + " is already registered to another customer.");
        }
        if (customers.existsByNameIgnoreCaseAndStateCode(name, request.stateCode())) {
            throw new ConflictException("A customer named " + name + " already exists in " + request.state().trim() + ".");
        }

        Customer customer = new Customer();
        customer.setCode(code);
        apply(customer, request, gstin);
        Customer saved = customers.save(customer);
        audit.record("CUSTOMER_CREATED", "CUSTOMER", String.valueOf(saved.getId()), "Customer " + code);
        return CustomerResponse.from(saved);
    }

    /** The customer code is fixed after creation, because historical documents refer to it. */
    @PreAuthorize(Access.ADMIN_OR_SALESMAN)
    @Transactional
    public CustomerResponse update(Long id, CustomerRequest request) {
        Customer customer = find(id);
        String gstin = MasterRules.gstin(request.gstin());
        String name = request.name().trim();
        validateParty(request, gstin);
        if (gstin != null && !gstin.equals(customer.getGstin()) && customers.existsByGstin(gstin)) {
            throw new ConflictException("GSTIN " + gstin + " is already registered to another customer.");
        }
        if (customers.existsByNameIgnoreCaseAndStateCodeAndIdNot(name, request.stateCode(), id)) {
            throw new ConflictException("A customer named " + name + " already exists in " + request.state().trim() + ".");
        }
        apply(customer, request, gstin);
        audit.record("CUSTOMER_UPDATED", "CUSTOMER", String.valueOf(id), "Customer " + customer.getCode());
        return CustomerResponse.from(customer);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public CustomerResponse setActive(Long id, boolean active) {
        Customer customer = find(id);
        customer.setActive(active);
        audit.record(active ? "CUSTOMER_ACTIVATED" : "CUSTOMER_DEACTIVATED", "CUSTOMER", String.valueOf(id),
                "Customer " + customer.getCode());
        return CustomerResponse.from(customer);
    }

    @PreAuthorize(Access.ADMIN)
    @Transactional
    public void delete(Long id) {
        Customer customer = find(id);
        references.requireUnreferenced(MasterReferenceGuard.Master.CUSTOMER, id, "Customer " + customer.getCode());
        customers.delete(customer);
        audit.record("CUSTOMER_DELETED", "CUSTOMER", String.valueOf(id), "Customer " + customer.getCode());
    }

    private void validateParty(CustomerRequest request, String gstin) {
        MasterRules.requireStateMatchesCode(request.stateCode(), request.state());
        MasterRules.requireGstinMatchesState(gstin, request.stateCode());
    }

    private void apply(Customer customer, CustomerRequest request, String gstin) {
        customer.setName(request.name().trim());
        customer.setCustomerType(request.customerType());
        customer.setGstin(gstin);
        customer.setBillingAddress(request.billingAddress().trim());
        customer.setStateName(request.state().trim());
        customer.setStateCode(request.stateCode());
        customer.setCity(Values.nullIfBlank(request.city()));
        customer.setPhone(Values.nullIfBlank(request.phone()));
        customer.setEmail(Values.nullIfBlank(request.email()));
        customer.setCreditLimit(request.creditLimit() == null ? BigDecimal.ZERO : request.creditLimit());
        if (request.active() != null) {
            customer.setActive(request.active());
        }
    }

    private Customer find(Long id) {
        return customers.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Customer " + id + " was not found."));
    }
}