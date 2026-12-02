# Operating the infrastructure

## How it fits together

```
GitHub repo (this one)  --git-->  Argo CD (ns argocd)  --renders/applies-->  cluster
  gitops/root  = app-of-apps: one Application per component, sync waves 0 -> 1 -> 2
  gitops/envs/<env>/*.yaml = per-environment values
wave 0  sealed-secrets (kube-system), cnpg operator (cnpg-system)
wave 1  postgres (ns portal): CloudNativePG Cluster + a role and a Database per app + NetworkPolicy
wave 2  apps, each in its own namespace (auth-server -> idp)
```

- **Everything is Helm.** Apps use the library chart `charts/portal-lib` (Deployment, Service, Ingress, NetworkPolicy,
  Spring config/secret mounting). Built on GitHub, images and OCI charts in GHCR.
- **One Postgres cluster, one database and one login role per app**, reached at
  `postgres-rw.portal.svc.cluster.local:5432`. Only namespaces labelled `portal.dev/db-access=true` may connect.
- **Secrets never live in values files.** They are Kubernetes Secrets mounted as files (Spring `configtree:`). Locally
  `local/up.sh` creates them; in production they are SealedSecrets (not written yet).
- **Environments.** `local` exists (k3d). `prod` (k3s on the OVH VPS, ansible) does not exist yet; see "Not there yet".

## Local environment

Needs `docker`, `k3d`, `kubectl`, `helm`, `openssl`, `git`.

| Task | Command |
|---|---|
| First start / re-run after code changes (idempotent) | `local/up.sh` |
| Publish edits of `gitops/`, `charts/`, `authServer/chart` to the local Argo CD | `local/sync.sh` |
| Reach an app's database from the host (IDE, `bootRun`) | `local/db-forward.sh <app>` |
| Delete the cluster **and its data** | `local/down.sh` |

- GitHub OAuth App credentials go in `local/.env` (git-ignored, never commit):
  `GITHUB_CLIENT_ID=...` and `GITHUB_CLIENT_SECRET=...`. Callback URL: `http://localhost:9000/login/oauth2/code/github`.
  Without them everything starts but the GitHub login cannot complete.
- Why `sync.sh` and not Argo CD reading GitHub: the local Argo CD reads a snapshot of your *working tree* (committed or
  not) through an in-cluster git server, so you can test changes before committing or pushing. Production Argo CD reads
  this GitHub repository directly. Pushing to GitHub does **not** update the local cluster.
- Endpoints: auth server http://localhost:9000/.well-known/openid-configuration, Argo CD http://argocd.localhost:9000.
- Smoke test: `curl -u m2m:m2m-secret -d grant_type=client_credentials -d scope=api http://localhost:9000/oauth2/token`
  must return an access token.

## Everyday checks

```bash
kubectl -n argocd get applications                 # all Synced + Healthy?
kubectl -n portal get cluster,database             # Postgres and one Database per app
kubectl -n idp get pods,ingress
kubectl -n idp logs deploy/auth-server
kubectl -n portal get networkpolicy
```

## Troubleshooting

| Symptom | Likely cause / fix |
|---|---|
| `up.sh` says the cluster predates the GitOps setup | `local/down.sh`, then `local/up.sh` |
| An Application stays `Progressing` in wave 1/2 | its dependency is not healthy yet: `kubectl -n argocd describe application <name>`; check the CNPG Cluster phase |
| Auth server crash-loops with a DB error | the app Secret (`auth-server-db`) and the role Secret (`pg-idp` in `portal`) must hold the same password; re-run `up.sh` (it keeps existing passwords) |
| Connection to Postgres times out from an app | the app's namespace lacks the label `portal.dev/db-access=true` (NetworkPolicy drops it) |
| Edited a chart, nothing changed locally | run `local/sync.sh`; Argo CD only sees the snapshot |
| Edited something by hand with `kubectl` and it reverted | `selfHeal` is on; change Git instead (see [argocd.md](argocd.md)) |
| Image change not picked up | local tag `dev` is mutable: `up.sh` rebuilds, pushes and restarts the deployment |

Deleting an Application does **not** delete what it deployed (no resources-finalizer on purpose, so the database cannot
vanish by accident). Clean up by hand if you really want that.

## Not there yet

`ansible/` and the `prod` environment (`gitops/envs/prod`, a root Application pointing at the GitHub repo), SealedSecret
manifests, cert-manager, observability, signing key from a Secret for the IdP. See `TODO.md` and `authServer/TODO.md`.
