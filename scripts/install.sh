#!/usr/bin/env bash
# Installs or upgrades the whole platform in the cluster the current kubectl context points at, with plain Helm:
# Sealed Secrets, CloudNativePG, the shared Postgres, the auth server. Idempotent (`helm upgrade --install`).
# Used by local/up.sh and, later, by ansible or CI for production.
#
# Usage: scripts/install.sh <env>      env selects envs/<env>/*.yaml (local today; prod is not written yet)
#
# Prerequisites it does NOT create: the Secrets the charts reference (role secrets pg-<app> in namespace portal,
# the apps' own Secrets). Locally local/up.sh creates them; in production they are Sealed Secrets applied before this.
# Order matters and is the script's order: operators, then the database, then the apps that use it.
set -euo pipefail

env=${1:?usage: scripts/install.sh <env> (envs/<env> must exist)}
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
[[ -d "$ROOT/envs/$env" ]] || { echo "no such environment: envs/$env" >&2; exit 1; }

SEALED_SECRETS_VERSION=2.22.0
CNPG_VERSION=0.29.2

for tool in kubectl helm; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 1; }
done
echo "context: $(kubectl config current-context), environment: $env"

helm repo add sealed-secrets https://bitnami.github.io/sealed-secrets >/dev/null 2>&1 || true
helm repo add cnpg https://cloudnative-pg.github.io/charts >/dev/null 2>&1 || true
helm repo update sealed-secrets cnpg >/dev/null

# --- operators ----------------------------------------------------------------------------------------------------
helm upgrade --install sealed-secrets sealed-secrets/sealed-secrets --version "$SEALED_SECRETS_VERSION" \
  --namespace kube-system --set fullnameOverride=sealed-secrets-controller --wait --timeout 5m   # the name kubeseal looks for
helm upgrade --install cnpg cnpg/cloudnative-pg --version "$CNPG_VERSION" \
  --namespace cnpg-system --create-namespace --wait --timeout 5m

# --- the shared database ------------------------------------------------------------------------------------------
helm upgrade --install postgres "$ROOT/charts/postgres" --namespace portal --create-namespace \
  -f "$ROOT/envs/$env/postgres.yaml" --wait --timeout 5m
# helm does not know when a CNPG Cluster or Database is usable, so wait for them here
kubectl -n portal wait --for=condition=Ready cluster.postgresql.cnpg.io --all --timeout=600s
if kubectl -n portal get databases.postgresql.cnpg.io -o name 2>/dev/null | grep -q .; then
  kubectl -n portal wait --for=jsonpath='{.status.applied}'=true databases.postgresql.cnpg.io --all --timeout=300s
fi

# --- applications -------------------------------------------------------------------------------------------------
# The namespace carries the label that lets it through the Postgres NetworkPolicy. Namespaces are created here
# rather than by Helm so the label and the app's Secrets can exist before the first release.
kubectl create namespace idp --dry-run=client -o yaml | kubectl apply -f - >/dev/null
kubectl label namespace idp portal.dev/db-access=true --overwrite >/dev/null
helm dependency build "$ROOT/authServer/chart" >/dev/null
helm upgrade --install auth-server "$ROOT/authServer/chart" --namespace idp \
  -f "$ROOT/envs/$env/auth-server.yaml" --wait --timeout 5m
