#!/bin/sh
# Runs once, when the database volume is first created.
# lifepilot_owner runs migrations. lifepilot_app is what core uses at runtime:
# it cannot change the schema and cannot bypass row-level security.
set -eu

: "${LIFEPILOT_OWNER_PASSWORD:?must be set}"
: "${LIFEPILOT_APP_PASSWORD:?must be set}"

psql -v ON_ERROR_STOP=1 \
  -v owner_password="$LIFEPILOT_OWNER_PASSWORD" \
  -v app_password="$LIFEPILOT_APP_PASSWORD" \
  --username "$POSTGRES_USER" --dbname postgres <<'SQL'
CREATE ROLE lifepilot_owner LOGIN PASSWORD :'owner_password'
  NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
CREATE ROLE lifepilot_app LOGIN PASSWORD :'app_password'
  NOSUPERUSER NOCREATEDB NOCREATEROLE NOBYPASSRLS;
CREATE DATABASE lifepilot OWNER lifepilot_owner;
REVOKE ALL ON DATABASE lifepilot FROM PUBLIC;
GRANT CONNECT ON DATABASE lifepilot TO lifepilot_app;
SQL
