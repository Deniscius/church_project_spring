-- Run as migration owner on an isolated copy first:
-- psql "$MIGRATION_DATABASE_URL" -v runtime_role=missanye_runtime -v migration_role=neondb_owner -f scripts/configure_runtime_role.sql
-- Both identities must already exist. Supply passwords through your host's secret manager, never this file.
\set ON_ERROR_STOP on
BEGIN;
SELECT set_config('audit.runtime_role', :'runtime_role', false);
SELECT set_config('audit.migration_role', :'migration_role', false);
DO $$
DECLARE runtime_name text=current_setting('audit.runtime_role'); owner_name text=current_setting('audit.migration_role');
BEGIN
 IF runtime_name=owner_name THEN RAISE EXCEPTION 'Runtime and migration roles must differ'; END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname=runtime_name) THEN RAISE EXCEPTION 'Create a dedicated runtime login first'; END IF;
 IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname=owner_name) THEN RAISE EXCEPTION 'Unknown migration owner'; END IF;
 IF EXISTS (SELECT 1 FROM pg_roles WHERE rolname=runtime_name AND (rolsuper OR rolbypassrls OR rolcreaterole OR rolreplication OR rolcreatedb))
    OR pg_has_role(runtime_name,owner_name,'MEMBER') THEN
    RAISE EXCEPTION 'Unsafe runtime role: owner membership, SUPERUSER, BYPASSRLS or CREATEROLE';
 END IF;
END $$;
GRANT CONNECT ON DATABASE :"DBNAME" TO :"runtime_role";
GRANT USAGE ON SCHEMA public TO :"runtime_role";
GRANT SELECT, INSERT, UPDATE, DELETE ON ALL TABLES IN SCHEMA public TO :"runtime_role";
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO :"runtime_role";
REVOKE ALL ON flyway_schema_history FROM :"runtime_role";
REVOKE UPDATE, DELETE, TRUNCATE ON administrative_audit_event FROM :"runtime_role";
-- A later rerun of this provisioning script must preserve append-only planning history.
SELECT 'REVOKE UPDATE, DELETE, TRUNCATE ON liturgy_revision FROM ' || quote_ident(:'runtime_role')
WHERE to_regclass('public.liturgy_revision') IS NOT NULL
\gexec
REVOKE CREATE ON SCHEMA public FROM :"runtime_role";
-- Future migrations must grant any new privileges explicitly. No broad default grants.
COMMIT;
