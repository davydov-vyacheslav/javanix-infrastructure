# Shared copies check

service-skills, service-pinmap and service-rwx keep copies of the same security and common code (identity, OIDC login, problem
responses; see `TODO.md`, "Shared components"). Until it is extracted into a library, `scripts/check-shared-copies.sh` guards
against silent drift.

```bash
scripts/check-shared-copies.sh            # exit 1 on a new or changed difference
scripts/check-shared-copies.sh -v         # also print every difference
scripts/check-shared-copies.sh --update   # print allow-list lines for the current differences
```

It runs from any directory; the repositories must lie side by side with this one (set `PORTAL_ROOT` otherwise).

What it does: takes 12 files (`IdpProperties`, `PortalProperties`, `ManagementPortGuard`, `ShortLivedAuthorizationRequestRepository`,
`ProblemSecurityHandlers`, `UserPrincipal`, `SecurityConfig`, `IdpUserService`, `LoginSuccessHandler`, `AccountService`, `Problems`,
`ProblemAdvice`) from the three backends, replaces the app names (`rwx`, `skills`, `skill`, `pinmap`, also inside identifiers and
packages) by `APP`, and compares the pinmap and rwx copies with the skills one (the reference).

Intended differences are listed in `scripts/shared-copies.allow` as `<File> <repo> <fingerprint>   # reason`; the fingerprint is
the SHA-256 of the normalised diff without line numbers, so any change of an accepted difference fails the check again.

When it fails:
1. Run it with `-v` and read the diff.
2. A fix or a change that belongs in all copies: make it in all three repositories in the same step (that is the rule while they are copies).
3. A difference that is specific to one app: run `--update`, add the printed line to the allow-list with the reason.
4. A `STALE` note means a difference disappeared: remove its line.

It is not wired into CI yet (it needs the three repositories checked out); run it before pushing a change to a shared file.

## After an app is wired to the libraries

An app whose `backend/gradle/libs.versions.toml` names the shared libraries (`com.javanix.portal:identity`, `-web`, `-testkit`, or the old `javanix-common-*`) has deleted its copies: the script reports them as `LIBRARY` and takes the first app that still has a copy as the reference (order skills, pinmap, rwx). Allow-list lines are keyed by the file and the repo and fingerprint the diff against the current reference, so they are regenerated with `--update` (after reading the diff with `-v`) when the reference changes. The check ends when every app is wired.

