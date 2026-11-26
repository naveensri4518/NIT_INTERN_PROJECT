-- Audit trail: previous and updated values. Each row stores a JSON object of the fields that changed or were set.
-- before_values is null for creations. after_values is null for entries that record no state, such as sign-ins.
-- The table stays append-only: the V2 triggers block updates and deletes.

ALTER TABLE audit_logs
    ADD COLUMN before_values TEXT NULL,
    ADD COLUMN after_values TEXT NULL;

CREATE INDEX ix_audit_logs_action ON audit_logs (action, occurred_at);
