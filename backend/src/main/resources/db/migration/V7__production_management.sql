-- V7: production management.
--
-- 1. Each stock movement for a document line is unique. The posting code also locks the production run, but this
--    index means the database rejects a second posting of the same line even if application code is wrong.
-- 2. Production runs keep the BOM version they used, the batch count, the expected output, expenses, the supervisor,
--    the tolerances in force when the run was planned, and the yield result.
-- 3. Production run lines snapshot the standard and planned quantities and record the actual issue, damage and
--    consumption variance for each material.
-- 4. Tolerances are stored in a single settings row. A run copies the values when it is planned.

ALTER TABLE stock_movements
    ADD CONSTRAINT uk_stock_movements_document_line UNIQUE (source_type, source_id, movement_type, source_line_id);

ALTER TABLE production_runs
    ADD COLUMN bom_version INT NULL AFTER bom_id,
    ADD COLUMN batch_count DECIMAL(15,3) NULL AFTER bom_version,
    ADD COLUMN expected_output DECIMAL(15,3) NULL AFTER batch_count,
    ADD COLUMN supervisor_name VARCHAR(120) NULL AFTER run_date,
    ADD COLUMN labour_expense DECIMAL(15,2) NOT NULL DEFAULT 0.00 AFTER completed_at,
    ADD COLUMN gas_power_expense DECIMAL(15,2) NOT NULL DEFAULT 0.00 AFTER labour_expense,
    ADD COLUMN consumption_tolerance_pct DECIMAL(5,2) NOT NULL DEFAULT 3.00 AFTER gas_power_expense,
    ADD COLUMN yield_tolerance_pct DECIMAL(5,2) NOT NULL DEFAULT 3.00 AFTER consumption_tolerance_pct,
    ADD COLUMN yield_variance_pct DECIMAL(9,2) NULL AFTER yield_tolerance_pct,
    ADD COLUMN flagged BOOLEAN NOT NULL DEFAULT FALSE AFTER yield_variance_pct;

-- Existing runs (none in the dev database at the time of writing) keep their planned quantity as the expected output.
UPDATE production_runs r
JOIN boms b ON b.id = r.bom_id
SET r.bom_version = b.version,
    r.batch_count = ROUND(r.planned_quantity / b.batch_output_quantity, 3),
    r.expected_output = r.planned_quantity;

ALTER TABLE production_runs MODIFY bom_version INT NOT NULL;
ALTER TABLE production_runs MODIFY batch_count DECIMAL(15,3) NOT NULL;
ALTER TABLE production_runs MODIFY expected_output DECIMAL(15,3) NOT NULL;
ALTER TABLE production_runs DROP CHECK ck_production_runs_planned;
ALTER TABLE production_runs DROP CHECK ck_production_runs_wastage;
ALTER TABLE production_runs DROP COLUMN planned_quantity;
ALTER TABLE production_runs DROP COLUMN wastage_quantity;
ALTER TABLE production_runs ADD CONSTRAINT ck_production_runs_batches CHECK (batch_count > 0);
ALTER TABLE production_runs ADD CONSTRAINT ck_production_runs_expected CHECK (expected_output > 0);
ALTER TABLE production_runs ADD CONSTRAINT ck_production_runs_tolerances CHECK (
    consumption_tolerance_pct >= 0 AND yield_tolerance_pct >= 0);
ALTER TABLE production_runs ADD CONSTRAINT ck_production_runs_expenses CHECK (
    labour_expense >= 0 AND gas_power_expense >= 0);

CREATE TABLE production_run_lines (
    id                       BIGINT        NOT NULL AUTO_INCREMENT,
    production_run_id        BIGINT        NOT NULL,
    raw_material_id          BIGINT        NULL,
    packaging_material_id    BIGINT        NULL,
    unit_id                  BIGINT        NOT NULL,
    standard_quantity        DECIMAL(15,3) NOT NULL,
    wastage_percent          DECIMAL(5,2)  NOT NULL DEFAULT 0.00,
    planned_quantity         DECIMAL(15,3) NOT NULL,
    actual_issued_quantity   DECIMAL(15,3) NULL,
    damaged_quantity         DECIMAL(15,3) NULL,
    consumption_variance_pct DECIMAL(9,2)  NULL,
    consumption_alert        BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at               DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at               DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT fk_prl_run FOREIGN KEY (production_run_id) REFERENCES production_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_prl_raw FOREIGN KEY (raw_material_id) REFERENCES raw_materials (id),
    CONSTRAINT fk_prl_packaging FOREIGN KEY (packaging_material_id) REFERENCES packaging_materials (id),
    CONSTRAINT fk_prl_unit FOREIGN KEY (unit_id) REFERENCES units_of_measure (id),
    CONSTRAINT uk_prl_raw UNIQUE (production_run_id, raw_material_id),
    CONSTRAINT uk_prl_packaging UNIQUE (production_run_id, packaging_material_id),
    CONSTRAINT ck_prl_one_material CHECK ((raw_material_id IS NOT NULL) + (packaging_material_id IS NOT NULL) = 1),
    CONSTRAINT ck_prl_standard CHECK (standard_quantity > 0),
    CONSTRAINT ck_prl_planned CHECK (planned_quantity >= 0),
    CONSTRAINT ck_prl_wastage CHECK (wastage_percent BETWEEN 0 AND 100),
    CONSTRAINT ck_prl_damage CHECK (damaged_quantity IS NULL OR (damaged_quantity >= 0 AND damaged_quantity <= actual_issued_quantity)),
    CONSTRAINT ck_prl_actual CHECK (actual_issued_quantity IS NULL OR actual_issued_quantity >= 0),
    KEY ix_prl_run (production_run_id)
) ENGINE = InnoDB;

CREATE TABLE production_settings (
    id                        INT           NOT NULL,
    consumption_tolerance_pct DECIMAL(5,2)  NOT NULL DEFAULT 3.00,
    yield_tolerance_pct       DECIMAL(5,2)  NOT NULL DEFAULT 3.00,
    updated_by                BIGINT        NULL,
    updated_at                DATETIME(6)   NOT NULL DEFAULT CURRENT_TIMESTAMP(6) ON UPDATE CURRENT_TIMESTAMP(6),
    PRIMARY KEY (id),
    CONSTRAINT ck_production_settings_single CHECK (id = 1),
    CONSTRAINT ck_production_settings_tolerances CHECK (
        consumption_tolerance_pct BETWEEN 0 AND 100 AND yield_tolerance_pct BETWEEN 0 AND 100),
    CONSTRAINT fk_production_settings_user FOREIGN KEY (updated_by) REFERENCES users (id)
) ENGINE = InnoDB;

INSERT INTO production_settings (id, consumption_tolerance_pct, yield_tolerance_pct) VALUES (1, 3.00, 3.00);
