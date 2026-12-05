#!/usr/bin/env bash
# Guard against silent drift of the security and common code that service-skills, service-pinmap and service-rwx keep
# as copies (see TODO.md, "Shared components"). It takes the shared files from the three backends, normalises the
# application names, and compares every copy with the first copy in the order skills, pinmap, rwx (the reference).
# An app that is wired to the shared libraries (its libs.versions.toml names the shared libraries: javanix-common-* until 0.1.1, com.javanix.portal:* after) has deleted its copies:
# that is reported as LIBRARY, not as a missing file, and the next app with a copy becomes the reference.
#
# Differences that are intended are listed in scripts/shared-copies.allow as the SHA-256 of the normalised diff, so a
# changed or new difference fails the check, and a fix that removes a difference leaves a stale entry that is reported.
#
#   scripts/check-shared-copies.sh            check (exit 1 on a new or changed difference)
#   scripts/check-shared-copies.sh -v         also print every difference
#   scripts/check-shared-copies.sh --update   print allow-list lines for the current differences (review, then paste)
#
# Runs from any directory. The repositories must lie side by side with this one (override with PORTAL_ROOT).
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
root=${PORTAL_ROOT:-$(cd "$here/../.." && pwd)}
allow="$here/shared-copies.allow"
mode=check
for arg in "$@"; do
  case "$arg" in
    -v) mode=verbose ;;
    --update) mode=update ;;
    *) echo "usage: $0 [-v|--update]" >&2; exit 2 ;;
  esac
done

repos="service-skills service-pinmap service-rwx"
files="IdpProperties PortalProperties ManagementPortGuard ShortLivedAuthorizationRequestRepository ProblemSecurityHandlers UserPrincipal SecurityConfig IdpUserService LoginSuccessHandler AccountService Problems ProblemAdvice"

# app names (also inside identifiers and package names) become APP
normalise() { sed -E 's/(rwx|skills?|pinmap)/APP/gI' "$1"; }

# the diff without line numbers, so that moving a block does not change the fingerprint
body_diff() {
  { diff -u "$1" "$2" || true; } | grep -E '^[+-]' | grep -vE '^(\+\+\+|---)' || true
}

find_file() { find "$root/$1/backend/src/main" -name "$2.java" 2>/dev/null | head -1; }

tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
fail=0
stale=0

uses_library() { grep -qsE "javanix-common-|com\.javanix\.portal:(identity|web|testkit)" "$root/$1/backend/gradle/libs.versions.toml"; }

for name in $files; do
  # the reference is the first app that still has a copy
  reference=""; ref=""
  for repo in $repos; do
    copy=$(find_file "$repo" "$name")
    if [ -n "$copy" ]; then reference=$repo; ref=$copy; break; fi
  done
  if [ -z "$ref" ]; then
    all_lib=1
    for repo in $repos; do uses_library "$repo" || all_lib=0; done
    if [ "$all_lib" -eq 1 ]; then echo "LIBRARY  $name: every app uses the shared libraries"; else echo "MISSING  $name.java in every app" >&2; fail=1; fi
    continue
  fi
  normalise "$ref" > "$tmp/ref"
  for repo in $repos; do
    [ "$repo" = "$reference" ] && continue
    copy=$(find_file "$repo" "$name")
    if [ -z "$copy" ]; then
      if uses_library "$repo"; then echo "LIBRARY  $repo/$name: moved to the shared libraries"; else echo "MISSING  $repo/$name.java" >&2; fail=1; fi
      continue
    fi
    normalise "$copy" > "$tmp/copy"
    body_diff "$tmp/ref" "$tmp/copy" > "$tmp/diff"
    lines=$(grep -c '' "$tmp/diff" || true)
    key="$name $repo"
    allowed=$(grep -E "^$name[[:space:]]+$repo[[:space:]]" "$allow" 2>/dev/null | awk '{print $3}' | head -1 || true)
    if [ "$lines" -eq 0 ]; then
      [ -n "$allowed" ] && { echo "STALE    $key: identical now, remove its line from shared-copies.allow"; stale=1; }
      continue
    fi
    sum=$(shasum -a 256 "$tmp/diff" | cut -c1-16)
    case "$mode" in
      update) echo "$name $repo $sum   # $lines changed lines vs $reference" ;;
      *)
        if [ "$allowed" = "$sum" ]; then
          [ "$mode" = verbose ] && echo "ALLOWED  $key ($lines lines, vs $reference)"
        else
          echo "DIFFERS  $key ($lines changed lines vs $reference, fingerprint $sum${allowed:+, allowed $allowed})"
          fail=1
        fi
        [ "$mode" = verbose ] && sed 's/^/           /' "$tmp/diff"
        ;;
    esac
  done
done

if [ "$mode" = update ]; then exit 0; fi
if [ "$fail" -ne 0 ]; then
  echo "Shared copies differ. Align the copy, or, if the difference is intended, add its line (see --update) with a reason." >&2
  exit 1
fi
[ "$stale" -ne 0 ] && echo "note: stale allow-list entries above"
echo "Shared copies: no unexpected differences."
