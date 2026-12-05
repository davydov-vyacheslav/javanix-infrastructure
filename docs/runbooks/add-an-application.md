# Add another application (own namespace, database, NetworkPolicies)

Example: an app `foo`, namespace `foo`, database and role `foo`. Replace the name throughout. Isolation by design: own
namespace, own chart, own database and credentials; the only shared piece is the Postgres cluster.

## 1. The app's chart

Build it on the library chart (see the README of `portal-lib` in `shared-helm-charts`, https://github.com/javanix-portal/shared-helm-charts; the chart of `service-idp`, `deploy/chart`, is a reference):

```yaml
# Chart.yaml
dependencies:
  - name: portal-lib
    version: <version in charts/portal-lib/Chart.yaml of shared-helm-charts; pin exactly>
    repository: oci://ghcr.io/javanix-portal/charts
```

- Non-secret settings: a ConfigMap rendered as Spring config. Secrets: mounted files named after the Spring property
  (`portal-lib.springVolumes`), never env vars, never in values files.
- Datasource in the app: host `postgres-rw.persistence.svc.cluster.local`, port `5432`, database `foo`; username and password
  come from the Secret `foo-db` (keys `username`, `password`).
- **App-side NetworkPolicy:** add `{{ include "portal-lib.networkpolicy" . }}` to a template and set
  `networkPolicy.enabled: true` in values. It denies all ingress to the app's pods except the ingress controller (default:
  namespace `kube-system`, Traefik on k3s) on the app port, and optionally a monitoring namespace on `extraPorts`
  (`networkPolicy.monitoringNamespaceLabels`). Egress stays open. The identity provider uses it (`networkPolicy.enabled: true`).
- CI of the app's own repo: a caller of the portal's reusable `app-ci.yml` (backend, frontend, OpenAPI lint, image with a smoke
  test, chart checks, chart publish on a tag): copy the 30-line `ci.yml` of `service-skills` and set the inputs, see
  [app-ci.md](app-ci.md). Its chart check (`chart-static.yml`) refuses `Secret`, `StatefulSet`, `CronJob` and
  `PersistentVolumeClaim` (the platform owns them) unless the app passes its own `chart-forbidden-kinds`.

## 2. The database and the Postgres NetworkPolicy

Add to `envs/<env>/postgres.yaml`:

```yaml
databases:
  - name: idp
    passwordSecret: pg-idp
  - name: foo
    passwordSecret: pg-foo
```

The `postgres` chart then creates the login role `foo`, the database `foo` (owner `foo`, reclaim policy `retain`) and
needs the Secret `pg-foo`. Existing entries are never touched; removing an entry keeps the data.

The **Postgres NetworkPolicy** (`charts/postgres/templates/networkpolicy.yaml`) already admits every namespace labelled
`portal.dev/db-access=true` on 5432, plus the cluster's own pods and the `cnpg-system` operator. So per app you do not
edit the policy, you label the namespace (step 4).

## 3. The secrets

Two Secrets with the same password:

| Secret | Namespace | Type / keys | Read by |
|---|---|---|---|
| `pg-foo` | `portal` | `kubernetes.io/basic-auth`: `username=foo`, `password`; label `cnpg.io/reload=true` | CloudNativePG (creates the role) |
| `foo-db` | `foo` | `username`, `password` | the app |

- **Local:** add to `scripts/local/up.sh`, next to the `idp`/`rwx`/`skills`/`pinmap` lines: create the namespace and label it (step 4), then
  `ensure_db_secret foo pg-foo foo foo-db`. Re-running `up.sh` keeps existing passwords. Other app secrets (OAuth client
  secrets and so on) are created there too, like `auth-server-github`.
- **Production:** seal both with `kubeseal` (controller `sealed-secrets-controller` in `kube-system`) and commit the
  SealedSecrets. Where they live and how they are applied before `install.sh` is **not decided yet** (nothing is sealed
  so far, `kubeseal` is unverified); decide that before the first production app.

### Dashboards

Grafana (`envs/local/dashboards/`) hard-codes two things per app: the database list `datname=~"idp|rwx|skills|pinmap"` in
`portal-overview.json` (2 places) and `cnpg.json` (4 places), and one health tile in the Health row of
`portal-overview.json` (`max(up{application="foo"})`; keep the row at 24 columns). Everything else is generic: Alloy scrapes
any pod with a container port named `management` and sets `application` from `app.kubernetes.io/name`, the JVM and Hikari
panels group by `application`, the memory-against-limit panel groups by workload, and the logs dashboard fills its `app`
list from the logs.

## 4. The namespace

The namespace must carry `portal.dev/db-access: "true"`. For an app in this repo, `scripts/install.sh` creates and
labels it; for an app deployed from its own repo, `scripts/local/up.sh` does
`kubectl label namespace foo portal.dev/db-access=true` locally, and production applies the label with the namespace.
A missing label shows as a connection timeout to Postgres.

## 5. The release

For an app whose chart is in this repo: add its `helm upgrade --install` to `scripts/install.sh` after the database step
(namespace, db-access label, `helm dependency build`, `-f envs/<env>/foo.yaml`) and its values to `envs/<env>/foo.yaml`
(image repository and **immutable** tag, ingress host, issuer or other URLs; local may use tag `dev`).

For an app with its own repo and chart: its own CI or runbook installs it
(`helm upgrade --install foo <chart> -n foo -f <values>`) after the platform exists; this repo only provides the
database, the namespace label and the Secrets. How production does that (ansible or CI) is **not decided yet**, decide it
together with how app charts are published (see `app-ci.md` and the decision on installing apps above).

## 6. Verify

```bash
scripts/install.sh local                      # or scripts/local/up.sh
helm list -n foo                              # deployed
kubectl -n persistence get database                # postgres-foo, applied
kubectl -n foo get pods,networkpolicy
scripts/local/db-forward.sh foo                       # connect from the host
```

Negative test of the database NetworkPolicy: a pod in a namespace **without** the label (e.g. `default`) must fail to
connect to `postgres-rw.persistence.svc.cluster.local:5432`.

## 6b. A Spring Boot app uses the shared libraries

A new Spring Boot app takes its OIDC login, session security, problem handling and test kit from `com.javanix.portal:identity`, `:web` and `:testkit` (`shared-java-libs`) instead of copying them from another app: `docs/wiring-an-app.md` in the `shared-java-libs` repository (https://github.com/javanix-portal/shared-java-libs). The settings are `portal.auth.idp.*` and `portal.apps-url`, so the chart passes `"prefix" "portal"` to `portal-lib.springAppVolumes`.

## 7. If the app is an OIDC client of the auth server

The identity provider has its own repository, `service-idp`. Add a client under `clients:` in its
`deploy/local/values-local.yaml` (locally; a production environment will pass its own values file; redirect URIs,
optional `secretKey`) and, for a confidential client, its secret to the Secret `auth-server-clients` (locally
`scripts/local/up.sh` generates it as `{noop}`; production uses `{bcrypt}`). Roll it out with `scripts/local/redeploy.sh idp`, and
release `service-idp` (`scripts/release.sh idp minor`) when production needs the new client. The key is the client's internal id and
must never be renamed.
