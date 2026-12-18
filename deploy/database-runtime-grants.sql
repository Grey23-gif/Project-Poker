\set ON_ERROR_STOP on
-- Run after migration as the schema owner, after provisioning NOLOGIN groups.
-- Login/password provisioning belongs to Secret Manager/provider console, never this file.
DO $$ BEGIN
 IF NOT EXISTS(SELECT 1 FROM pg_roles WHERE rolname='pj_runtime') THEN CREATE ROLE pj_runtime NOLOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOINHERIT; END IF;
END $$;
REVOKE CREATE ON SCHEMA public FROM PUBLIC;
GRANT USAGE ON SCHEMA public TO pj_runtime;
GRANT SELECT,INSERT,UPDATE,DELETE ON ALL TABLES IN SCHEMA public TO pj_runtime;
GRANT USAGE,SELECT ON ALL SEQUENCES IN SCHEMA public TO pj_runtime;
REVOKE ALL ON flyway_schema_history FROM pj_runtime;
-- Ledger mutation is only via INSERT; immutable SQL triggers remain a second defence.
REVOKE UPDATE,DELETE ON inventory_transactions,point_transactions,audit_logs FROM pj_runtime;
-- Execute these defaults AS the migration/schema owner, then GRANT pj_runtime to the runtime login.
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT SELECT,INSERT,UPDATE,DELETE ON TABLES TO pj_runtime;
ALTER DEFAULT PRIVILEGES IN SCHEMA public GRANT USAGE,SELECT ON SEQUENCES TO pj_runtime;
-- Re-run explicit ledger/Flyway REVOKEs after every migration.
