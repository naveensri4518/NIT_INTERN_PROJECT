package com.nexora.service;

import com.nexora.exception.ConflictException;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Stops deletion of master records that historical transactions still refer to. A referenced record can only be
 * deactivated. Table and column names below are fixed constants, never user input.
 */
@Component
public class MasterReferenceGuard {

    public enum Master {
        CUSTOMER, SUPPLIER, PRODUCT, RAW_MATERIAL, PACKAGING_MATERIAL, UNIT, CATEGORY, PRICE_LIST, BOM
    }

    private record Reference(String table, String column) {
    }

    private static final Map<Master, List<Reference>> REFERENCES = new EnumMap<>(Map.of(
            Master.CUSTOMER, List.of(new Reference("sales_orders", "customer_id"),
                    new Reference("invoices", "customer_id")),
            Master.SUPPLIER, List.of(new Reference("purchases", "supplier_id")),
            Master.PRODUCT, List.of(new Reference("sales_order_items", "product_id"),
                    new Reference("invoice_items", "product_id"),
                    new Reference("stock_movements", "product_id"),
                    new Reference("boms", "product_id"),
                    new Reference("price_list_items", "product_id")),
            Master.RAW_MATERIAL, List.of(new Reference("bom_items", "raw_material_id"),
                    new Reference("purchase_items", "raw_material_id"),
                    new Reference("stock_movements", "raw_material_id")),
            Master.PACKAGING_MATERIAL, List.of(new Reference("bom_items", "packaging_material_id"),
                    new Reference("purchase_items", "packaging_material_id"),
                    new Reference("stock_movements", "packaging_material_id")),
            Master.UNIT, List.of(new Reference("products", "unit_id"),
                    new Reference("raw_materials", "unit_id"),
                    new Reference("packaging_materials", "unit_id"),
                    new Reference("bom_items", "unit_id"),
                    new Reference("purchase_items", "unit_id"),
                    new Reference("stock_movements", "unit_id")),
            Master.CATEGORY, List.of(new Reference("products", "category_id")),
            Master.PRICE_LIST, List.of(),
            Master.BOM, List.of(new Reference("production_runs", "bom_id"))));

    private final JdbcTemplate jdbc;

    public MasterReferenceGuard(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Number of rows in transaction tables that point at this master record. */
    public long countReferences(Master master, Long id) {
        long total = 0;
        for (Reference reference : REFERENCES.get(master)) {
            Long count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM " + reference.table() + " WHERE " + reference.column() + " = ?",
                    Long.class, id);
            total += count == null ? 0 : count;
        }
        return total;
    }

    /** Throws a conflict when any transaction refers to the record, telling the caller to deactivate it instead. */
    public void requireUnreferenced(Master master, Long id, String label) {
        long references = countReferences(master, id);
        if (references > 0) {
            throw new ConflictException(label + " is used by " + references
                    + " historical record(s) and cannot be deleted. Deactivate it instead.");
        }
    }
}