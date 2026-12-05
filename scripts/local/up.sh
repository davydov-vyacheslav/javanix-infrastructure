#!/usr/bin/env bash
# Brings up (or updates) the local portal: k3d cluster, the local Secrets, the platform itself through scripts/install.sh
# (plain Helm: Sealed Secrets, CloudNativePG, shared Postgres, monitoring) and the identity provider, which lives in the
# sibling repository ../service-idp (image built from it, chart deployed by scripts/local/redeploy.sh idp).
# Idempotent: safe to run again after code changes (upgrades the releases, rebuilds and rolls out the identity provider).
#
# What this script creates itself: the cluster, the app namespaces and the local Secrets (production: Sealed Secrets).
# The other apps (rwx, skills, pinmap) are deployed from their own repositories with scripts/local/redeploy.sh <app>.
#
# GitHub OAuth App credentials (callback http://localhost:9000/login/oauth2/code/github) go in scripts/local/.env:
#   GITHUB_CLIENT_ID=...   GITHUB_CLIENT_SECRET=...
# Without them a placeholder is used: everything starts, only the GitHub login hop cannot complete.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
CLUSTER=portal

for tool in docker k3d kubectl helm openssl; do
  command -v "$tool" >/dev/null || { echo "missing tool: $tool" >&2; exit 1; }
done
[[ -d "$ROOT/../service-idp" ]] || { echo "missing ../service-idp (clone https://github.com/javanix-portal/service-idp next to this repository)" >&2; exit 1; }

if [[ -f "$ROOT/scripts/local/.env" ]]; then
  set -a; source "$ROOT/scripts/local/.env"; set +a
fi

# --- cluster -----------------------------------------------------------------------------------------------------
if ! k3d cluster list "$CLUSTER" >/dev/null 2>&1; then
  k3d cluster create --config "$ROOT/scripts/local/k3d-config.yaml"
fi
kubectl config use-context "k3d-$CLUSTER" >/dev/null

# --- namespaces and secrets (not in git; Sealed Secrets will carry these in production) ---------------------------
apply() { kubectl apply -f - >/dev/null; }
kubectl create namespace persistence --dry-run=client -o yaml | apply
kubectl create namespace idp --dry-run=client -o yaml | apply
# Namespaces must exist (and carry the db-access label that lets them through the Postgres NetworkPolicy) before their
# Secrets. install.sh labels idp itself; rwx is deployed from its own repo, so it is created and labelled here.
kubectl create namespace rwx --dry-run=client -o yaml | apply
kubectl label namespace rwx portal.dev/db-access=true portal.dev/idp-client=true --overwrite >/dev/null
# Skill Tree (service-skills): same, namespace skills.
kubectl create namespace skills --dry-run=client -o yaml | apply
kubectl label namespace skills portal.dev/db-access=true portal.dev/idp-client=true --overwrite >/dev/null
# Pin-map (service-pinmap): same, namespace pinmap.
kubectl create namespace pinmap --dry-run=client -o yaml | apply
kubectl label namespace pinmap portal.dev/db-access=true portal.dev/idp-client=true --overwrite >/dev/null

# The same generated password goes to the role secret (namespace persistence, read by CloudNativePG) and to the
# application's own secret (its namespace). Kept across runs.
ensure_db_secret() { # <role> <role secret in persistence> <app namespace> <app secret>
  local role=$1 pg_secret=$2 app_ns=$3 app_secret=$4 password
  password=$(kubectl -n persistence get secret "$pg_secret" -o jsonpath='{.data.password}' 2>/dev/null | base64 -d || true)
  [[ -n "$password" ]] || password=$(openssl rand -hex 24)
  kubectl -n persistence create secret generic "$pg_secret" --type=kubernetes.io/basic-auth \
    --from-literal=username="$role" --from-literal=password="$password" --dry-run=client -o yaml | apply
  kubectl -n persistence label secret "$pg_secret" cnpg.io/reload=true --overwrite >/dev/null
  kubectl -n "$app_ns" create secret generic "$app_secret" \
    --from-literal=username="$role" --from-literal=password="$password" --dry-run=client -o yaml | apply
}
ensure_db_secret idp pg-idp idp auth-server-db
ensure_db_secret rwx pg-rwx rwx rwx-db
ensure_db_secret skills pg-skills skills skills-db
ensure_db_secret pinmap pg-pinmap pinmap pinmap-db

kubectl -n idp create secret generic auth-server-github \
  --from-literal=client-id="${GITHUB_CLIENT_ID:-placeholder-id}" \
  --from-literal=client-secret="${GITHUB_CLIENT_SECRET:-placeholder-secret}" --dry-run=client -o yaml | apply
# RWX's OIDC client secret: generated once and kept across runs. The IdP gets it as {noop} (local only), RWX gets the
# plain value as its own Secret rwx-oidc (key client-secret). To read it for a bootRun on the host:
#   kubectl -n rwx get secret rwx-oidc -o jsonpath='{.data.client-secret}' | base64 -d
rwx_secret=$(kubectl -n rwx get secret rwx-oidc -o jsonpath='{.data.client-secret}' 2>/dev/null | base64 -d || true)
[[ -n "$rwx_secret" ]] || rwx_secret=$(openssl rand -hex 24)
kubectl -n rwx create secret generic rwx-oidc \
  --from-literal=client-secret="$rwx_secret" --dry-run=client -o yaml | apply
# Skill Tree's OIDC client secret, same scheme (read for a bootRun on the host:
#   kubectl -n skills get secret skills-oidc -o jsonpath='{.data.client-secret}' | base64 -d )
skill_secret=$(kubectl -n skills get secret skills-oidc -o jsonpath='{.data.client-secret}' 2>/dev/null | base64 -d || true)
[[ -n "$skill_secret" ]] || skill_secret=$(openssl rand -hex 24)
kubectl -n skills create secret generic skills-oidc \
  --from-literal=client-secret="$skill_secret" --dry-run=client -o yaml | apply
# Pin-map's OIDC client secret, same scheme (read for a bootRun on the host:
#   kubectl -n pinmap get secret pinmap-oidc -o jsonpath='{.data.client-secret}' | base64 -d )
pinmap_secret=$(kubectl -n pinmap get secret pinmap-oidc -o jsonpath='{.data.client-secret}' 2>/dev/null | base64 -d || true)
[[ -n "$pinmap_secret" ]] || pinmap_secret=$(openssl rand -hex 24)
kubectl -n pinmap create secret generic pinmap-oidc \
  --from-literal=client-secret="$pinmap_secret" --dry-run=client -o yaml | apply
kubectl -n idp create secret generic auth-server-clients \
  --from-literal=m2m='{noop}m2m-secret' --from-literal=rwx="{noop}$rwx_secret" \
  --from-literal=skills="{noop}$skill_secret" --from-literal=pinmap="{noop}$pinmap_secret" --dry-run=client -o yaml | apply

# --- the apps.json of the app switcher (http://apps.localhost:9000/apps.json) ---------------------------------------------
kubectl apply -f "$ROOT/envs/local/apps-json.yaml" >/dev/null
kubectl -n portal-apps create configmap apps-icons --from-file="$ROOT/envs/local/apps-icons" --dry-run=client -o yaml | apply
kubectl -n portal-apps rollout restart deploy/apps-json >/dev/null

# --- the platform -------------------------------------------------------------------------------------------------------
"$ROOT/scripts/install.sh" local

# --- the identity provider (its own repository: image, chart and local values) ------------------------------------------
"$ROOT/scripts/local/redeploy.sh" idp

echo
echo "auth server: http://localhost:9000/.well-known/openid-configuration"
echo "token test:  curl -u m2m:m2m-secret -d grant_type=client_credentials -d scope=api http://localhost:9000/oauth2/token"
echo "After editing charts/ or envs/: run this script again (or scripts/install.sh local)."
echo "Rebuild and roll out one image: scripts/local/redeploy.sh idp|rwx|skills|pinmap."
