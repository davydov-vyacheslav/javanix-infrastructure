#!/bin/sh
# The static chart checks of a portal app, run locally: lint, render, validate against the Kubernetes schemas, refuse
# the kinds the platform owns, and run the app's own extra check. It is the local twin of chart-static.yml (the
# reusable workflow that CI uses through app-ci.yml); keep the two in step.
#
# Usage (from the app repository):
#   ../infrastructure/scripts/ci/chart-static.sh [chart dir] [values file] [extra check] [forbidden kinds]
#   defaults: deploy/chart  deploy/chart/ci/values-ci.yaml  deploy/ci/chart-checks.sh  'StatefulSet|CronJob|PersistentVolumeClaim|Secret'
# An app whose chart owns a CronJob or a volume passes its own list, for example 'StatefulSet|Secret'.
# Needs helm; kubeconform from PATH or via docker. The portal-lib dependency is pulled from the OCI repository in
# Chart.yaml (public, no login).
set -eu
chart=${1:-deploy/chart}
values=${2:-deploy/chart/ci/values-ci.yaml}
extra=${3-deploy/ci/chart-checks.sh}
forbidden=${4:-StatefulSet|CronJob|PersistentVolumeClaim|Secret}
kubeconform_image=ghcr.io/yannh/kubeconform:v0.7.0
k8s_version=${K8S_VERSION:-1.34.0}

helm dependency build "$chart"
helm lint "$chart" -f "$values"
rendered=$(helm template app "$chart" -f "$values")

if command -v kubeconform >/dev/null 2>&1; then
  printf '%s\n' "$rendered" | kubeconform -strict -summary -kubernetes-version "$k8s_version" -
else
  printf '%s\n' "$rendered" | docker run --rm -i "$kubeconform_image" -strict -summary -kubernetes-version "$k8s_version" -
fi

if printf '%s\n' "$rendered" | grep -qE "^kind: ($forbidden)\$"; then
  echo "the chart renders one of: $forbidden" >&2
  exit 1
fi

if [ -n "$extra" ]; then
  sh "$extra" "$chart" "$values"
fi
