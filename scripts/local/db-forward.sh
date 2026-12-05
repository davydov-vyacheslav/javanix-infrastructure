#!/usr/bin/env bash
# Local development only: forwards the portal's CNPG database (k3d) to 127.0.0.1:<port> and prints the
# SPRING_DATASOURCE_* exports for bootRun. Leave it running in its own terminal; it reconnects when the
# Postgres pod restarts. Needs the local cluster (up.sh), which creates one database and role per app.
#
# Usage: infrastructure/scripts/local/db-forward.sh <app>      e.g. rwx
#   app is the database name, the role name and the suffix of the role Secret (pg-<app>) in namespace persistence.
#   Overrides: PORTAL_NAMESPACE, DB_SERVICE, DB_SECRET, DB_LOCAL_PORT.
set -euo pipefail

app=${1:?usage: db-forward.sh <app> (database and role name, e.g. rwx)}
NAMESPACE=${PORTAL_NAMESPACE:-persistence}
SERVICE=${DB_SERVICE:-postgres-rw}
SECRET=${DB_SECRET:-pg-$app}
PORT=${DB_LOCAL_PORT:-5432}

if ! user=$(kubectl -n "$NAMESPACE" get secret "$SECRET" -o jsonpath='{.data.username}' | base64 -d) || [ -z "$user" ]; then
  echo "Secret $SECRET not found in namespace $NAMESPACE (context: $(kubectl config current-context))." >&2
  echo "Run scripts/local/up.sh (it creates the database and this Secret) and check that the app is in the databases list." >&2
  exit 1
fi
password=$(kubectl -n "$NAMESPACE" get secret "$SECRET" -o jsonpath='{.data.password}' | base64 -d)

echo "Context: $(kubectl config current-context). Local development database only."
echo "export SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:$PORT/$app"
echo "export SPRING_DATASOURCE_USERNAME=$user"
echo "export SPRING_DATASOURCE_PASSWORD=$password"
echo "Forwarding svc/$SERVICE to 127.0.0.1:$PORT (Ctrl-C stops)."

trap 'exit 0' INT TERM
while true; do
  kubectl -n "$NAMESPACE" port-forward --address 127.0.0.1 "svc/$SERVICE" "$PORT:5432" || true
  echo "Forward dropped, reconnecting in 2 s." >&2
  sleep 2
done
