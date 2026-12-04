#!/usr/bin/env bash
# Guard against silent drift of the security and common code that service-skills, service-pinmap and service-rwx keep
# as copies (see TODO.md, "Shared components"). It takes the shared files from the three backends, normalises the
# application names, and compares every copy with the one in service-skills (the reference).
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

reference=service-skills
others="service-pinmap service-rwx"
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

for name in $files; do
  ref=$(find_file "$reference" "$name")
  if [ -z "$ref" ]; then echo "MISSING  $reference/$name.java" >&2; fail=1; continue; fi
  normalise "$ref" > "$tmp/ref"
  for repo in $others; do
    copy=$(find_file "$repo" "$name")
    if [ -z "$copy" ]; then echo "MISSING  $repo/$name.java" >&2; fail=1; continue; fi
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
          [ "$mode" = verbose ] && echo "ALLOWED  $key ($lines lines)"
        else
          echo "DIFFERS  $key ($lines changed lines, fingerprint $sum${allowed:+, allowed $allowed})"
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
