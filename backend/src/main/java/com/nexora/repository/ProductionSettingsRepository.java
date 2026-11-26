package com.nexora.repository;

import com.nexora.entity.ProductionSettings;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductionSettingsRepository extends JpaRepository<ProductionSettings, Integer> {
}