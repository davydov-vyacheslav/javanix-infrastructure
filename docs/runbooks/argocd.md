# Using Argo CD here

The model: **Git is the truth, Argo CD makes the cluster match it.** One hand-applied Application, `root`
(`local/root-app.yaml`), renders `gitops/root`, which creates one Application per component. All of them have
`automated: {prune: true, selfHeal: true}`: a change in Git is applied by itself and manual `kubectl` edits are reverted.

## Open it

```bash
open http://argocd.localhost:9000          # user: admin
kubectl -n argocd get secret argocd-initial-admin-secret -o jsonpath='{.data.password}' | base64 -d
```

The `argocd` CLI is not required; everything below also works with `kubectl`.

## Look

```bash
kubectl -n argocd get applications                       # SYNC STATUS and HEALTH per app
kubectl -n argocd describe application auth-server       # events, last sync result, what is out of sync
kubectl -n argocd get application auth-server -o jsonpath='{.status.operationState.message}{"\n"}'
```

## Change something (the normal way)

1. Edit under `gitops/`, `charts/` or `authServer/chart`.
2. **Local:** `local/sync.sh` (publishes the working tree), Argo CD applies within seconds.
   **Production:** commit and push to `main`; Argo CD polls GitHub (about every 3 minutes) or refresh it (below).

Image versions: local uses the mutable tag `dev`. For production CI should bump an immutable tag in
`gitops/envs/<env>/<app>.yaml`; that commit is the deployment.

## Refresh, sync, pause

```bash
# re-read Git now
kubectl -n argocd annotate application auth-server argocd.argoproj.io/refresh=hard --overwrite
# force a sync (when auto-sync is paused or has given up after 5 retries)
kubectl -n argocd patch application auth-server --type merge -p '{"operation":{"sync":{}}}'
# pause auto-sync to experiment with kubectl; remember that Git wins again once you resume
kubectl -n argocd patch application auth-server --type merge -p '{"spec":{"syncPolicy":{"automated":null}}}'
```

Resume by restoring the policy: re-sync the `root` Application (`refresh=hard`), which re-renders it from
`gitops/root/templates/applications.yaml`.

## Roll back

Revert the commit in Git (`git revert <sha>`, push; locally `sync.sh`). Do not use the UI's rollback with auto-sync on:
it is reverted at once.

## Sync waves and health

`sealed-secrets` and `cnpg` are wave 0, `postgres` wave 1, apps wave 2. The waves only hold back the next wave because
of the custom health checks in `local/argocd-values.yaml` (for `argoproj.io/Application` and the CNPG `Cluster` and
`Database`). **Copy them to the production Argo CD values**, or waves will not wait.

## Adding or removing an Application

See [add-an-application.md](add-an-application.md). Removing: delete its block in `gitops/root/templates/applications.yaml`;
`prune` removes the child Application object but, with no finalizer, **leaves its workload running** and never touches the
database. Delete the namespace by hand if the app is really gone, and decide separately about its database (the CNPG
`Database` has reclaim policy `retain`).

## Typical problems

| Message | Meaning |
|---|---|
| `ComparisonError` / chart render failed | the chart does not render: `helm template` it locally with the env values file |
| `OutOfSync` right after sync | a field is changed by a controller; add `ignoreDifferences` rather than disabling selfHeal |
| `repository not found` locally | `local/sync.sh` has not run, or the git-server pod is down: `kubectl -n gitops get pods` |
| Wave never proceeds | the previous wave's Application is not `Healthy`; `describe` it |
