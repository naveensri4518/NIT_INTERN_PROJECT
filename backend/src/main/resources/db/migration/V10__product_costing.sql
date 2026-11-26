-- Product costing. A completed run keeps a snapshot of its cost, taken when the run is posted. A later purchase or
-- price change never rewrites a past run. Runs completed before this migration have no snapshot until the costing
-- backfill is run (POST /api/costing/backfill). Their cost is recomputed from the ledger rows that came before the run.

ALTER TABLE production_runs
    ADD COLUMN electricity_expense DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    ADD COLUMN other_overhead_expense DECIMAL(15,2) NOT NULL DEFAULT 0.00,
    ADD COLUMN costing_method VARCHAR(40) NULL,
    ADD COLUMN costed_at DATETIME(6) NULL,
    ADD COLUMN raw_material_cost DECIMAL(15,2) NULL,
    ADD COLUMN packaging_cost DECIMAL(15,2) NULL,
    ADD COLUMN total_run_cost DECIMAL(15,2) NULL,
    ADD COLUMN cost_per_packet DECIMAL(15,4) NULL,
    ADD COLUMN selling_price_snapshot DECIMAL(15,2) NULL;

ALTER TABLE production_runs ADD CONSTRAINT ck_production_runs_overheads CHECK (
    electricity_expense >= 0 AND other_overhead_expense >= 0);

ALTER TABLE production_run_lines
    ADD COLUMN unit_cost_applied DECIMAL(15,4) NULL,
    ADD COLUMN material_cost DECIMAL(15,2) NULL;

ALTER TABLE production_run_lines ADD CONSTRAINT ck_production_run_lines_cost CHECK (
    unit_cost_applied IS NULL OR unit_cost_applied >= 0);
