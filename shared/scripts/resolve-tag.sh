#!/usr/bin/env bash
# Splits a release tag of a shared library into the Gradle project and the version.
#
#   shared/scripts/resolve-tag.sh javanix-common-identity-v1.2.3     ->  library=javanix-common-identity
#                                                                        version=1.2.3
#
# Used by the publish workflow (it appends the two lines to $GITHUB_OUTPUT) and by hand. Exits 1 on any other shape, so
# a stray tag publishes nothing.
set -euo pipefail

tag=${1:?usage: resolve-tag.sh <tag>}
if [[ "$tag" =~ ^(javanix-common-[a-z][a-z0-9-]*)-v([0-9]+\.[0-9]+\.[0-9]+)$ ]]; then
  echo "library=${BASH_REMATCH[1]}"
  echo "version=${BASH_REMATCH[2]}"
else
  echo "error: '$tag' is not javanix-common-<name>-vX.Y.Z" >&2
  exit 1
fi
