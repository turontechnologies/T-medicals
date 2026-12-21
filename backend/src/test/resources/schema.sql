-- Flyway is off in tests and Hibernate creates the tables, so add what isn't an entity.
-- Keep in step with src/main/resources/db/migration.
CREATE SEQUENCE IF NOT EXISTS seq_hospital START WITH 1;
CREATE SEQUENCE IF NOT EXISTS seq_super_admin START WITH 1;
CREATE SEQUENCE IF NOT EXISTS seq_audit START WITH 1;
CREATE SEQUENCE IF NOT EXISTS seq_email START WITH 1;
CREATE TABLE IF NOT EXISTS id_counter (name NVARCHAR(60) PRIMARY KEY, seq_value BIGINT NOT NULL);
CREATE SEQUENCE IF NOT EXISTS seq_bill START WITH 1;
CREATE SEQUENCE IF NOT EXISTS seq_transaction START WITH 1;
CREATE SEQUENCE IF NOT EXISTS seq_consultation START WITH 1;
CREATE SEQUENCE IF NOT EXISTS seq_drug START WITH 1;
CREATE SEQUENCE IF NOT EXISTS seq_pharmacy_task START WITH 1;
