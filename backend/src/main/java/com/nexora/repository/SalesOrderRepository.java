package com.nexora.repository;

import com.nexora.entity.SalesOrder;
import com.nexora.enums.SalesOrderStatus;
import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long>, JpaSpecificationExecutor<SalesOrder> {

    /** Orders created by one user. Used to scope a salesman's view to their own orders. */
    Page<SalesOrder> findByCreatedByUsername(String username, Pageable pageable);

    /** Orders that can still be dispatched. Used by the dispatch screen, which warehouse staff can read. */
    List<SalesOrder> findByStatusInOrderByOrderDateAscIdAsc(Collection<SalesOrderStatus> statuses);

    /** Locks the order row, so two invoices cannot be issued for the same order at once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select o from SalesOrder o where o.id = :id")
    Optional<SalesOrder> findByIdForUpdate(@Param("id") Long id);
}
