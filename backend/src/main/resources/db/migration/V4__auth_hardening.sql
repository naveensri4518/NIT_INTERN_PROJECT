-- V4: authentication hardening.
--  * token_version: incremented on password change or admin password reset. Tokens carry the version they were
--    issued with, and a mismatch invalidates them.
--  * failed_login_attempts / locked_until: brute-force protection. Locks the account for a fixed period after
--    repeated failed sign-ins.
--  * revoked_tokens: JWT IDs (jti) of tokens revoked by logout. Rows are purged after the token would have expired.

ALTER TABLE users
    ADD COLUMN token_version INT NOT NULL DEFAULT 0,
    ADD COLUMN failed_login_attempts INT NOT NULL DEFAULT 0,
    ADD COLUMN locked_until DATETIME(6) NULL,
    ADD CONSTRAINT ck_users_failed_attempts CHECK (failed_login_attempts >= 0),
    ADD CONSTRAINT ck_users_token_version CHECK (token_version >= 0);

CREATE TABLE revoked_tokens (
    jti        VARCHAR(36) NOT NULL,
    user_id    BIGINT      NOT NULL,
    revoked_at DATETIME(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    expires_at DATETIME(6) NOT NULL,
    PRIMARY KEY (jti),
    KEY ix_revoked_tokens_expires (expires_at),
    CONSTRAINT fk_revoked_tokens_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE
) ENGINE = InnoDB;
