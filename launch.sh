#!/usr/bin/env bash
set -euo pipefail
# Run from the project directory so relative paths resolve correctly.
cd -- "$(dirname -- "$0")"
if ! command -v java >/dev/null; then echo 'Install a JDK 17 or later, then run this script again.'; exit 1; fi
if [[ ! -f data/admissions.mv.db && -z ${GDAS_ADMIN_PASSWORD:-} ]]; then
  read -r -s -p 'Choose the first admin password (12+ characters): ' GDAS_ADMIN_PASSWORD
  echo
  export GDAS_ADMIN_PASSWORD
fi
exec java -jar target/ua-gdas-0.1.0.jar "$@"
