#!/usr/bin/env bash
# Deletes the local cluster together with its data (Postgres volume included).
set -euo pipefail
k3d cluster delete portal
