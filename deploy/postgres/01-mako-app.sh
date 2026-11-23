#!/bin/sh
set -e

psql -v ON_ERROR_STOP=1 -v app_password="$MAKO_DB_PASSWORD" -v app_db="$POSTGRES_DB" \
    --username "$POSTGRES_USER" --dbname "$POSTGRES_DB" <<'SQL'
CREATE ROLE mako_app LOGIN PASSWORD :'app_password' NOSUPERUSER NOCREATEDB NOCREATEROLE;
ALTER DATABASE :"app_db" OWNER TO mako_app;
SQL
