# Add another application (own namespace, database, NetworkPolicies)

Example: an app `foo`, namespace `foo`, database and role `foo`. Replace the name throughout. Isolation by design: own
namespace, own chart, own database and credentials; the only shared piece is the Postgres cluster.

## 1. The app's chart

Build it on the library chart (see `charts/portal-lib/README.md`; `authServer/chart` is the reference):

```yaml
# Chart.yaml
dependencies:
  - name: portal-lib
    version: <version in charts/portal-lib/Chart.yaml>
    repository: oci://ghcr.io/davydov-vyacheslav/charts   # file://../../charts/portal-lib while the chart lives in this repo
```

- Non-secret settings: a ConfigMap rendered as Spring config. Secrets: mounted files named after the Spring property
  (`portal-lib.springVolumes`), never env vars, never in values files.
- Datasource in the app: host `postgres-rw.portal.svc.cluster.local`, port `5432`, database `foo`; username and password
  come from the Secret `foo-db` (keys `username`, `password`).
- **App-side NetworkPolicy:** add `{{ include "portal-lib.networkpolicy" . }}` to a template and set
  `networkPolicy.enabled: true` in values. It denies all ingress to the app's pods except the ingress controller (default:
  namespace `kube-system`, Traefik on k3s) on the app port, and optionally a monitoring namespace on `extraPorts`
  (`networkPolicy.monitoringNamespaceLabels`). Egress stays open. The auth server uses it (`networkPolicy.enabled: true`).
- Chart in the app's own repo: use `uses: davydov-vyacheslav/javanix-infrastructure/.github/workflows/chart-static.yml@main`
  in its CI; it also refuses `Secret`, `StatefulSet`, `CronJob` and `PersistentVolumeClaim` (the platform owns them).

## 2. The database and the Postgres NetworkPolicy

Add to `gitops/envs/<env>/postgres.yaml`:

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

- **Local:** add to `local/up.sh`, next to the `idp`/`rwx` lines: create the namespace and label it (step 4), then
  `ensure_db_secret foo pg-foo foo foo-db`. Re-running `up.sh` keeps existing passwords. Other app secrets (OAuth client
  secrets and so on) are created there too, like `auth-server-github`.
- **Production:** seal both with `kubeseal` (controller `sealed-secrets-controller` in `kube-system`) and commit the
  SealedSecrets. Where they live and which Application applies them is **not decided yet** (nothing is sealed so far,
  `kubeseal` is unverified); decide that before the first production app.

## 4. The namespace

The namespace must carry `portal.dev/db-access: "true"`. Via the Application (preferred, step 5) it is
`managedNamespaceMetadata`; for a local app without an Application yet, `up.sh` does
`kubectl label namespace foo portal.dev/db-access=true`. A missing label shows as a connection timeout to Postgres.

## 5. The Argo CD Application

1. Per-environment values: `gitops/envs/<env>/foo.yaml` (image repository and **immutable** tag, ingress host, issuer or
   other URLs; local may use tag `dev`).
2. In `gitops/root/templates/applications.yaml` copy the `auth-server` block: name `foo`, `sync-wave: "2"`, `path` of the
   chart, `valueFiles` `../../gitops/envs/{{ .Values.env }}/foo.yaml`, `destination.namespace: foo`, and keep
   `managedNamespaceMetadata` with the db-access label. Do not add a resources-finalizer.
3. Chart in another repository: use that repository as `repoURL` and a path to its chart; the env values must then be
   reachable too (a second source or values inside the app repo). **This variant is not used yet**; decide it together
   with how app charts are published (see the portal-lib runbook, "Not done on purpose").

## 6. Verify

```bash
local/sync.sh                                 # local only; production: push to main
kubectl -n argocd get application foo         # Synced, Healthy
kubectl -n portal get database                # postgres-foo, applied
kubectl -n foo get pods,networkpolicy
local/db-forward.sh foo                       # connect from the host
```

Negative test of the database NetworkPolicy: a pod in a namespace **without** the label (e.g. `default`) must fail to
connect to `postgres-rw.portal.svc.cluster.local:5432`.

## 7. If the app is an OIDC client of the auth server

Add a client under `clients:` in `gitops/envs/<env>/auth-server.yaml` (redirect URIs, optional `secretKey`) and, for a
confidential client, its `{bcrypt}` secret to the Secret `auth-server-clients`. The key is the client's internal id and
must never be renamed.
