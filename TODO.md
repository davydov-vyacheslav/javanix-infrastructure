# TODO (infrastructure)

Platform-level open items. The IdP lives in its own repository (`service-idp`, moved out of this one on 2026-12-05) and has its own `TODO.md` there.

## Observability (added 2026-12-02 at the request of proj-rwx)

Nothing observes the cluster yet. Apps emit, the platform collects; this item decides and builds the collecting side.

- [x] Stack decided 2026-12-02: VictoriaMetrics single + VictoriaLogs single + Grafana Alloy, no Grafana at first, no traces for now (later Grafana + Tempo); footprint budget at most about 600 MB on the 8 GB node. Record: `docs/runbooks/observability-stack.md`. Still to do: measure RAM before and after the install.
- [x] (local k3d, 2026-12-02) VictoriaMetrics + Alloy installed by `scripts/install.sh local`; Alloy scrapes pods with a port named `management`; RWX metrics verified in VictoriaMetrics. Production, logs and alerts below are still open.
- [ ] Metrics: apps expose Prometheus on a separate management port (proj-rwx: 8081 container-only, `/actuator/prometheus`, done in its chart on 2026-12-02). Replace the planned shared `ServiceMonitor` with pod annotations in `charts/portal-lib` (`metrics.port`/`metrics.path` -> `portal.dev/scrape*`), because Alloy discovers pods and there is no Prometheus Operator. NetworkPolicy side is done in portal-lib 0.2.0 (`networkPolicy.monitoringNamespaceLabels`).
- [x] (local k3d, 2026-12-02) Logs: VictoriaLogs plus Alloy tailing, retention 7 days, metrics 15 days. Production is open.
- [ ] Traces: removed for now (owner, 2026-12-02). Later: Tempo + Grafana (replaces the earlier VictoriaTraces candidate; revisit the 600 MB budget then), Alloy takes OTLP, apps use Micrometer Tracing and take the endpoint as a value.
- [x] (local k3d, 2026-12-02) IdP metrics: Actuator with only `prometheus` on management port 8081 (chart `extraPorts`, `networkPolicy.monitoringNamespaceLabels`); Alloy also scrapes the CNPG exporter (`:9187`, postgres chart netpol allows the monitoring namespace) and Traefik (`:9100`). Footprint of the IdP with the Actuator not re-measured (about 142 Mi seen right after start, limit 256 Mi).
- [x] (local k3d, 2026-12-02) Dashboards as code (`envs/local/dashboards/*.json`, plus community ones by `gnetId`): Portal overview (home), Logs by service, JVM (Micrometer), CloudNativePG, Traefik. Node CPU/memory, CPU and memory per namespace and workload (cAdvisor, kubelet) and the CNPG operator are scraped and on the overview; every scrape has a keep-list of metric names (see the runbook); PostgreSQL is an own compact dashboard. Open: alerts on these (see below), more trimming of the JVM dashboard (owner will say what).
- [x] (local k3d, 2026-12-02) Grafana installed (`envs/local/grafana.yaml`), data sources for VictoriaMetrics and VictoriaLogs provisioned. Open: starter dashboards (JVM/HTTP of RWX, logs), persistence and an Ingress for production.
- [ ] Alerts (to be discussed with the owner before building: what pages, where notifications go, thresholds): CNPG backup age and failed backups, certificate expiry, IdP down (probe `/.well-known/openid-configuration`), pod restarts/OOM, disk of the node and the Postgres volume.
- [ ] RWX JVM footprint (found 2026-12-03 on the dashboards): the pod holds about 440 MiB (limit 768 MiB, request 512 MiB) with only about 70 MiB of heap in use. Its only flag is `-XX:MaxRAMPercentage=70`; nothing bounds code cache, metaspace, GC or thread stacks. The IdP, tuned with `-Xmx96m`, SerialGC, `TieredStopAtLevel=1` and code cache/metaspace caps (see `service-idp/deploy/Dockerfile`), sits at about 140 MiB. Recommend to proj-rwx a bounded flag set (target about 200 to 250 MiB, e.g. `-Xmx` 128 to 192m, a lower-footprint GC, caps on metaspace and code cache), measured under its real load; then lower its memory request/limit. RWX lives in its own repo.
- [ ] Install: add the stack to `scripts/install.sh` (before the apps), with its own namespace and the labels above; keep it out of `local` k3d by default if it is too heavy.
- [ ] (2026-12-04, pin-map) The tiles nginx and the tiles and GeoNames Jobs of pin-map emit no metrics: they are visible only as logs through Alloy (`app` is the pod's `app.kubernetes.io/name`) and in the generic CPU and memory by workload panels. Pin-map's JVM series (`application="pinmap"`) are covered by the existing scrape and keep-list; the overview has a health tile and the database panels include `pinmap`. Decide later whether the tiles nginx needs a metrics endpoint (its request volume is visible at Traefik per service).
- [ ] (2026-12-04, pin-map) Memory budget on the dashboards: pin-map's pod is provisional (request 288Mi, limit 352Mi, the skills numbers); read it on "Memory vs its limit" after the first rehearsal and fix the numbers; then re-check the node total on "Node memory".
- [ ] Document the contract in `docs/` (what an app must emit, what the platform provides) so proj-rwx and proj-skill follow it.

- [x] (local k3d, 2026-12-03) Storage on the overview dashboard: row "Storage (disk of the node)" (node disk used gauge and free bytes, disk over time, data size of PostgreSQL / VictoriaMetrics / VictoriaLogs); Alloy scrapes `kubelet_volume_stats_{used,available,capacity}_bytes` (kubelet `/metrics`, 60 s) and the stores' own `vm_*` / `vl_*` size and disk series. Caveat found: with `local-path` every PVC is a directory on the node disk, so Kubernetes reports the same used/capacity (the whole node file system) for all PVCs; the panels are labelled that way.
- [ ] Storage, still open: (a) a per-PVC used/capacity panel once production has real separate volumes (not on k3d/local-path: it would show the node disk three times); (b) alert on node disk used above 85% and on a growth forecast (`predict_linear` on node disk used) together with the other alerts below; (c) decide where Docker/containerd image and build cache cleanup happens on the VPS (images of every release pile up on the node disk); (d) measure the same panels on the production node after the first deploy (the local VM disk is not representative: it was 87% full on 2026-12-03).
- [x] (2026-12-03) JVM (Micrometer) dashboard: variable `instance` now has "All" (multi, default), queries use `instance=~"$instance"`, so pod restarts (new IP per pod, Recreate strategy) do not leave the panels empty. Still open: default `application` is the first in the list (auth-server); pick a default or add "All" if wanted.
- [ ] Logs dashboards show nothing while apps are quiet (Spring logs no line per request at INFO): decide whether to add an access log or a request-level log line for the apps (cost: log volume and a little memory), after the skills footprint work is finished.

## portal-lib gaps (added 2026-12-02 at the request of proj-rwx)

portal-lib 0.1.0 has no knobs that proj-rwx needs; proj-rwx runs on a fallback until they exist.

- [x] (done in portal-lib 0.2.0, 2026-12-02) `probes.port`: probes can only target the container's HTTP port. proj-rwx serves health and Prometheus metrics on a separate management port (8081, never behind the ingress), so it cannot use it and currently probes `/actuator/health` on 8080 and runs without a metrics endpoint.
- [x] (done in 0.2.0, `extraPorts`; the ServiceMonitor itself is still open above) Extra container/Service ports (the management port above), so the shared ServiceMonitor from the observability item can scrape it.
- [x] (done in 0.2.0) `strategy` (Recreate vs RollingUpdate): proj-rwx wants Recreate (one replica, Phase 10 scheduler and the in-memory rate limiter cannot overlap); today it gets the library's RollingUpdate.
- [x] (done in 0.2.0, per-probe `path`) Separate startup/readiness/liveness paths (`/actuator/health/liveness`, `/readiness`); today one `probes.path` serves all three.
- [ ] Publish portal-lib as an OCI chart (since 2026-12-05 in `shared-helm-charts`: the workflow publishes whatever `version` is in `charts/portal-lib/Chart.yaml` on merge to main; first release and making the package public: `docs/publishing.md` there) (`oci://ghcr.io/javanix-portal/charts`); proj-rwx builds the dependency from a local tarball (`deploy/ci/portal-lib-local.sh`) until then.
- [ ] Shared backend security code (decided 2026-12-03: later, after the first deploy of skills): see "Shared components (decided 2026-12-04)" below; until then `scripts/check-shared-copies.sh` guards the copies.
- [ ] Central performance and load tests (decided 2026-12-03): one harness for all portal apps (rwx, skills, the auth server) instead of per-app footprint scripts. The per-app harnesses were removed from `service-skills` (`deploy/local/footprint`, `deploy/local/diag`, `docs/footprint.md`). What was measured and decided stays in the chart values: skills request 288Mi and limit 352Mi (soak median 267 MB, highest 269 MB, arm64 k3d, public endpoints and a seeded tree); rwx 320Mi and 448Mi. To redo there: RSS idle and after load on a documented dataset, amd64 on the real node size (8 GB), signed-in traffic (cookies `SESSION` and `XSRF-TOKEN`), and a re-measure after a Boot or JDK upgrade.

## Pin-map (added 2026-12-04, change `portal-integration` in `service-pinmap`)

- [x] (local, 2026-12-04) Wired like skills: IdP client `pinmap` (`deploy/local/values-local.yaml` of `service-idp`, hosts `pinmap.localhost`), namespace `pinmap` with `portal.dev/db-access` and `portal.dev/idp-client`, database `pinmap` (`pg-pinmap`), secrets `pinmap-db` and `pinmap-oidc` and the `auth-server-clients` key in `local/up.sh`, `apps.json` entry and icon, `release.sh pinmap`. Rendered with `helm template` (postgres and auth-server charts); `up.sh` itself not run.
- [ ] Production for pinmap: `envs/prod` entries (client with `{bcrypt}` secret, database `pinmap`), sealed secrets `pg-pinmap`, `pinmap-db`, `pinmap-oidc`, namespace labels, `apps.json` entry, DNS and certificate for the host and its `/tiles` path.
- [ ] Memory budget: pin-map starts with the skills numbers (request 288Mi, limit 352Mi); measure and re-check that rwx, skills, pinmap, the IdP, Postgres and monitoring fit the 8 GB node together.
- [ ] The tiles nginx with a PVC (`pinmap-tiles`) and the GeoNames and tiles Jobs live in pin-map's own chart, not here. The platform needs: a default `StorageClass` for the PVC, egress from the namespace `pinmap` to the Protomaps build host and `download.geonames.org`, and the Ingress passing `Range` and not compressing `.pmtiles`. The Postgres image stays the standard one (no PostGIS; owner decision 2026-12-04).

## Database locale (found 2026-12-04 by pinmap)

- [ ] The databases of the CNPG cluster are created with `LC_COLLATE=C` and `LC_CTYPE=C`, so `lower()`, `upper()`, `ILIKE` and sorting do not understand non-ASCII letters (Cyrillic city names were not found). pinmap works around it in its GeoNames loader with the ICU collation `und-x-icu` (`lower(x COLLATE "und-x-icu")`). Decide whether new databases should be created with a UTF-8 locale (`localeCollate` and `localeCType` of the CNPG `Database` resource, for example `C.UTF-8` or `en_US.UTF-8`); it cannot be changed for an existing database without recreating it, and it must be chosen before the first production deploy.

## Shared components (decided 2026-12-04)

Decision on where the Java library lives and how it is published (since 2026-12-05 the repository `shared-java-libs`, tags with a product prefix, a static Maven repository on its GitHub Pages): `docs/decision.md` there. The text below was written when the code was still in this repository.

Analysis of what to extract from the three apps (skills, pinmap, rwx), measured with diff after renaming. Decision: agreed by the owner, the extraction is **after the first deploy of skills**; before that the copies are aligned and guarded by `scripts/check-shared-copies.sh` ([runbook](docs/runbooks/shared-copies.md)), which also lists the intended differences in `scripts/shared-copies.allow`.

Why not now: a library costs a one-person owner a release flow (one fix becomes: fix, release, bump the version in three repositories, three CI runs), a GitHub Packages token for Gradle in CI, in the Docker build (as a build secret) and locally, and a breaking change lands in three apps at once. Code that has never run in production would be frozen into a shared artifact. The case for it is drift that already happened, in the security code, in both directions.

Evidence (2026-12-04): identity and security core about 1150 lines, skills and pinmap 96% identical, rwx 88%; about 880 lines of identity and security tests exist three times; `OidcStub` is 100% identical.

### Backend (Java, Spring Boot 4)

| What | Verdict | Home and notes |
|---|---|---|
| Security core: `IdpProperties`, `PortalProperties`, `ManagementPortGuard`, `ShortLivedAuthorizationRequestRepository`, `ProblemSecurityHandlers`, `UserPrincipal`, `SecurityConfig` (a base with hooks for the CSP image hosts and the public matchers), cookie and CSRF | extract after the first deploy of skills (step 1) | Starter `portal-spring` in its own repository, Gradle, published to GitHub Packages. Fixed property prefix `portal.auth.idp.*` and `portal.portal.*` instead of `{app}.auth.idp.*`: a breaking change of chart values, env names and `image-smoke.sh`, done in one step with a bump of portal-lib (the `prefix` parameter of `springAppVolumes` goes away) |
| Identity layer: `IdpUserService`, `LoginSuccessHandler`, `UserEntity`, `CredentialEntity`, repositories, `AccountService`, `MeController`, `PortalController`, `IdentityConfig` | extract after step 1 (step 2), when the schema is frozen | Same starter; needs `@EntityScan`; the Flyway tables `users` and `credentials` stay in the apps while `V001` may still be edited in place |
| `common`: `Problems`, `ProblemAdvice` (a base the app extends), `Violation`, exceptions, `ApiMapping`; observability setup | extract with step 1 | Same starter |
| Tests of identity and security, the test kit (`OidcStub`, `TestPostgres`, `IntegrationTest`), the generic ArchUnit rules | move with the code | Test artifact of the starter; the biggest maintenance saving |
| `AccountExportContributor`, `CurrentUserProvider`, settings, `TestUsers`, `TestInfra`, `LoginPage`, `REVIEW_LESSONS.md` | keep copied | App-specific; common rules go into one portal document |
| Flyway DDL of `users`, `credentials`, `user_settings`, `SPRING_SESSION` | keep copied until the schema is frozen | Reconsider after the first deploy |
| Gradle build files, version catalogs, OpenAPI generator and AOT config | keep copied | A convention plugin would cost a release flow for about 120 lines; align the versions instead |

Prerequisite done (2026-12-04): rwx moved from Spring Boot 4.1.2 and Modulith 2.1.2 to 4.2.0 and 2.2.0 like skills and pinmap (change `boot-4-2` in service-rwx: 690 backend tests unchanged, AOT and the image checked). rwx is wired to the libraries too (2026-12-04, change `shared-libraries` in service-rwx; see "rwx" in `docs/runbooks/publish-java-libs.md`): all three apps (skills, pinmap, rwx) take the identity, security and common code from `javanix-common-identity`, `-web` and `-testkit` 0.1.1. Still open: the shared `scripts/ci/image-smoke.sh` cannot run rwx unchanged (it needs extra environment variables, here `RWX_DATASOURCE_CONTACT`, and an optional info path: rwx has no `GET /api/v1/info`), so rwx's CI caller keeps `smoke: false` until the script has `SMOKE_EXTRA_ENV` and `SMOKE_INFO_PATH`. After connecting each app check `bootJar` (AOT) and `image-smoke.sh`.

### UI (React, widgets)

| What | Verdict | Home and notes |
|---|---|---|
| `Dialog`, `ConfirmDialog`, `inertOutside`, `Avatar`, `Link` | extract after the first deploy | `@javanix-portal/widgets` (0.3.0 as `@davydov-vyacheslav/widgets`) (release with `scripts/release.sh ui-widgets`); skills and pinmap are identical, rwx has its own `ConfirmDialog` |
| API client with the CSRF header and the 401 hook | extract after the first deploy | widgets (`createApiClient`); the CSRF handling in one place |
| Export and delete account block of the Settings page | decide after the first deploy | widgets `AccountDataSection` with props (export URL, `onDelete`) if the three screens stay the same |
| i18n texts, problem-to-message mapping, theme tokens, `LoginPage`, `useMe` and `useSignOut`, vite, tsconfig and eslint configs, test setup | keep copied | App-specific or too small; configs are a template, not a package |

### Deployment

| What | Verdict | Home and notes |
|---|---|---|
| Reusable `app-ci.yml` (backend, frontend, image, smoke, chart publish; inputs: name, title, description), `version.sh`, `version-test.sh`, `image-smoke.sh` | **done 2026-12-04** (owner's order: do it now) | `.github/workflows/app-ci.yml` and `scripts/ci/` here; the three apps' `ci.yml` are callers on `@main` (moves all three at once: pin to a tag `v1` when other people depend on it); guide and first-run checklist: [docs/runbooks/app-ci.md](docs/runbooks/app-ci.md). Still open: the first real GitHub run, the required status checks renamed to `ci / ...` |
| `values.schema.json` and the IdP block of `configmap.yaml` | extract with the starter | portal-lib, after the prefix change, bump portal-lib |
| `docs/infra-contract.md` (three diverging copies) | one document here after the first deploy | Apps link to it and keep only what is specific |
| Dockerfile (jlink recipe), `chart-checks.sh`, tools image, tiles and GeoNames Jobs | keep copied | jlink modules and checks depend on the app; move the rwx JVM flags after its own measurement (see Observability) |

### Done on 2026-12-04 (before pushing pinmap)

- `scripts/check-shared-copies.sh` and `scripts/shared-copies.allow` written; the runbook is `docs/runbooks/shared-copies.md`.
- Aligned: rwx `PortalProperties` (host required, no user info), rwx `ManagementPortGuard` (fails when the image runs with AOT and no management port is set; new test), rwx `UserPrincipal` and `IdpUserService` (the session keeps only the raw ID token string, as skills; a round-trip test; existing rwx sessions are invalidated by the new serialised form, rwx is not deployed yet), rwx `SecurityConfig` (import order, helper placement and comments, no behaviour change), `ProblemAdvice` of skills and rwx (handlers for `ConstraintViolationException` and `HandlerMethodValidationException`, as in pinmap, with tests).
- rwx `ci.yml`: actions pinned by SHA, tag-on-main check, fork-safe condition for the widgets token, reusable `chart-static` workflow (see `service-rwx/.github/workflows/ci.yml`).
- Reusable `app-ci.yml` and `scripts/ci/` (version, version-test, image-smoke, a local chart-static) written; skills, pinmap and rwx `ci.yml` became callers (219, 270 and 177 lines down to 30, 36 and 35); their duplicated `deploy/ci` scripts deleted. Not run on GitHub yet.
- Left as intended differences (reasons in the allow-list): the CSP image hosts and the missing `/api/v1/info` in rwx, `withSource`, `GoneException` and `DuplicateException` in rwx, the public reads and `RuleViolationException` in pinmap.

## Spring Boot 4.4 readiness (found 2026-12-04)

- [ ] `server.forward-headers-strategy` is deprecated in Spring Boot 4.2 (removal in 4.4.0). The shared library `web` (`com.javanix.portal:web`, formerly `javanix-common-web`) sets it in its platform defaults and rwx, skills and pinmap rely on it (the forwarded `Host`, `Proto` and port decide the OIDC `redirect_uri`, the post-logout URI and the `Secure` cookie). Replace it by the supported mechanism in the library once, and release a new version, before any app moves to 4.4. Also in 4.2: `server.tomcat.servlet.use-relative-redirects` defaults to true (a redirect is 303 with a relative `Location`); the apps' tests accept both.
