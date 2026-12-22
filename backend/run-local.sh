#!/bin/bash
set -eu
cd "$(dirname "$0")"
export DB_URL="${DB_URL:-jdbc:mysql://127.0.0.1:3306/housekeeper?allowPublicKeyRetrieval=true&sslMode=DISABLED}"
export DB_USER="${DB_USER:-root}"
if [[ -z "${DB_PASSWORD:-}" ]]; then
  read -rs -p "Local MySQL password: " DB_PASSWORD
  echo
  export DB_PASSWORD
fi
export SERVER_ADDRESS=127.0.0.1
exec mvn spring-boot:run
