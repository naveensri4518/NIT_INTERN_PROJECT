-- NEXORA ERP: database bootstrap script (MySQL 8.0+)
-- Run once as a MySQL administrator (for example: mysql -u root -p < 001_create_database.sql).
-- The application user is created separately so that no password is stored in this repository.

CREATE DATABASE IF NOT EXISTS nexora_erp
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

-- Create the application user manually with a strong password, then grant access:
--   CREATE USER 'nexora_app'@'localhost' IDENTIFIED BY '<choose-a-strong-password>';
--   GRANT ALL PRIVILEGES ON nexora_erp.* TO 'nexora_app'@'localhost';
--   FLUSH PRIVILEGES;
