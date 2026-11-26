package com.nexora.repository;

import com.nexora.entity.BillOfMaterial;
import com.nexora.enums.BomStatus;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface BillOfMaterialRepository extends JpaRepository<BillOfMaterial, Long>, JpaSpecificationExecutor<BillOfMaterial> {

    List<BillOfMaterial> findByProductIdAndStatus(Long productId, BomStatus status);

    @Query("select coalesce(max(b.version), 0) from BillOfMaterial b where b.product.id = :productId")
    int findMaxVersion(@Param("productId") Long productId);
}