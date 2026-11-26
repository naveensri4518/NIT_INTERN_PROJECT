package com.nexora.repository;

import com.nexora.entity.StockMovement;
import com.nexora.enums.StockSourceType;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StockMovementRepository extends JpaRepository<StockMovement, Long> {

    /** Full history of one item in ledger order. Running balances are computed from this list. */
    List<StockMovement> findByRawMaterialIdOrderByRecordedAtAscIdAsc(Long rawMaterialId);

    List<StockMovement> findByPackagingMaterialIdOrderByRecordedAtAscIdAsc(Long packagingMaterialId);

    List<StockMovement> findByProductIdOrderByRecordedAtAscIdAsc(Long productId);

    /** Balance for one item, derived from the ledger. Call under a row lock on the item to keep it consistent. */
    @Query("select coalesce(sum(m.quantity), 0) from StockMovement m where m.rawMaterial.id = :itemId")
    BigDecimal sumForRawMaterial(@Param("itemId") Long itemId);

    @Query("select coalesce(sum(m.quantity), 0) from StockMovement m where m.packagingMaterial.id = :itemId")
    BigDecimal sumForPackagingMaterial(@Param("itemId") Long itemId);

    @Query("select coalesce(sum(m.quantity), 0) from StockMovement m where m.product.id = :itemId")
    BigDecimal sumForProduct(@Param("itemId") Long itemId);

    /** First ledger row posted by a production run. Rows before it are the stock the run was costed against. */
    @Query("select min(m.id) from StockMovement m where m.sourceType = :sourceType and m.sourceId = :sourceId")
    Long findFirstIdBySource(@Param("sourceType") StockSourceType sourceType, @Param("sourceId") Long sourceId);
}
