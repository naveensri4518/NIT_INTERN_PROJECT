package com.nexora.repository;

import com.nexora.dto.inventory.InventoryDtos.StockBalanceResponse;
import com.nexora.enums.ItemType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.List;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

/**
 * Reads stock balances from the derived views (V2 migration). The views sum stock_movements, so balances are
 * never stored or overwritten. Reorder levels come from the master tables. Products have no reorder level, so they
 * never raise a low-stock alert.
 */
@Repository
public class StockBalanceRepository {

    private static final String RAW_SQL = """
            SELECT b.raw_material_id AS item_id, b.code, b.name, b.unit_code, b.balance_quantity, m.reorder_level
            FROM v_raw_material_balances b
            JOIN raw_materials m ON m.id = b.raw_material_id
            ORDER BY b.code
            """;

    private static final String PACKAGING_SQL = """
            SELECT b.packaging_material_id AS item_id, b.code, b.name, b.unit_code, b.balance_quantity, m.reorder_level
            FROM v_packaging_material_balances b
            JOIN packaging_materials m ON m.id = b.packaging_material_id
            ORDER BY b.code
            """;

    private static final String PRODUCT_SQL = """
            SELECT product_id AS item_id, code, name, unit_code, balance_quantity, NULL AS reorder_level
            FROM v_product_balances ORDER BY code
            """;

    private final JdbcTemplate jdbcTemplate;

    public StockBalanceRepository(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public List<StockBalanceResponse> findBalances(ItemType itemType) {
        String sql = switch (itemType) {
            case RAW_MATERIAL -> RAW_SQL;
            case PACKAGING_MATERIAL -> PACKAGING_SQL;
            case FINISHED_PRODUCT -> PRODUCT_SQL;
        };
        return jdbcTemplate.query(sql, (rs, rowNum) -> {
            BigDecimal balance = rs.getBigDecimal("balance_quantity").setScale(3, RoundingMode.HALF_UP);
            BigDecimal reorder = rs.getBigDecimal("reorder_level");
            boolean lowStock = reorder != null && reorder.signum() > 0 && balance.compareTo(reorder) <= 0;
            return new StockBalanceResponse(
                    itemType,
                    rs.getLong("item_id"),
                    rs.getString("code"),
                    rs.getString("name"),
                    rs.getString("unit_code"),
                    balance,
                    reorder,
                    lowStock);
        });
    }

    public List<StockBalanceResponse> findAllBalances() {
        return Arrays.stream(ItemType.values())
                .flatMap(type -> findBalances(type).stream())
                .toList();
    }
}
