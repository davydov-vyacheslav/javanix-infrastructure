#!/usr/bin/env bash
# Rebuilds one image, pushes it to the k3d registry and rolls it out. Works from any directory.
#   local/redeploy.sh rwx|skills|pinmap|auth-server [--with-tools] [extra helm args...]
#   local/redeploy.sh <path to a service repo> ...
# A service name is resolved to the sibling repo ../service-<name>. Convention of a service repo:
# deploy/Dockerfile (context = repo root), deploy/chart, deploy/local/values-local.yaml; image, release and
# namespace are named after the service (service-rwx -> rwx). The auth server lives in this repo: authServer/
# (Dockerfile and chart), envs/local/auth-server.yaml, release auth-server in namespace idp.
# --with-tools also builds and pushes the service's deploy/tools image (pinmap-tools), which changes rarely.
# Every build gets its own tag: with a fixed tag (dev) the Deployment spec does not change, helm sees
# nothing to do and the running pod keeps the old image.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TARGET=${1:?usage: redeploy.sh rwx|skills|pinmap|auth-server|<service repo dir> [--with-tools] [extra helm args...]}
shift
WITH_TOOLS=
if [[ "${1:-}" == "--with-tools" ]]; then WITH_TOOLS=1; shift; fi
TAG=dev-$(date +%Y%m%d%H%M%S)

# read:packages token for the widgets package (docs/dev-notes.md of a service); an exported one wins
if [[ -z "${NODE_AUTH_TOKEN:-}" ]]; then
  NODE_AUTH_TOKEN=$(security find-generic-password -a "$USER" -s npm-github-read -w 2>/dev/null || true)
fi
export NODE_AUTH_TOKEN

if [[ "$TARGET" == "auth-server" ]]; then
  helm dependency build "$ROOT/authServer/chart" >/dev/null
  docker build -t "localhost:5001/auth-server:$TAG" "$ROOT/authServer"
  docker push "localhost:5001/auth-server:$TAG"
  helm upgrade --install auth-server "$ROOT/authServer/chart" -n idp \
    -f "$ROOT/envs/local/auth-server.yaml" --set image.tag="$TAG" --wait --timeout 5m "$@"
  echo "deployed auth-server:$TAG"
  exit 0
fi

if [[ -d "$TARGET" ]]; then SERVICE_DIR=$(cd "$TARGET" && pwd); else SERVICE_DIR="$ROOT/../service-$TARGET"; fi
[[ -d "$SERVICE_DIR" ]] || { echo "no such service: $TARGET" >&2; exit 1; }
SERVICE_DIR=$(cd "$SERVICE_DIR" && pwd)
NAME=$(basename "$SERVICE_DIR"); NAME=${NAME#service-}

for f in deploy/Dockerfile deploy/chart deploy/local/values-local.yaml; do
  [[ -e "$SERVICE_DIR/$f" ]] || { echo "missing $SERVICE_DIR/$f" >&2; exit 1; }
done

if [[ -n "$WITH_TOOLS" ]]; then
  [[ -f "$SERVICE_DIR/deploy/tools/Dockerfile" ]] || { echo "$NAME has no deploy/tools/Dockerfile" >&2; exit 1; }
  docker build -t "localhost:5001/$NAME-tools:dev" "$SERVICE_DIR/deploy/tools"
  docker push "localhost:5001/$NAME-tools:dev"
fi

docker build -f "$SERVICE_DIR/deploy/Dockerfile" --secret id=npm_token,env=NODE_AUTH_TOKEN \
  -t "localhost:5001/$NAME:$TAG" "$SERVICE_DIR"
docker push "localhost:5001/$NAME:$TAG"
helm upgrade --install "$NAME" "$SERVICE_DIR/deploy/chart" -n "$NAME" \
  -f "$SERVICE_DIR/deploy/local/values-local.yaml" --set image.tag="$TAG" --wait "$@"
echo "deployed $NAME:$TAG"
