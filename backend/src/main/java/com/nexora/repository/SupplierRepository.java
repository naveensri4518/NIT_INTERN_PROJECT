package com.nexora.repository;

import com.nexora.entity.Supplier;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface SupplierRepository extends JpaRepository<Supplier, Long>, JpaSpecificationExecutor<Supplier> {

    boolean existsByCode(String code);

    boolean existsByGstin(String gstin);

    boolean existsByGstinAndIdNot(String gstin, Long id);

    boolean existsByNameIgnoreCaseAndStateCode(String name, String stateCode);

    boolean existsByNameIgnoreCaseAndStateCodeAndIdNot(String name, String stateCode, Long id);
}