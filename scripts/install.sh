#!/usr/bin/env bash
# Installs or upgrades the whole platform in the cluster the current kubectl context points at, with plain Helm:
# Sealed Secrets, CloudNativePG, the shared Postgres, monitoring. Idempotent (`helm upgrade --install`).
# Used by scripts/local/up.sh and, later, by ansible or CI for production.
#
# Usage: scripts/install.sh <env>      env selects envs/<env>/*.yaml (local today; prod is not written yet)
#
# Prerequisites it does NOT create: the Secrets the charts reference (role secrets pg-<app> in namespace persistence,
# the apps' own Secrets). Locally scripts/local/up.sh creates them; in production they are Sealed Secrets applied before this.
# The apps (the identity provider service-idp, rwx, skills, pinmap) are deployed from their own repositories, each with its
# own chart: locally by scripts/local/redeploy.sh, in production from the published OCI charts. This script only prepares what
# they need from the platform. Order matters and is the script's order: operators, then the database, then monitoring.
set -euo pipefail

env=${1:?usage: scripts/install.sh <env> (envs/<env> must exist)}
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
[[ -d "$ROOT/envs/$env" ]] || { echo "no such environment: envs/$env" >&2; exit 1; }

SEALED_SECRETS_VERSION=2.22.0
CNPG_VERSION=0.29.2
VICTORIA_METRICS_VERSION=0.52.0
VICTORIA_LOGS_VERSION=0.13.14
ALLOY_VERSION=1.16.0
GRAFANA_VERSION=10.5.15

for tool in kubectl helm; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 1; }
done
echo "context: $(kubectl config current-context), environment: $env"

helm repo add sealed-secrets https://bitnami.github.io/sealed-secrets >/dev/null 2>&1 || true
helm repo add cnpg https://cloudnative-pg.github.io/charts >/dev/null 2>&1 || true
helm repo add vm https://victoriametrics.github.io/helm-charts/ >/dev/null 2>&1 || true
helm repo add grafana https://grafana.github.io/helm-charts >/dev/null 2>&1 || true
helm repo update sealed-secrets cnpg vm grafana >/dev/null

# --- operators ----------------------------------------------------------------------------------------------------
helm upgrade --install sealed-secrets sealed-secrets/sealed-secrets --version "$SEALED_SECRETS_VERSION" \
  --namespace kube-system --set fullnameOverride=sealed-secrets-controller --wait --timeout 5m   # the name kubeseal looks for
helm upgrade --install cnpg cnpg/cloudnative-pg --version "$CNPG_VERSION" \
  --namespace cnpg-system --create-namespace --wait --timeout 5m

# --- the shared database ------------------------------------------------------------------------------------------
helm upgrade --install postgres "$ROOT/charts/postgres" --namespace persistence --create-namespace \
  -f "$ROOT/envs/$env/postgres.yaml" --wait --timeout 5m
# helm does not know when a CNPG Cluster or Database is usable, so wait for them here
kubectl -n persistence wait --for=condition=Ready cluster.postgresql.cnpg.io --all --timeout=600s
if kubectl -n persistence get databases.postgresql.cnpg.io -o name 2>/dev/null | grep -q .; then
  kubectl -n persistence wait --for=jsonpath='{.status.applied}'=true databases.postgresql.cnpg.io --all --timeout=300s
fi

# --- monitoring (optional: installed when the env has the files; docs/runbooks/observability-stack.md) --------------
# The namespace is labelled so apps' networkPolicy.monitoringNamespaceLabels (kubernetes.io/metadata.name) matches it.
if [[ -f "$ROOT/envs/$env/victoria-metrics.yaml" ]]; then
  helm upgrade --install victoria-metrics vm/victoria-metrics-single --version "$VICTORIA_METRICS_VERSION" \
    --namespace monitoring --create-namespace -f "$ROOT/envs/$env/victoria-metrics.yaml" --wait --timeout 5m
  helm upgrade --install victoria-logs vm/victoria-logs-single --version "$VICTORIA_LOGS_VERSION" \
    --namespace monitoring -f "$ROOT/envs/$env/victoria-logs.yaml" --wait --timeout 5m
  helm upgrade --install alloy grafana/alloy --version "$ALLOY_VERSION" \
    --namespace monitoring -f "$ROOT/envs/$env/alloy.yaml" --wait --timeout 5m
  if [[ -f "$ROOT/envs/$env/grafana.yaml" ]]; then
    # own dashboards are real JSON files, passed as values
    dash=()
    for f in "$ROOT/envs/$env"/dashboards/*.json; do
      [[ -f "$f" ]] && dash+=(--set-file "dashboards.portal.$(basename "$f" .json).json=$f")
    done
    helm upgrade --install grafana grafana/grafana --version "$GRAFANA_VERSION" \
      --namespace monitoring -f "$ROOT/envs/$env/grafana.yaml" ${dash[@]+"${dash[@]}"} --wait --timeout 5m
  fi
fi

# --- application namespaces ---------------------------------------------------------------------------------------
# The identity provider (service-idp) is not installed here: its chart comes from its own repository. Its namespace
# carries the label that lets it through the Postgres NetworkPolicy; it is created here rather than by Helm so the
# label and the app's Secrets can exist before the first release.
kubectl create namespace idp --dry-run=client -o yaml | kubectl apply -f - >/dev/null
kubectl label namespace idp portal.dev/db-access=true --overwrite >/dev/null
