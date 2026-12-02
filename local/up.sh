#!/usr/bin/env bash
# Brings up (or updates) the local portal: k3d cluster, Argo CD, and everything else through GitOps
# (Sealed Secrets controller, CloudNativePG, shared Postgres, auth server are Argo Applications from gitops/).
# Idempotent: safe to run again after code changes (re-publishes the snapshot, rebuilds the image, restarts the app).
#
# What this script itself creates, outside GitOps: the cluster, a local in-cluster git server (it serves a snapshot of the
# working tree, so uncommitted work can be tested before it is pushed to GitHub; see sync.sh), Argo CD, the root Application, and the local Secrets.
#
# GitHub OAuth App credentials (callback http://localhost:9000/login/oauth2/code/github) go in local/.env:
#   GITHUB_CLIENT_ID=...   GITHUB_CLIENT_SECRET=...
# Without them a placeholder is used: everything starts, only the GitHub login hop cannot complete.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
CLUSTER=portal
ARGOCD_CHART_VERSION=10.20.2

for tool in docker k3d kubectl helm openssl git; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 1; }
done

if [[ -f "$ROOT/local/.env" ]]; then
  set -a; source "$ROOT/local/.env"; set +a
fi

# --- snapshot repository (must exist before the cluster mounts it) -----------------------------------------------
mkdir -p "$ROOT/local/.snapshot"
"$ROOT/local/sync.sh"

# --- cluster -----------------------------------------------------------------------------------------------------
if k3d cluster list "$CLUSTER" >/dev/null 2>&1; then
  docker inspect "k3d-$CLUSTER-server-0" --format '{{range .Mounts}}{{.Destination}} {{end}}' | grep -q '/gitsnap' || {
    echo "cluster '$CLUSTER' predates the GitOps setup (no /gitsnap mount): run local/down.sh and then this script again" >&2
    exit 1
  }
else
  config=$(mktemp)
  sed "s|__SNAPSHOT_DIR__|$ROOT/local/.snapshot|" "$ROOT/local/k3d-config.yaml" > "$config"
  k3d cluster create --config "$config"
  rm -f "$config"
fi
kubectl config use-context "k3d-$CLUSTER" >/dev/null

# --- namespaces and secrets (not in git; Sealed Secrets will carry these in production) ---------------------------
apply() { kubectl apply -f - >/dev/null; }
kubectl create namespace portal --dry-run=client -o yaml | apply
kubectl create namespace idp --dry-run=client -o yaml | apply
# idp gets its db-access label from its Argo Application (managedNamespaceMetadata); rwx has no Application yet (RWX task
# A3), and its database secret has to exist first, so the namespace is created and labelled here.
kubectl create namespace rwx --dry-run=client -o yaml | apply
kubectl label namespace rwx portal.dev/db-access=true --overwrite >/dev/null

# The same generated password goes to the role secret (namespace portal, read by CloudNativePG) and to the
# application's own secret (its namespace). Kept across runs.
ensure_db_secret() { # <role> <role secret in portal> <app namespace> <app secret>
  local role=$1 pg_secret=$2 app_ns=$3 app_secret=$4 password
  password=$(kubectl -n portal get secret "$pg_secret" -o jsonpath='{.data.password}' 2>/dev/null | base64 -d || true)
  [[ -n "$password" ]] || password=$(openssl rand -hex 24)
  kubectl -n portal create secret generic "$pg_secret" --type=kubernetes.io/basic-auth \
    --from-literal=username="$role" --from-literal=password="$password" --dry-run=client -o yaml | apply
  kubectl -n portal label secret "$pg_secret" cnpg.io/reload=true --overwrite >/dev/null
  kubectl -n "$app_ns" create secret generic "$app_secret" \
    --from-literal=username="$role" --from-literal=password="$password" --dry-run=client -o yaml | apply
}
ensure_db_secret idp pg-idp idp auth-server-db
ensure_db_secret rwx pg-rwx rwx rwx-db

kubectl -n idp create secret generic auth-server-github \
  --from-literal=client-id="${GITHUB_CLIENT_ID:-placeholder-id}" \
  --from-literal=client-secret="${GITHUB_CLIENT_SECRET:-placeholder-secret}" --dry-run=client -o yaml | apply
kubectl -n idp create secret generic auth-server-clients \
  --from-literal=m2m='{noop}m2m-secret' --dry-run=client -o yaml | apply

# --- local git server for Argo CD ------------------------------------------------------------------------------------
kubectl apply -f "$ROOT/local/git-server.yaml" >/dev/null
kubectl -n gitops rollout status deploy/git-server --timeout=180s

# --- Argo CD -------------------------------------------------------------------------------------------------------------
helm repo add argo https://argoproj.github.io/argo-helm >/dev/null 2>&1 || true
helm upgrade --install argocd argo/argo-cd --version "$ARGOCD_CHART_VERSION" \
  --namespace argocd --create-namespace -f "$ROOT/local/argocd-values.yaml" --wait --timeout 5m

# --- auth server image ---------------------------------------------------------------------------------------------------
docker build -t localhost:5001/auth-server:dev "$ROOT/authServer"
docker push localhost:5001/auth-server:dev
# the tag is mutable (gitops/envs/local), so a rerun has to restart the pod to pick up the new image
kubectl -n idp rollout restart deploy/auth-server >/dev/null 2>&1 || true

# --- GitOps -----------------------------------------------------------------------------------------------------------------
kubectl apply -f "$ROOT/local/root-app.yaml" >/dev/null
"$ROOT/local/sync.sh"

echo "waiting for the Applications (sealed-secrets, cnpg, postgres, auth-server) ..."
for app in sealed-secrets cnpg postgres auth-server; do
  for _ in $(seq 1 180); do kubectl -n argocd get application "$app" >/dev/null 2>&1 && break; sleep 2; done
  # an Application without resources is briefly "Healthy" before its first sync, so wait for the sync first
  kubectl -n argocd wait --for=jsonpath='{.status.operationState.phase}'=Succeeded "application/$app" --timeout=600s
  kubectl -n argocd wait --for=jsonpath='{.status.health.status}'=Healthy "application/$app" --timeout=600s
done
kubectl -n idp rollout status deploy/auth-server --timeout=300s

echo
echo "auth server: http://localhost:9000/.well-known/openid-configuration"
echo "token test:  curl -u m2m:m2m-secret -d grant_type=client_credentials -d scope=api http://localhost:9000/oauth2/token"
echo "Argo CD UI:  http://argocd.localhost:9000   user admin, password:"
echo "  kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | base64 -d"
echo "After editing gitops/, charts/ or authServer/chart: local/sync.sh (Argo CD applies it)."
