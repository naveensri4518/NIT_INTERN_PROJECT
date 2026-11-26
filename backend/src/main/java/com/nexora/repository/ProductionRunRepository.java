package com.nexora.repository;

import com.nexora.entity.ProductionRun;
import jakarta.persistence.LockModeType;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ProductionRunRepository extends JpaRepository<ProductionRun, Long>, JpaSpecificationExecutor<ProductionRun> {

    /**
     * Locks the run row for the duration of the transaction. Completing a run reads the status under this lock,
     * so two completions of the same run cannot both post stock.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select r from ProductionRun r where r.id = :id")
    Optional<ProductionRun> findByIdForUpdate(@Param("id") Long id);
}