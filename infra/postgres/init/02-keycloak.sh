#!/bin/sh
# Runs once, when the database volume is first created. Safe to run again.
# Keycloak gets its own database and role. Core and Keycloak cannot read each other's data.
set -eu

: "${KEYCLOAK_DB_PASSWORD:?must be set}"

psql -v ON_ERROR_STOP=1 -v password="$KEYCLOAK_DB_PASSWORD" \
  --username "${POSTGRES_USER:-postgres}" --dbname postgres <<'SQL'
SELECT 'CREATE ROLE keycloak LOGIN NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS'
  WHERE NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'keycloak') \gexec
ALTER ROLE keycloak PASSWORD :'password';
SELECT 'CREATE DATABASE keycloak OWNER keycloak'
  WHERE NOT EXISTS (SELECT FROM pg_database WHERE datname = 'keycloak') \gexec
REVOKE ALL ON DATABASE keycloak FROM PUBLIC;
SQL
