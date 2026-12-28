#!/bin/sh
set -eu
for owner in merchants catalog orders payments shipping erp notifications; do
    password=$(cat "/keys/$owner")
    psql -v ON_ERROR_STOP=1 --username "$POSTGRES_USER" --dbname postgres <<SQL
CREATE ROLE $owner LOGIN PASSWORD '$password';
CREATE DATABASE $owner OWNER $owner;
REVOKE ALL ON DATABASE $owner FROM PUBLIC;
GRANT CONNECT ON DATABASE $owner TO $owner;
SQL
done
