package com.nexora.repository;

import com.nexora.entity.DispatchItem;
import com.nexora.enums.DispatchStatus;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface DispatchItemRepository extends JpaRepository<DispatchItem, Long> {

    /** Quantity already dispatched against one order line. Cancelled dispatches do not count. */
    @Query("""
            select coalesce(sum(di.quantity), 0) from DispatchItem di
            where di.salesOrderItem.id = :lineId and di.dispatch.status <> com.nexora.enums.DispatchStatus.CANCELLED
            """)
    BigDecimal sumDispatchedForLine(@Param("lineId") Long lineId);

    /** Dispatch lines recorded against an invoice that is not cancelled dispatch. Used to block invoice cancellation. */
    long countByDispatchInvoiceIdAndDispatchStatusNot(Long invoiceId, DispatchStatus status);

    List<DispatchItem> findByDispatchIdOrderByIdAsc(Long dispatchId);
}