# Benchmark Seed Scenario

The demo database is loaded in two steps. The SQL script creates the master records. The backend then creates the
demo accounts and opening stock.

1. `database/seed/master_data.sql` inserts customers, suppliers, products, raw and packaging materials, price lists,
   and Bills of Materials (BOMs). Run it once, after the schema exists.
2. `DemoDataSeeder` (in `backend/src/main/java/com/nexora/service`) runs when the backend starts with
   `SEED_BENCHMARK_DATA=true` and `SEED_USER_PASSWORD` set (at least 10 characters). It creates five demo accounts and
   posts one opening stock movement for each raw and packaging material.

> **Open decision.** The seeded quantities and prices do not match the NIT brief or the benchmark test. See
> [benchmark-results.md section 3](benchmark-results.md#3-differences-and-why-they-occur) before using the seed for the
> demo.

## What the scripts load

| Area | Count | Source |
|------|-------|--------|
| Demo accounts | 5 | `DemoDataSeeder`: `admin`, `salesman`, `production`, `auditor`, `owner`. Email `<username>@nexora.local`. Password from `SEED_USER_PASSWORD` |
| Customers | 6 | `master_data.sql`. All in Tamil Nadu (state code 33). Includes Kaveri Supermarket (CUS-001) |
| Suppliers | several | `master_data.sql` |
| Products | 6 | `master_data.sql`. Includes Murukku (Thenkuzhal) 200 g (`MUR-THN-200`, selling price ₹95, GST 5%) |
| Raw materials | 11 | `master_data.sql`. Includes rice flour, palm oil, chilli powder |
| Packaging materials | 5 | `master_data.sql`. Includes pouches of 150 g, 200 g and 250 g, a 12-count carton, and a label |
| Price lists | 2 | `master_data.sql`. Retail and distributor, effective from 1 April 2026 |
| BOMs | 5 | `master_data.sql`. Version 1 for each product. Four are ACTIVE. Banana chips is DRAFT |
| Opening stock | 16 lines | `DemoDataSeeder`. One `OPENING_STOCK` row per raw and packaging material |

Finished goods start at zero. Purchases, production runs, sales orders, invoices, dispatches and payments are not in the seed.

## Opening stock loaded by the seed

| Item (SKU) | Quantity |
|------------|---------|
| Rice flour (`RM-RICE-FLOUR`) | 300 |
| Urad dal flour (`RM-URAD-FLOUR`) | 120 |
| Besan (`RM-BESAN`) | 250 |
| Groundnut (`RM-GROUNDNUT`) | 90 |
| Potato (`RM-POTATO`) | 900 |
| Banana (`RM-BANANA`) | 300 |
| Sugar (`RM-SUGAR`) | 260 |
| Ghee (`RM-GHEE`) | 60 |
| Palm oil (`RM-PALM-OIL`) | 1,800 |
| Salt (`RM-SALT`) | 200 |
| Chilli powder (`RM-CHILLI`) | 48 |
| Pouch 150 g (`PK-POUCH-150`) | 3,000 |
| Pouch 200 g (`PK-POUCH-200`) | 4,000 |
| Pouch 250 g (`PK-POUCH-250`) | 2,500 |
| Carton 12 (`PK-CARTON-12`) | 600 |
| Label 200 g (`PK-LABEL-200`) | 5,000 |

## How the seed behaves

- **Idempotent per item.** An account that already exists is left alone. An item that already has any stock movement gets
  no opening balance. Restarting the backend does not double stock.
- **Atomic.** Accounts and opening stock are created in one transaction. A failure rolls both back.
- **Through the services.** Accounts are created by `UserService`, and stock by `InventoryService`, so the same validation
  and audit rules apply.
- **Warns on missing masters.** If `master_data.sql` has not been run, the seed logs a warning for each missing item and
  continues.

## Checks after loading

- Raw material balances equal the quantities above. For example, rice flour shows 300 kg.
- `GET /api/boms` returns the BOMs listed above.
- The `admin` account can sign in, and the `salesman` account has the SALESMAN role only.
