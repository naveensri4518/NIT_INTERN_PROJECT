package com.nexora.repository;

import com.nexora.entity.BomItem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface BomItemRepository extends JpaRepository<BomItem, Long> {
}
