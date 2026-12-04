# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Repository layout

Infrastructure for a personal "portal" of several apps: single-node k3s on an OVH VPS (set up with ansible, terraform only if needed), everything packaged with Helm and installed through `scripts/install.sh <env>` (no GitOps controller: decided 2026-12-02, reasons and when to bring Argo CD back in `docs/runbooks/infrastructure.md`), secrets as Sealed Secrets, builds on GitHub (public repos, images and OCI charts in GHCR). Local dev uses k3d (not kind, not docker compose). Decided design:
- One CloudNativePG cluster in namespace `persistence`; **one database and one login role per app** (not schemas). Apps live in their own namespaces and reach it at `postgres-rw.persistence.svc.cluster.local`, each with its own credentials Secret.
- Each app is isolated and ships its own chart, built on the shared library chart `charts/portal-lib`.

Current contents:
- `authServer/`: the OIDC identity provider (Spring Authorization Server, **GitHub as the only upstream login**, PostgreSQL via JDBC, no JPA). Java 25, Spring Boot 4.2.0, Spring Security 7.2.0, Flyway, Jackson 3. Its chart is `authServer/chart` (built on `portal-lib`). Maven commands below run from `authServer/`.
- `charts/portal-lib/`: library chart with the shared Deployment / Service / Ingress templates (hardened pod defaults, `preStop` sleep so rollouts drop no requests). An app chart depends on it (`file://` for now, `oci://` once published) and passes only its own env, volumes and config; see its README. Run `helm dependency build <chart>` after changing it (`up.sh` does); the packaged `.tgz` is git-ignored, `Chart.lock` is not.
- App chart convention (see authServer): non-secret settings go into a ConfigMap rendered as Spring config; secrets are mounted as files named after the Spring property and imported with `configtree:`, never as env vars. Secret values must not appear in values files.
- `charts/postgres/`: the CNPG `Cluster` plus a role and `Database` per entry in `databases`. A NetworkPolicy lets in only the cluster's own pods, the operator namespace and namespaces labelled `portal.dev/db-access=true` (every app namespace needs that label; `scripts/install.sh` sets it for `idp`, `up.sh` for `rwx`, `skills` and `pinmap`, which are deployed from their own repos). Local databases: `idp`, `rwx`, `skills` and `pinmap` (`up.sh` creates the role secrets and the app-side copies). Verified on k3d: a pod in `default` is blocked, `idp` connects. The auth server also has an ingress NetworkPolicy from `portal-lib` (only kube-system/Traefik reaches port 9000; verified: ingress works, pods in `default` and `idp` are blocked).
- `scripts/install.sh <env>`: the platform with plain `helm upgrade --install`, in order: sealed-secrets, cnpg, `charts/postgres` (then waits for the CNPG Cluster and Databases, which Helm cannot judge), namespace `idp` with the db-access label, auth-server. `envs/<env>/` holds the per-environment values (`postgres.yaml`, `auth-server.yaml`). It does not create the Secrets the charts reference: locally `up.sh` does, in production they are Sealed Secrets applied first. Argo CD was removed on 2026-12-02 (one node, one environment, one operator; see the runbook for the criteria to bring it back).
- `local/`: `up.sh` / `down.sh`, `db-forward.sh <app>`, `k3d-config.yaml` (k3d cluster, host port 9000 -> Traefik, local registry). `up.sh` creates the cluster, the namespaces and local Secrets, builds and pushes the image, then runs `scripts/install.sh local` and restarts the app (the local tag `dev` is mutable; production should use immutable tags bumped by CI). It applies the working tree as it is, committed or not. Verified on 2026-12-02 after the Argo CD removal: `down.sh` then `up.sh` from nothing (all four releases deployed, CNPG Cluster and both Databases ready, token endpoint and discovery answer, a pod in `default` is blocked from Postgres, `db-forward.sh rwx` connects), and a second `up.sh` upgrades every release cleanly. A cluster created before the removal must be recreated (`down.sh` first). Not verified: the GitHub login hop, `kubeseal` / real SealedSecrets (`kubeseal` is not installed here).
- Observability (local k3d only, 2026-12-02): Grafana Alloy + VictoriaMetrics + VictoriaLogs + Grafana in namespace `monitoring` (`envs/local/{alloy,victoria-metrics,victoria-logs,grafana}.yaml`, installed by `scripts/install.sh` when an env has those files); decision, alternatives and the later Tempo plan in `docs/runbooks/observability-stack.md`; no traces, alerts or production yet.
- Pin-map (`service-pinmap`, added 2026-12-04, local only): IdP client `pinmap` (`envs/local/auth-server.yaml`), namespace, database `pinmap`, secrets and the `apps.json` entry are wired like skills; verified only by `bash -n` and `helm template`, `up.sh` not re-run. Its tiles nginx, PVC and GeoNames/tiles Jobs are in its own chart; the Postgres image stays standard (no PostGIS). Open items in `TODO.md`.
- Not written yet: observability in production and alerts (see `TODO.md`), `ansible/`, SealedSecret manifests for production (the controller is installed, nothing is sealed yet), cert-manager, an `envs/prod`, the first publish of `portal-lib` as an OCI chart (workflow exists; its version is only `version` in `charts/portal-lib/Chart.yaml`, no git tags).

`authServer/README.md` has the full detail (configuration table, footprint measurements, native-image findings, operations). `authServer/TODO.md` lists what is still open (signing key, sessions and the Maven test job in CI are open). Check both before larger changes. Runbooks (whole platform, adding an app, releasing portal-lib) are in `docs/runbooks/`.

## Commands

```bash
./mvnw test                                  # needs Docker: Testcontainers starts postgres:17-alpine
./mvnw test -Dtest=AuthorizationFlowTest     # one class
./mvnw test -Dtest=UserDirectoryTest#methodName   # one method
./mvnw -Pjvm-aot package                     # build with Spring AOT processing (run with -Dspring.aot.enabled=true)
./mvnw -Pnative spring-boot:build-image      # GraalVM native image via buildpacks (7-9 min; not re-verified after later changes)
../local/up.sh                               # k3d cluster, Secrets, image, then ../scripts/install.sh local; http://localhost:9000
../scripts/install.sh local                  # re-apply edits of charts/, envs/, authServer/chart without rebuilding the image
```

`local/up.sh` reads GitHub OAuth credentials from a git-ignored `local/.env` (`GITHUB_CLIENT_ID`, `GITHUB_CLIENT_SECRET`). Never commit it. Without real credentials the app starts but the GitHub hop cannot complete. Smoke test: `curl -u m2m:m2m-secret -d grant_type=client_credentials -d scope=api http://localhost:9000/oauth2/token`.

## Architecture

- **Two security filter chains** (`SecurityConfig`): `@Order(1)` the authorization-server endpoints (OIDC on, unauthenticated browsers redirected to `/oauth2/authorization/github`); `@Order(2)` the login chain (`oauth2Login` with `InternalUserService` as user service).
- **Internal users, not GitHub ids, are the identity.** `InternalUserService.map` turns an upstream login into a principal named by an internal UUID (attribute `uid`), so token `sub` = `users.id`. `UserDirectory.findOrCreate` creates `users` + `credentials(type, external_id)` rows, race-safe via `on conflict do nothing` and rollback. No auto-linking between credential types; `credentials.type` has a CHECK constraint, so a new provider needs a Flyway migration. The GitHub numeric id is exposed as a separate `github_id` claim by the `OAuth2TokenCustomizer` in `SecurityConfig`. Disabled users (`users.disabled_at`) are denied at login only; existing refresh tokens survive until their `oauth2_authorization` rows are deleted.
- **Clients are config-driven, in Boot's own schema** (`spring.security.oauth2.authorizationserver.client.<key>.*`, no client table). `SecurityConfig.registeredClientRepository` maps those properties to an in-memory repository; it and `authorizationServerSettings` are declared by hand on purpose: Boot's versions are property-conditional, which AOT evaluates at build time (no clients yet), so the AOT image would start without them. The key is the client's internal id: never rename it. Boot has no defaults (PKCE, refresh rotation, scopes, auth method); the chart (`configmap.yaml`) supplies them. Client secrets must be encoded (`{bcrypt}`...): startup fails otherwise (`SecurityConfig.requireEncodedSecret`), unless `idp.allow-noop-secrets=true` (chart value `allowNoopClientSecrets`, set only in `envs/local`; tests set it too).
- **`AuthorizationCleanup`** is a scheduled job (hourly, one-day retention, constants) deleting stale `oauth2_authorization` rows (Spring never does); relies on the `created_at` column of that table.
- Schema is Flyway (`src/main/resources/db/migration`, a single `V1__init.sql`), applied at startup: Spring's authorization/consent tables adapted for Postgres plus `users`/`credentials`.
- The signing key is generated by Boot at every start (there is no `jwkSource` bean), so tokens do not survive restarts. This is a known TODO.

## Gotchas

- The `Jdbc*` `@Bean` methods in `SecurityConfig` must return the **concrete types**, not interfaces: Spring Authorization Server's AOT processor matches on bean class, and otherwise the native image loses Jackson hints and JDBC reads fail.
- Jackson's allowlist rejects `java.lang.Long` in principal attributes when persisting an authorization; be careful with ids put into the principal.
- Public clients get no refresh token (Authorization Server default); first-party server-side apps should be confidential clients.
- Tests do not run AOT, so they cannot catch AOT-only wiring problems; verify changes to bean wiring against the real image (`local/up.sh`).
- Tests use one Spring context and one database (`PostgresTestBase`). `AuthorizationFlowTest` replaces the GitHub hop with a principal built through `InternalUserService.map` plus the `FACTOR_AUTHORIZATION_CODE` authority; the real GitHub call is not covered automatically.
- JVM tuning lives in the `Dockerfile` (`JAVA_TOOL_OPTIONS`, jlink runtime on alpine) and Hikari/Tomcat limits in `application.yml`; these were measured as a bundle (see README), so don't change them casually.
- The Actuator exposes only `prometheus`, on the management port 8081 (container-only, set by the chart). Keep `management.server.port` defaulting to `0` in `application.yml`: AOT decides at build time, and an unset or `-1` port compiles the management server out of the image. `SecurityConfig.managementChain` (`@Order(0)`, `/actuator/**`) is needed because the parent filter chains also apply on the management port (otherwise Prometheus gets a 302 to GitHub). The probe stays `GET /.well-known/openid-configuration`.
