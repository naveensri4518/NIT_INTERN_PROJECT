package com.nexora.repository;

import com.nexora.entity.SalesOrderItem;
import com.nexora.enums.SalesOrderStatus;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalesOrderItemRepository extends JpaRepository<SalesOrderItem, Long> {

    /**
     * Lines of a product on orders that hold stock: approved, invoiced, or partly dispatched. Their open quantity
     * is reserved against finished-goods stock.
     */
    @Query("""
            select i from SalesOrderItem i join fetch i.salesOrder o
            where i.product.id = :productId and o.status in :statuses
            """)
    List<SalesOrderItem> findLinesOfProductWithStatus(@Param("productId") Long productId,
                                                      @Param("statuses") Collection<SalesOrderStatus> statuses);
}