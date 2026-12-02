#!/usr/bin/env bash
# Publishes the working tree (tracked and untracked files that are not git-ignored, committed or not) as a commit
# on `main` of a separate snapshot repository (local/.snapshot/portal.git), which the in-cluster git server serves
# to Argo CD. The real repository and its history are not touched. Run it after editing anything under gitops/,
# charts/ or authServer/chart; up.sh runs it too.
set -euo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
SNAP="$ROOT/local/.snapshot/portal.git"

[[ -d "$SNAP" ]] || git init -q --bare -b main "$SNAP"
export GIT_DIR="$SNAP" GIT_WORK_TREE="$ROOT" GIT_INDEX_FILE="$SNAP/snapshot-index"
export GIT_AUTHOR_NAME=local GIT_AUTHOR_EMAIL=local@localhost GIT_COMMITTER_NAME=local GIT_COMMITTER_EMAIL=local@localhost

git add -A
tree=$(git write-tree)
parent=$(git rev-parse -q --verify refs/heads/main || true)
if [[ -n "$parent" && "$(git rev-parse "$parent^{tree}")" == "$tree" ]]; then
  echo "snapshot unchanged ($(git rev-parse --short "$parent"))"
else
  commit=$(git commit-tree "$tree" ${parent:+-p "$parent"} -m "snapshot $(date -u +%FT%TZ)")
  git update-ref refs/heads/main "$commit"
  echo "snapshot $(git rev-parse --short "$commit")"
  # make Argo CD notice now instead of at its next poll
  if kubectl get crd applications.argoproj.io >/dev/null 2>&1; then
    kubectl -n argocd annotate application --all argocd.argoproj.io/refresh=hard --overwrite >/dev/null || true
  fi
fi
