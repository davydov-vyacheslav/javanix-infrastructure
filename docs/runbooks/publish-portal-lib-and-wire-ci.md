# Publish portal-lib and wire app CI

The workflows are in `.github/workflows/`. Repository: https://github.com/davydov-vyacheslav/javanix-infrastructure
(public: required for other repos to call its reusable workflows and for anyone, including the VPS, to pull it without credentials).

## Versioning: one source of truth

`version` in `charts/portal-lib/Chart.yaml` is the only place a library version is defined. There are no git tags to
keep in step and no version in the workflow.

- **Release:** `scripts/release.sh portal-lib <major|minor|patch>` (see [release.md](release.md)), or by hand: bump `version` in `charts/portal-lib/Chart.yaml`, merge to `main`. The workflow `portal-lib-publish` runs
  on changes under `charts/portal-lib/`, finds that the version is not in the registry and pushes
  `oci://ghcr.io/davydov-vyacheslav/charts/portal-lib`. If the version is already published it does nothing (a notice
  says so), so a change without a bump is never released by accident.
- **Consumers** pin the version they use in their own `Chart.yaml` dependency (that is a choice, not a copy). In this
  repo `ci` runs `helm dependency build`, which fails if the pin does not match the chart, so a forgotten bump shows up.
- Docs refer to "the version in `Chart.yaml`"; do not write the number into prose.

## One-time setup (you)

1. Push `main` (done once the repo is on GitHub). Check that Actions is enabled and `ci` is green.
2. First release: the workflow publishes the current version on the first push that touches `charts/portal-lib/`, or run
   it from the Actions tab (`workflow_dispatch`).
3. GitHub, your profile, Packages, `charts/portal-lib`, Package settings: set **visibility to Public** (new packages are
   private by default; consumers and CI would need a token). Optionally connect the package to the repository.
4. Check from a clean shell, without login:
   `helm pull oci://ghcr.io/davydov-vyacheslav/charts/portal-lib --version <version in Chart.yaml>`.

## Switch the apps

authServer (same repo): keeps `repository: file://../../charts/portal-lib`; no change.

rwx (`service-rwx`), once the package is public:
1. `deploy/chart/Chart.yaml` points at `oci://ghcr.io/davydov-vyacheslav/charts`. Run `helm dependency update
   deploy/chart`, commit `Chart.lock`; delete `deploy/ci/portal-lib-local.sh` and its mention in `docs/runbooks/deploy.md`.
2. Since 2026-12-04 an app's `ci.yml` is a caller of the whole pipeline, `app-ci.yml`, which includes the chart checks (see
   [app-ci.md](app-ci.md)); the older, chart-only recipe below shows what `chart-static.yml` takes. In its `.github/workflows/ci.yml` the
   static job was the reusable workflow:
   ```yaml
   static:
     needs: [changes, backend, frontend]
     if: (same condition as today)
     uses: davydov-vyacheslav/javanix-infrastructure/.github/workflows/chart-static.yml@main
     with:
       chart: deploy/chart
       values: deploy/chart/ci/values-ci.yaml
       extra-check: deploy/ci/chart-checks.sh
   ```
   The local runner is `scripts/ci/chart-static.sh` here (it calls the same `chart-checks.sh`); the apps no longer keep their own.
3. Pin `@main` while the platform is yours alone; use a tag or SHA once other people depend on it.

## Upgrading portal-lib (a new version)

Any change under `charts/portal-lib/` that should reach the apps is a new version. Order matters: the registry copy must
exist before an OCI consumer can build.

1. Change the templates, update `charts/portal-lib/README.md` and the header comment of the touched template. Prefer
   additive changes (a new optional value) so existing apps render unchanged; patch for those and fixes, minor for new
   behaviour, a breaking change needs a minor bump while the version is 0.x and a note in every consumer's PR.
2. Bump `version` in `charts/portal-lib/Chart.yaml`.
3. authServer (same repo, `file://`): set the same version in the `portal-lib` dependency of `authServer/chart/Chart.yaml`,
   then `helm dependency update authServer/chart` (not `build`: it refuses while `Chart.lock` is out of sync) and commit
   `Chart.yaml` and `Chart.lock` together with the library. Check: `helm lint authServer/chart -f envs/local/auth-server.yaml`.
   A pin that does not match fails with "can't get a valid version for dependency portal-lib".
4. Merge to `main`. `portal-lib-publish` pushes the new version; check it with
   `helm pull oci://ghcr.io/davydov-vyacheslav/charts/portal-lib --version <version>` (no login). No git tags.
5. Every other app (rwx, new ones): change the pin in its `Chart.yaml`, run `helm dependency update <chart>` and commit
   `Chart.lock`; the update fails with "not found" until step 4 has run. While the library is not published yet (interim),
   rwx instead deletes the old `deploy/chart/charts/portal-lib-*.tgz` and runs
   `deploy/ci/portal-lib-local.sh <path to charts/portal-lib>`; `dependency build` stays red until the publish.
6. Roll out: `scripts/install.sh <env>` (or `local/up.sh`) for authServer; each app through its own deploy. The library
   changes the rendered objects, so look at the diff (`helm diff` or `helm template`) of every consumer before applying,
   for example a NetworkPolicy change is visible only there.

Pins are never ranges: an app moves to a new library version only by a commit of its own.

## New apps

A new app copies `service-rwx/deploy/chart` (values, `configmap.yaml`, a three-line `workload.yaml`, the helpers) and
calls the same reusable workflow; see [add-an-application.md](add-an-application.md).

## Not done on purpose

- A reusable `version` action: the version script is now a shared script, `scripts/ci/version.sh` here (decided 2026-12-04, with the whole app pipeline as `app-ci.yml`, see [app-ci.md](app-ci.md)); local builds call it from the sibling checkout.
- Publishing app charts from CI (`helm package` and `helm push` of the rwx chart, task O16 of `ops-helm-chart`): needs the
  install method decided first (see `add-an-application.md`, step 5).
