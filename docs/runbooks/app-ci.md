# The reusable app CI (`app-ci.yml`)

One workflow, `.github/workflows/app-ci.yml` of this repository, is the CI of every portal app (skills, pinmap, rwx and the
next ones). The app's own `ci.yml` is a caller of about 30 lines: the triggers, the concurrency group and one `uses:` with
the app's inputs. The shared scripts live in `scripts/ci/` here. Decided 2026-12-04, see "Shared components" in
[TODO.md](../../TODO.md).

## What it runs

| Job | Does | Skipped when |
|---|---|---|
| `backend` | `./gradlew test` in `backend-dir` (Testcontainers), uploads the test reports on failure | `backend-dir` is empty |
| `frontend` | `npm ci` (with the job's own token for the widgets package), lint, typecheck, test, build | `frontend-dir` is empty, or a pull request from a fork |
| `openapi` | Redocly lint of `openapi-spec` with `openapi-config` | `openapi-spec` is empty |
| `image` | tag-is-on-main check, `version-test.sh`, `version.sh`, docker build (BuildKit secret `npm_token`), the smoke test on the built image, push of the same image by tag and sha | a pull request from a fork; failed `needs` |
| `tools-image` | shellcheck and the test script of the ops scripts, build and push of `<app>-tools` | `tools-dir` is empty |
| `changes` | path filter: did something the chart renders or ships change | on a tag |
| `static` | the reusable `chart-static.yml` (helm lint, template, kubeconform, forbidden kinds, the app's `chart-checks.sh`) | nothing relevant changed (tags always run it) |
| `release` | on a tag `vX.Y.Z`: `helm package` and push of `oci://ghcr.io/<owner>/charts/<app>:X.Y.Z` | not a tag, `publish-chart: false`, or a failed `needs` |

Images are pushed on `main` (`edge`, `sha-<7>`) and on tags (`X.Y.Z`, `X.Y`), never `latest`, never from a pull request.
The pushed image is the smoke-tested one, retagged and pushed, not rebuilt.

## Inputs

| Input | Default | Meaning |
|---|---|---|
| `app` (required) | | image `ghcr.io/<owner>/<app>`, chart `<app>`, the smoke test's database and client id |
| `title`, `description` (required) | | OCI image labels |
| `backend-dir` | `backend` | Gradle project; empty: no backend job |
| `java-version` | `25` | |
| `frontend-dir` | `frontend` | npm project; empty: no frontend job |
| `node-version-file` | `frontend/.node-version` | frontend and openapi jobs |
| `openapi-spec` / `openapi-config` / `redocly-version` | `api/openapi.yaml` / `api/redocly.yaml` / `2.78.0` | empty spec: no openapi job |
| `dockerfile` / `docker-context` | `deploy/Dockerfile` / `.` | |
| `npm-token` | `true` | pass the job token as the BuildKit secret `npm_token` (the frontend needs the widgets package) |
| `smoke` | `true` | run `scripts/ci/image-smoke.sh` before the push |
| `smoke-prop-prefix` | `PORTAL` | prefix of the IdP environment variables of the smoke test (the shared libraries read `portal.auth.idp.*`); an app that has not moved yet passes its own, for example `RWX` |
| `chart-dir` / `chart-values` | `deploy/chart` / `deploy/chart/ci/values-ci.yaml` | |
| `chart-extra-check` | `deploy/ci/chart-checks.sh` | the app's own chart check; empty: none |
| `chart-forbidden-kinds` | `StatefulSet\|CronJob\|PersistentVolumeClaim\|Secret` | kinds the chart must not render; pinmap passes `StatefulSet\|Secret` (its Jobs and its tiles volume are its own) |
| `chart-paths` | `deploy/**`, `backend/**`, `frontend/**`, `api/**`, `.github/workflows/ci.yml` | one pattern per line; the static job runs on a branch or PR only when one changed |
| `publish-chart` | `true` | push the OCI chart on a release tag |
| `tools-dir`, `tools-description`, `tools-shellcheck`, `tools-test-script` | empty, empty, `deploy/tools/*.sh deploy/ci/*.sh`, empty | an optional ops image built with the same version (pinmap) |
| `tools-shellcheck-severity` | `warning` | lowest shellcheck severity that fails the tools job; pinmap's `deploy/tools` still has two `SC2015` notes (info), see below |
| `portal-ref` | `main` | ref of this repository that the shared scripts are taken from; keep it equal to the ref of the `uses:` line |

No secret is passed in: every job uses the caller's own `github.token`. Pull requests from forks get neither the
`frontend` nor the `image` job (no token for the widgets package); a maintainer runs a fork's change from a branch.

## Adopt it in an app

1. Keep in the app: `deploy/ci/chart-checks.sh` (its own contract of the chart) and any script that tests the app's own
   scripts (pinmap: `tools-tests.sh`). Delete `deploy/ci/version.sh`, `version-test.sh`, `image-smoke.sh` and
   `chart-static.sh`: they are in `scripts/ci/` here.
2. Replace `.github/workflows/ci.yml` by the caller (see skills' file, 30 lines):
   ```yaml
   jobs:
     ci:
       permissions: {contents: read, packages: write, pull-requests: read}   # the cap of the called jobs
       uses: davydov-vyacheslav/javanix-infrastructure/.github/workflows/app-ci.yml@main
       with: {app: skills, title: Skill Tree, description: "Skill Tree: ..."}
   ```
   The `permissions` of the calling job are the cap for everything inside; the called jobs ask for less (read-only
   unless they push). Keep the app's `concurrency` and the `on:` triggers in the caller.
3. The version the build gets (`APP_VERSION`) comes from the tag: `scripts/ci/version.sh` (`vX.Y.Z` gives `X.Y.Z`, `n`
   commits after it `X.Y.Z-n-g<sha>`, no tag `0.0.0-<count>-g<sha>`). For a local build run it from the app
   repository with the portal repositories side by side: `../infrastructure/scripts/ci/version.sh`.
4. The status checks are renamed: the jobs now show as `ci / backend`, `ci / frontend`, `ci / openapi`, `ci / image`,
   `ci / tools-image`, `ci / static / static`, `ci / release`. Update the required checks of the branch protection.
5. To run the chart checks locally: `../infrastructure/scripts/ci/chart-static.sh [chart] [values] [extra-check] [forbidden-kinds]`
   (the defaults are the same as the workflow's).

## The shared scripts and the trade-off of `portal-ref`

A reusable workflow cannot read its own repository's files: it runs in the caller's workspace. The jobs that need the
scripts (`image`, `tools-image`, `release`) therefore check out this repository sparsely (`scripts/ci` only) at
`portal-ref`, move it to `$RUNNER_TEMP` (so it is not part of the docker build context) and run the scripts from there.

- The scripts run with the token of the job that calls them, including `packages: write` in `image`. That is the same trust
  as `uses: ...@main` of the workflow itself: this is the owner's own repository and it is deliberately on a moving ref.
  Once other people can push here, pin both: `@<tag or sha>` on the `uses:` line and the same value in `portal-ref`.
- The two refs can disagree (the workflow of one version, the scripts of another). Always change them together; the
  checklist below tests that.
- The nested `static` job calls `chart-static.yml@main` with a fixed ref written in `app-ci.yml`; when pinning, change it
  there too (one place, in this repository).

## Order of pushing

1. **This repository first** (`infrastructure`): `app-ci.yml`, `scripts/ci/`, the runbook. The callers use `@main`, so the
   workflow has to exist on `main` before an app pushes its new `ci.yml`.
2. **Then the apps**, one at a time, skills first (the pilot), then pinmap, then rwx.
3. Do not tag a release until the app's first run on `main` is green.

## Test it on a branch before it reaches `main`

In this repository open a branch `app-ci-test`. In an app branch point the caller at it and keep `portal-ref` equal:

```yaml
    uses: davydov-vyacheslav/javanix-infrastructure/.github/workflows/app-ci.yml@app-ci-test
    with:
      portal-ref: app-ci-test
      ...
```

Open a pull request from the app branch (the callers run on `pull_request`, and on `push` only for `main` and tags) and
watch the run. Nothing is pushed to GHCR from a pull request. Delete both branches afterwards.

## Pin to a tag later

When other people depend on it, tag this repository (`v1`, moved on compatible changes) and change in each caller
`@main` to `@v1` and `portal-ref: v1`, and in `app-ci.yml` the nested `chart-static.yml@main` to `@v1`. A breaking change of
the inputs is `v2`.

## First-run checklist (the real GitHub run was not possible while this was written)

1. Push `infrastructure` (workflow and scripts) and wait for its own `ci` to be green (it runs `bash -n` on the scripts,
   the version test and actionlint).
2. Push skills (the caller). Open the run: the jobs `ci / backend`, `ci / frontend`, `ci / openapi`, `ci / image`,
   `ci / static / static` appear, `ci / tools-image` and `ci / release` are skipped. If the run fails with "workflow was not
   found" the first push was too early (step 1) or the repository does not allow the call: **Settings, Actions, General,
   Access** of `infrastructure` must allow access from the other repositories if it is private (it is public).
3. In `ci / image` check: the step "Portal CI scripts" fetched `scripts/ci`, `version-test.sh` printed `ok:` three times,
   the smoke test printed `image smoke passed`, and on `main` the push step ran. On a pull request no push.
4. In `ci / static / static` check that the nested workflow ran (helm lint, kubeconform, the app's check).
5. Push pinmap: same, plus `ci / tools-image` (shellcheck, `tools-tests.sh`, build and push of `pinmap-tools`).
6. Push rwx: `smoke: false` and `publish-chart: false` keep what it did before; switch them on when the app is ready.
7. Tag a release on `main` with `scripts/release.sh <product> ...` and check that `ci / release` pushed the chart and that
   the package `charts/<app>` is public (a new package is private by default).
8. Update the required status checks of the branch protection to the new names (see above).

## Known note: the two shellcheck notes of pinmap's tools

`map-assets.sh:55` and `tiles.sh:37` use `[ A ] && [ B ] || { ...; exit 1; }` (SC2015, severity info). The tools job used to
run shellcheck at its default severity, where this fails, so it would have failed on its first run; the workflow now fails
at `warning`. Rewrite the two lines as `if`, then set `tools-shellcheck-severity: style` in the caller.

## Risks

- Everything that was three copies is now one: a mistake in `app-ci.yml` on `main` breaks all three apps at the next
  push. Change it on a branch (see above) and pin to a tag once it is stable.
- `permissions` of the calling job are a cap: forgetting `packages: write` there makes the image push fail with a 403
  although the called job asks for it.
- The workflow was validated with actionlint (with shellcheck) and its scripts were run locally; the first run on GitHub
  is the first real proof.
