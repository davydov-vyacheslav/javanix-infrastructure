# Operating the infrastructure

## How it fits together

```
scripts/install.sh <env>   plain Helm, in this order (helm upgrade --install, idempotent):
  1  sealed-secrets (kube-system), cnpg operator (cnpg-system)
  2  postgres (ns portal): CloudNativePG Cluster + a role and a Database per app + NetworkPolicy
  3  monitoring (when the env has the files), the namespace idp with its db-access label
the apps are NOT installed by this script: each has its own repository and chart (service-idp: release auth-server in
namespace idp, rwx, skills, pinmap). Locally scripts/local/redeploy.sh <app> installs one from the sibling repository; in
production the published OCI charts will be installed with the env's values.
envs/<env>/*.yaml          per-environment values of the platform
```

- **Everything is Helm.** Apps use the library chart `portal-lib` of the repository `shared-helm-charts` (Deployment, Service, Ingress, NetworkPolicy,
  Spring config/secret mounting). Built on GitHub, images and OCI charts in GHCR.
- **One Postgres cluster, one database and one login role per app**, reached at
  `postgres-rw.persistence.svc.cluster.local:5432`. Only namespaces labelled `portal.dev/db-access=true` may connect.
- **Secrets never live in values files.** They are Kubernetes Secrets mounted as files (Spring `configtree:`). Locally
  `scripts/local/up.sh` creates them; in production they are SealedSecrets (not written yet).
- **Environments.** `local` exists (k3d). `prod` (k3s on the OVH VPS, ansible) does not exist yet; see "Not there yet".

## Local environment

Needs `docker`, `k3d`, `kubectl`, `helm`, `openssl`.

| Task | Command |
|---|---|
| First start / re-run after code changes (idempotent: Secrets, platform releases, then the identity provider from `../service-idp`) | `scripts/local/up.sh` |
| Apply edits of `charts/` or `envs/` without rebuilding anything | `scripts/install.sh local` |
| Rebuild one app from its repository and roll it out (fresh image tag per build): `idp` (the auth server), `rwx`, `skills`, `pinmap` | `scripts/local/redeploy.sh <app>` |
| Reach an app's database from the host (IDE, `bootRun`) | `scripts/local/db-forward.sh <app>` |
| Open Grafana (3000, admin/admin), VictoriaMetrics (8428) and VictoriaLogs (9428) from the host; optionally Postgres (5432) | `scripts/local/ports.sh start [grafana metrics logs postgres]`, `status`, `stop` (background forwards, PID files in `scripts/local/.run/`, a taken port is left alone). The apps need no forward: `http://<rwx\|skills\|pinmap\|apps>.localhost:9000` through Traefik |
| Delete the cluster **and its data** | `scripts/local/down.sh` |

- GitHub OAuth App credentials go in `scripts/local/.env` (git-ignored, never commit):
  `GITHUB_CLIENT_ID=...` and `GITHUB_CLIENT_SECRET=...`. Callback URL: `http://localhost:9000/login/oauth2/code/github`.
  Without them everything starts but the GitHub login cannot complete.
- There is no GitOps controller: `up.sh` and `install.sh` read the working tree directly, committed or not, and apply it
  with Helm. Pushing to GitHub changes nothing in the cluster. Production will run the same `scripts/install.sh prod`
  from ansible or CI.
- The apps are sibling repositories (`../service-idp`, `../service-rwx`, ...); `up.sh` refuses to start without `../service-idp`.
- Endpoint: auth server http://localhost:9000/.well-known/openid-configuration.
- Smoke test: `curl -u m2m:m2m-secret -d grant_type=client_credentials -d scope=api http://localhost:9000/oauth2/token`
  must return an access token.

## Everyday checks

```bash
helm list -A                                       # releases and their status
kubectl -n persistence get cluster,database             # Postgres and one Database per app
kubectl -n idp get pods,ingress
kubectl -n idp logs deploy/auth-server
kubectl -n persistence get networkpolicy
```

## Troubleshooting

| Symptom | Likely cause / fix |
|---|---|
| The cluster was created when Argo CD was still used (namespace `argocd`, a `/gitsnap` mount) | `scripts/local/down.sh`, then `scripts/local/up.sh`; `helm upgrade` cannot adopt objects Argo CD owns |
| `install.sh` hangs at the Postgres step | the CNPG Cluster is not Ready: `kubectl -n persistence describe cluster postgres`; usually a missing role Secret `pg-<app>` |
| Auth server crash-loops with a DB error | the app Secret (`auth-server-db`) and the role Secret (`pg-idp` in `portal`) must hold the same password; re-run `up.sh` (it keeps existing passwords) |
| Connection to Postgres times out from an app | the app's namespace lacks the label `portal.dev/db-access=true` (NetworkPolicy drops it) |
| Edited a chart, nothing changed locally | run `scripts/install.sh local` (or `up.sh`) |
| Edited something by hand with `kubectl` and it is back after the next upgrade | Helm overwrites it; change the chart or values |
| Roll back a release | `helm rollback <release> -n <namespace>` |
| Image change not picked up | `scripts/local/redeploy.sh <app>` builds every image with its own tag (`dev-<timestamp>`), so the Deployment always changes; do not push a fixed tag by hand |

`helm uninstall` of an app removes its workload and never touches the database: the CNPG `Database` has reclaim policy
`retain` and lives in the `postgres` release.

## Not there yet

`ansible/` and the `prod` environment (`envs/prod`, run through `scripts/install.sh prod`), SealedSecret
manifests, cert-manager, observability, signing key from a Secret for the IdP. See `TODO.md` and, for the IdP, `TODO.md` of `service-idp`.

## Why there is no Argo CD (decided 2026-12-02)

Removed because it solved no problem here: one node, one environment, one operator, a handful of apps, downtime on
reboot accepted. It cost memory on a 12 GB node and brought workarounds (a snapshot git server for local runs, custom
health checks for sync waves). Bring it back when one of these becomes true: a second environment or cluster that must
match, a second person deploying (audit, no manual edits), roughly ten or more frequently released apps, a rule that CI
must not hold cluster credentials (pull model), or progressive delivery. The charts and `envs/<env>/` values need no
change for that: add Application manifests that point at them.
