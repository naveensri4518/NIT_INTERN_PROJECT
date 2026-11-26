package com.nexora.repository;

import com.nexora.entity.PriceListItem;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PriceListItemRepository extends JpaRepository<PriceListItem, Long> {

    /** Every price for a product on active lists. The caller applies the customer type and date rules. */
    @Query("select i from PriceListItem i join fetch i.priceList l where i.product.id = :productId and l.active = true")
    List<PriceListItem> findActiveForProduct(@Param("productId") Long productId);
}