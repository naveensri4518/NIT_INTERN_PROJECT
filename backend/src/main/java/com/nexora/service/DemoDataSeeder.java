package com.nexora.service;

import com.nexora.config.SeedProperties;
import com.nexora.dto.admin.UserDtos.UserCreateRequest;
import com.nexora.enums.ItemType;
import com.nexora.enums.RoleCode;
import com.nexora.enums.StockMovementType;
import com.nexora.repository.UserRepository;
import com.nexora.service.InventoryService.MovementCommand;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Loads what the benchmark needs beyond master data: one demo account per role, and opening stock for each raw and
 * packaging material. Master records come from database/seed/master_data.sql. Run that script first, then start the
 * backend with SEED_BENCHMARK_DATA=true.
 *
 * <p>Idempotent. Accounts that exist are left alone, and an item that already has stock movements gets no opening
 * balance. So restarting the backend never doubles stock.
 */
@Component
public class DemoDataSeeder implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DemoDataSeeder.class);
    private static final String OPENING_DOCUMENT = "OB-BENCHMARK-2611";

    private record StockSeed(ItemType type, String sku, BigDecimal quantity) {
    }

    private static final List<StockSeed> OPENING_STOCK = List.of(
            new StockSeed(ItemType.RAW_MATERIAL, "RM-RICE-FLOUR", bd("300")),
            new StockSeed(ItemType.RAW_MATERIAL, "RM-URAD-FLOUR", bd("120")),
            new StockSeed(ItemType.RAW_MATERIAL, "RM-BESAN", bd("250")),
            new StockSeed(ItemType.RAW_MATERIAL, "RM-GROUNDNUT", bd("90")),
            new StockSeed(ItemType.RAW_MATERIAL, "RM-POTATO", bd("900")),
            new StockSeed(ItemType.RAW_MATERIAL, "RM-BANANA", bd("300")),
            new StockSeed(ItemType.RAW_MATERIAL, "RM-SUGAR", bd("260")),
            new StockSeed(ItemType.RAW_MATERIAL, "RM-GHEE", bd("60")),
            new StockSeed(ItemType.RAW_MATERIAL, "RM-PALM-OIL", bd("1800")),
            new StockSeed(ItemType.RAW_MATERIAL, "RM-SALT", bd("200")),
            new StockSeed(ItemType.RAW_MATERIAL, "RM-CHILLI", bd("48")),
            new StockSeed(ItemType.PACKAGING_MATERIAL, "PK-POUCH-150", bd("3000")),
            new StockSeed(ItemType.PACKAGING_MATERIAL, "PK-POUCH-200", bd("4000")),
            new StockSeed(ItemType.PACKAGING_MATERIAL, "PK-POUCH-250", bd("2500")),
            new StockSeed(ItemType.PACKAGING_MATERIAL, "PK-CARTON-12", bd("600")),
            new StockSeed(ItemType.PACKAGING_MATERIAL, "PK-LABEL-200", bd("5000")));

    private static final Map<String, RoleCode> DEMO_ACCOUNTS = Map.of(
            "admin", RoleCode.ADMIN,
            "salesman", RoleCode.SALESMAN,
            "production", RoleCode.PRODUCTION,
            "auditor", RoleCode.AUDITOR,
            "owner", RoleCode.OWNER);

    private final SeedProperties properties;
    private final TransactionTemplate transactionTemplate;
    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final UserService userService;
    private final InventoryService inventory;

    public DemoDataSeeder(SeedProperties properties,
                          PlatformTransactionManager transactionManager,
                          JdbcTemplate jdbc,
                          UserRepository users,
                          UserService userService,
                          InventoryService inventory) {
        this.properties = properties;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.jdbc = jdbc;
        this.users = users;
        this.userService = userService;
        this.inventory = inventory;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!properties.enabled()) {
            return;
        }
        String password = properties.userPassword();
        if (password == null || password.length() < 10) {
            throw new IllegalStateException(
                    "SEED_USER_PASSWORD (at least 10 characters) is required when SEED_BENCHMARK_DATA=true.");
        }
        transactionTemplate.executeWithoutResult(status -> {
            createMissingAccounts(password);
            loadOpeningStock();
        });
    }

    private void createMissingAccounts(String password) {
        for (Map.Entry<String, RoleCode> account : DEMO_ACCOUNTS.entrySet()) {
            if (users.existsByUsername(account.getKey())) {
                continue;
            }
            userService.create(new UserCreateRequest(account.getKey(), account.getKey() + "@nexora.local",
                    displayName(account.getValue()), password, Set.of(account.getValue())));
            log.info("Demo account created: {}", account.getKey());
        }
    }

    private void loadOpeningStock() {
        for (StockSeed seed : OPENING_STOCK) {
            String table = seed.type() == ItemType.RAW_MATERIAL ? "raw_materials" : "packaging_materials";
            String column = seed.type() == ItemType.RAW_MATERIAL ? "raw_material_id" : "packaging_material_id";
            List<Long> ids = jdbc.queryForList("SELECT id FROM " + table + " WHERE code = ?", Long.class, seed.sku());
            if (ids.isEmpty()) {
                log.warn("Opening stock skipped for {}: master record missing. Run database/seed/master_data.sql first.",
                        seed.sku());
                continue;
            }
            Long itemId = ids.get(0);
            Long movements = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM stock_movements WHERE " + column + " = ?", Long.class, itemId);
            if (movements != null && movements > 0) {
                continue;
            }
            inventory.record(new MovementCommand(seed.type(), itemId, StockMovementType.OPENING_STOCK,
                    seed.quantity(), OPENING_DOCUMENT, null, "Benchmark opening stock"));
        }
    }

    private static String displayName(RoleCode role) {
        return switch (role) {
            case ADMIN -> "Meena Subramanian (Admin)";
            case SALESMAN -> "Karthik Raman (Salesman)";
            case PRODUCTION -> "Senthil Kumar (Production)";
            case AUDITOR -> "Priya Natarajan (Auditor)";
            case OWNER -> "Rajesh Venkatesan (Owner)";
        };
    }

    private static BigDecimal bd(String value) {
        return new BigDecimal(value);
    }
}