# javanix-infrastructure

Infrastructure for a personal **portal** of several web apps with single sign-on: one single-node k3s cluster on an
OVH VPS, everything packaged with Helm and installed with one script (`scripts/install.sh`). This repository holds the
platform (database, shared charts, per-environment values, local environment) and the docs to run it. The apps
themselves, the identity provider included ([`service-idp`](https://github.com/javanix-portal/service-idp)), live in their own repositories.

**Status:** the local environment (k3d) works end to end. Production (VPS, Ansible, TLS, sealed secrets,
observability) is not built yet; see [TODO.md](TODO.md).

![containers](docs/architecture/portal-c4-containers.png)

## What is in here

| Path | Purpose |
|---|---|
| [`charts/portal-lib/`](charts/portal-lib/README.md) | Library chart shared by all app charts: hardened Deployment, Service, Ingress, NetworkPolicy, Spring config and secret mounting. Published to GHCR as an OCI chart. |
| [`charts/postgres/`](charts/postgres) | CloudNativePG cluster, with one database and one login role per app, and its NetworkPolicy. |
| [`envs/`](envs) | Per-environment values of the platform (`envs/<env>/`). An app's own local values are in its repository (`deploy/local/values-local.yaml`). |
| [`shared/`](shared/README.md) | The shared Java libraries of the portal apps, one per purpose (`javanix-common-identity`, `-web`, `-testkit`), published as a static Maven repository on GitHub Pages ([runbook](docs/runbooks/publish-java-libs.md)). |
| [`scripts/`](scripts) | `install.sh <env>`: the platform with plain Helm, in order. Used locally and later in production. `release.sh <product> <major\|minor\|patch>`: next version and the tag that releases a product ([runbook](docs/runbooks/release.md)). `check-shared-copies.sh`: guard against drift of the code copied in the three apps ([runbook](docs/runbooks/shared-copies.md)). |
| [`local/`](local) | Local environment scripts: k3d cluster, local secrets, `redeploy.sh <app>` (build and roll out one app from its repository, the identity provider included), database forward. |
| [`docs/`](docs) | [Architecture diagrams](docs/architecture/README.md) (C4) and [runbooks](docs/runbooks/README.md). |
| [`.github/`](.github) | CI: chart checks, security scans, portal-lib and Java library publishing, and the reusable workflows of the apps: `app-ci.yml` (the whole app pipeline, [guide](docs/runbooks/app-ci.md)) and `chart-static.yml`. Its shared scripts are in `scripts/ci/`. |

## Design in short

- **Isolation per app:** own namespace, own chart, own database and credentials. Only the Postgres cluster is shared,
  reachable at `postgres-rw.persistence.svc.cluster.local`, and only from namespaces labelled `portal.dev/db-access=true`.
- **Install:** `scripts/install.sh <env>` runs `helm upgrade --install` in order (operators, then Postgres, then monitoring); the apps are deployed from their own repositories.
  No GitOps controller; see the [infrastructure runbook](docs/runbooks/infrastructure.md) for why and when to add one.
- **Secrets** are Kubernetes Secrets mounted as files, never env vars or values. Production will use Sealed Secrets.
- **Images and charts** are built on GitHub and stored in GHCR.

## Quick start (local)

Needs `docker`, `k3d`, `kubectl`, `helm`, `openssl`. The apps are sibling repositories in one workspace directory
(`../service-idp`, `../service-rwx`, ...); `up.sh` needs at least `../service-idp`.

```bash
# optional, for the real GitHub login: local/.env (git-ignored)
#   GITHUB_CLIENT_ID=...
#   GITHUB_CLIENT_SECRET=...      OAuth App callback: http://localhost:9000/login/oauth2/code/github
local/up.sh        # cluster, Secrets, scripts/install.sh local (Postgres, monitoring), then the auth server
                   # built from ../service-idp; re-run it after editing charts/ or envs/
local/redeploy.sh idp   # after editing ../service-idp: rebuild its image and roll it out (also rwx, skills, pinmap)
local/down.sh      # delete the cluster and its data

curl -u m2m:m2m-secret -d grant_type=client_credentials -d scope=api http://localhost:9000/oauth2/token
```

Auth server: <http://localhost:9000/.well-known/openid-configuration>.
Local runs on plain HTTP on purpose. Scripts apply your working tree as it is; pushing to GitHub changes nothing in the
cluster. Details in the [infrastructure runbook](docs/runbooks/infrastructure.md).

## Documentation

- [Runbooks](docs/runbooks/README.md): operating the platform, adding an application, releasing products (`scripts/release.sh`).
- [Architecture](docs/architecture/README.md): C4 context and container diagrams.
- The identity provider: [service-idp](https://github.com/javanix-portal/service-idp) (README: configuration, footprint measurements, operations; TODO.md: open work; its own version and releases).
- Open work of the platform: [TODO.md](TODO.md).

## Development

The apps are built and tested in their own repositories (the identity provider: `./mvnw test` in `service-idp`).
CI of this repository runs on every push and pull request: Helm lint and schema validation, shell syntax, workflow
lint, and the [security workflow](.github/workflows/security.yml) (secret scan, manifest scan, CodeQL).
Contributors working with Claude Code: see [CLAUDE.md](CLAUDE.md).

## License

GNU Affero General Public License v3.0 or later, see [LICENSE](LICENSE).
