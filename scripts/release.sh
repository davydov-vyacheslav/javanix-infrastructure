#!/usr/bin/env bash
# Releases one product of the portal: computes the next version and pushes the one thing that starts its release.
#
#   scripts/release.sh <product> <major|minor|patch> [-y] [-n]
#
#   product   idp | rwx | skills | pinmap | ui-widgets | portal-lib |
#             javanix-common-identity | javanix-common-web | javanix-common-testkit   (see "Products" below to add one)
#   type      major: X+1.0.0   minor: X.Y+1.0   patch (alias: subminor): X.Y.Z+1
#   -n        dry run: print the plan, change nothing
#   -y        do not ask for confirmation
#
# The current version is the highest plain X.Y.Z tag of the product (portal-lib: the `version` in its Chart.yaml);
# a product without a tag starts from 0.0.0. Prereleases (X.Y.Z-rc.1) are never "current" and are made by hand.
# Safety: the product's repository must be clean, on main and equal to origin/main (the release publishes what is on
# origin), and the new tag must not exist anywhere.
#
# Repositories are siblings in one workspace directory (default: the parent of this repository), override with
# WORKSPACE=/path scripts/release.sh ...
set -euo pipefail

# --- Products ------------------------------------------------------------------------------------------------------
# One case branch per product: repo (directory in the workspace), kind (tag | chart), tag prefix or chart file, and
# what the push starts (shown in the plan). To add a product, add a branch here and nothing else.
#   kind tag:   the release is an annotated tag <prefix>X.Y.Z pushed to origin; CI builds from the tag.
#   kind chart: the version lives in a Chart.yaml; the release is a commit that bumps it, pushed to main.
product_config() {
  case "$1" in
    idp)         repo=service-idp;    kind=tag;   prefix='v';             what='image ghcr.io/<owner>/auth-server and the chart ghcr.io/<owner>/charts/auth-server' ;;
    rwx)         repo=service-rwx;    kind=tag;   prefix='v';             what='image ghcr.io/<owner>/rwx (and the chart once DV7 exists)' ;;
    skills)      repo=service-skills; kind=tag;   prefix='v';             what='image ghcr.io/<owner>/skills and the chart ghcr.io/<owner>/charts/skills' ;;
    pinmap)      repo=service-pinmap; kind=tag;   prefix='v';             what='images ghcr.io/<owner>/pinmap and pinmap-tools and the chart ghcr.io/<owner>/charts/pinmap' ;;
    ui-widgets)  repo=ui-widgets;     kind=tag;   prefix='v';             what='npm package @davydov-vyacheslav/widgets on GitHub Packages' ;;
    javanix-common-identity) repo=infrastructure; kind=tag; prefix='javanix-common-identity-v'
                 what='Maven artifact com.javanix.portal:javanix-common-identity on the GitHub Pages repository (publish-java-libs.yml)' ;;
    javanix-common-web)      repo=infrastructure; kind=tag; prefix='javanix-common-web-v'
                 what='Maven artifact com.javanix.portal:javanix-common-web on the GitHub Pages repository (publish-java-libs.yml)' ;;
    javanix-common-testkit)  repo=infrastructure; kind=tag; prefix='javanix-common-testkit-v'
                 what='Maven artifact com.javanix.portal:javanix-common-testkit on the GitHub Pages repository (publish-java-libs.yml)' ;;
    portal-lib)  repo=infrastructure; kind=chart; file='charts/portal-lib/Chart.yaml'
                 what='OCI chart ghcr.io/<owner>/charts/portal-lib (published by portal-lib-publish.yml on the merge)' ;;
    *) return 1 ;;
  esac
}
PRODUCTS="idp rwx skills pinmap ui-widgets portal-lib javanix-common-identity javanix-common-web javanix-common-testkit"

usage() { sed -n '2,/^set -euo/p' "$0" | sed '$d' | sed 's/^# \{0,1\}//'; exit "${1:-2}"; }
die() { echo "error: $*" >&2; exit 1; }

dry=0; yes=0; args=()
for a in "$@"; do
  case "$a" in
    -n|--dry-run) dry=1 ;;
    -y|--yes) yes=1 ;;
    -h|--help) usage 0 ;;
    *) args+=("$a") ;;
  esac
done
[[ ${#args[@]} -eq 2 ]] || usage
product=${args[0]}; type=${args[1]}
[[ "$type" == subminor ]] && type=patch
[[ "$type" == major || "$type" == minor || "$type" == patch ]] || die "type must be major, minor or patch (got '$type')"
product_config "$product" || die "unknown product '$product' (known: $PRODUCTS)"

here="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
workspace=${WORKSPACE:-"$(dirname "$here")"}
dir="$workspace/$repo"
[[ -d "$dir/.git" ]] || die "repository not found: $dir (set WORKSPACE)"
g() { git -C "$dir" "$@"; }

# --- Safety --------------------------------------------------------------------------------------------------------
[[ "$(g branch --show-current)" == main ]] || die "$repo is not on main"
[[ -z "$(g status --porcelain)" ]] || die "$repo has uncommitted changes"
g fetch --quiet origin main --tags
[[ "$(g rev-parse HEAD)" == "$(g rev-parse origin/main)" ]] || die "$repo main differs from origin/main (push or pull first)"

# --- Current and next version --------------------------------------------------------------------------------------
if [[ "$kind" == chart ]]; then
  current=$(sed -n 's/^version: *//p' "$dir/$file" | tr -d '"' | head -1)
  [[ "$current" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]] || die "cannot read a plain X.Y.Z version from $file (got '$current')"
else
  current=$(g tag -l "${prefix}[0-9]*" | sed "s/^${prefix}//" | grep -E '^[0-9]+\.[0-9]+\.[0-9]+$' \
    | sort -t. -k1,1n -k2,2n -k3,3n | tail -1 || true)
  current=${current:-0.0.0}
fi
IFS=. read -r ma mi pa <<<"$current"
case "$type" in
  major) next="$((ma + 1)).0.0" ;;
  minor) next="$ma.$((mi + 1)).0" ;;
  patch) next="$ma.$mi.$((pa + 1))" ;;
esac
tag="${prefix:-}$next"
if [[ "$kind" == tag ]]; then
  [[ -z "$(g tag -l "$tag")" ]] || die "tag $tag already exists locally"
  [[ -z "$(g ls-remote --tags origin "refs/tags/$tag")" ]] || die "tag $tag already exists on origin"
fi

# --- Plan ----------------------------------------------------------------------------------------------------------
echo "product:  $product ($repo)"
echo "version:  $current -> $next ($type)"
if [[ "$kind" == tag ]]; then
  echo "action:   create the annotated tag $tag on $(g rev-parse --short HEAD) ($(g log -1 --format=%s | cut -c1-60)) and push it"
else
  echo "action:   set version: $next in $file, commit 'release(portal-lib): $next' and push main"
fi
echo "starts:   $what"
[[ $dry -eq 1 ]] && { echo "(dry run: nothing changed)"; exit 0; }
if [[ $yes -ne 1 ]]; then
  read -r -p "Proceed? [y/N] " answer
  [[ "$answer" == y || "$answer" == Y ]] || die "aborted"
fi

# --- Release -------------------------------------------------------------------------------------------------------
if [[ "$kind" == tag ]]; then
  g tag -a "$tag" -m "$product $next"
  g push origin "$tag"
else
  # replace only the top-level version line
  sed -i.bak "s/^version: .*/version: $next/" "$dir/$file" && rm -f "$dir/$file.bak"
  g add "$file"
  g commit -q -m "release(portal-lib): $next"
  g push origin main
  echo "reminder: charts that depend on portal-lib (service-idp deploy/chart, service-rwx deploy/chart and the other apps) pin a version in their"
  echo "Chart.yaml; bump the dependency there and run 'helm dependency update' when you want $next."
fi
echo "done: $product $next"
