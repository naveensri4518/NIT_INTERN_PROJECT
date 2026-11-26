package com.nexora.repository;

import com.nexora.entity.PackagingMaterial;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PackagingMaterialRepository extends JpaRepository<PackagingMaterial, Long>, JpaSpecificationExecutor<PackagingMaterial> {

    boolean existsByCode(String code);

    boolean existsByCodeAndIdNot(String code, Long id);

    boolean existsByNameIgnoreCase(String name);

    boolean existsByNameIgnoreCaseAndIdNot(String name, Long id);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select m from PackagingMaterial m where m.id = :id")
    Optional<PackagingMaterial> findByIdForUpdate(@Param("id") Long id);
}