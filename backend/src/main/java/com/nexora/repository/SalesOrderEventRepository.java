package com.nexora.repository;

import com.nexora.entity.SalesOrderEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SalesOrderEventRepository extends JpaRepository<SalesOrderEvent, Long> {
}