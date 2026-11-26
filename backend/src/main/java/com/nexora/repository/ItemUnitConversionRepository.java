package com.nexora.repository;

import com.nexora.entity.ItemUnitConversion;
import com.nexora.enums.ItemType;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ItemUnitConversionRepository extends JpaRepository<ItemUnitConversion, Long> {

    List<ItemUnitConversion> findByItemTypeAndItemIdOrderByIdAsc(ItemType itemType, Long itemId);

    Optional<ItemUnitConversion> findByItemTypeAndItemIdAndFromUnitIdAndToUnitId(
            ItemType itemType, Long itemId, Long fromUnitId, Long toUnitId);
}
