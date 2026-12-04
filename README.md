# javanix-infrastructure

Infrastructure for a personal **portal** of several web apps with single sign-on: one single-node k3s cluster on an
OVH VPS, everything packaged with Helm and installed with one script (`scripts/install.sh`). This repository holds the
platform (identity provider, database, shared charts, per-environment values, local environment) and the docs to run it. The apps
themselves live in their own repositories.

**Status:** the local environment (k3d) works end to end. Production (VPS, Ansible, TLS, sealed secrets,
observability) is not built yet; see [TODO.md](TODO.md).

![containers](docs/architecture/portal-c4-containers.png)

## What is in here

| Path | Purpose |
|---|---|
| [`authServer/`](authServer/README.md) | OIDC identity provider: Spring Authorization Server, GitHub as the only upstream login, PostgreSQL. Includes its Helm chart. |
| [`charts/portal-lib/`](charts/portal-lib/README.md) | Library chart shared by all app charts: hardened Deployment, Service, Ingress, NetworkPolicy, Spring config and secret mounting. Published to GHCR as an OCI chart. |
| [`charts/postgres/`](charts/postgres) | CloudNativePG cluster, with one database and one login role per app, and its NetworkPolicy. |
| [`envs/`](envs) | Per-environment values (`envs/<env>/`). |
| [`shared/`](shared/README.md) | The shared Java libraries of the portal apps, one per purpose (`javanix-common-identity`, `-web`, `-testkit`), published as a static Maven repository on GitHub Pages ([runbook](docs/runbooks/publish-java-libs.md)). |
| [`scripts/`](scripts) | `install.sh <env>`: the platform with plain Helm, in order. Used locally and later in production. `release.sh <product> <major\|minor\|patch>`: next version and the tag that releases a product ([runbook](docs/runbooks/release.md)). `check-shared-copies.sh`: guard against drift of the code copied in the three apps ([runbook](docs/runbooks/shared-copies.md)). |
| [`local/`](local) | Local environment scripts: k3d cluster, local secrets, database forward. |
| [`docs/`](docs) | [Architecture diagrams](docs/architecture/README.md) (C4) and [runbooks](docs/runbooks/README.md). |
| [`.github/`](.github) | CI: chart checks, security scans, portal-lib and Java library publishing, and the reusable workflows of the apps: `app-ci.yml` (the whole app pipeline, [guide](docs/runbooks/app-ci.md)) and `chart-static.yml`. Its shared scripts are in `scripts/ci/`. |

## Design in short

- **Isolation per app:** own namespace, own chart, own database and credentials. Only the Postgres cluster is shared,
  reachable at `postgres-rw.persistence.svc.cluster.local`, and only from namespaces labelled `portal.dev/db-access=true`.
- **Install:** `scripts/install.sh <env>` runs `helm upgrade --install` in order (operators, then Postgres, then apps).
  No GitOps controller; see the [infrastructure runbook](docs/runbooks/infrastructure.md) for why and when to add one.
- **Secrets** are Kubernetes Secrets mounted as files, never env vars or values. Production will use Sealed Secrets.
- **Images and charts** are built on GitHub and stored in GHCR.

## Quick start (local)

Needs `docker`, `k3d`, `kubectl`, `helm`, `openssl`.

```bash
# optional, for the real GitHub login: local/.env (git-ignored)
#   GITHUB_CLIENT_ID=...
#   GITHUB_CLIENT_SECRET=...      OAuth App callback: http://localhost:9000/login/oauth2/code/github
local/up.sh        # cluster, Secrets, image build, then scripts/install.sh local (Postgres, auth server)
                   # re-run it after editing charts/, envs/ or authServer/
local/down.sh      # delete the cluster and its data

curl -u m2m:m2m-secret -d grant_type=client_credentials -d scope=api http://localhost:9000/oauth2/token
```

Auth server: <http://localhost:9000/.well-known/openid-configuration>.
Local runs on plain HTTP on purpose. Scripts apply your working tree as it is; pushing to GitHub changes nothing in the
cluster. Details in the [infrastructure runbook](docs/runbooks/infrastructure.md).

## Documentation

- [Runbooks](docs/runbooks/README.md): operating the platform, adding an application, releasing products (`scripts/release.sh`).
- [Architecture](docs/architecture/README.md): C4 context and container diagrams.
- [authServer/README.md](authServer/README.md): configuration, footprint measurements, operations.
- Open work: [TODO.md](TODO.md) (platform) and [authServer/TODO.md](authServer/TODO.md).

## Development

```bash
cd authServer && ./mvnw test      # needs Docker (Testcontainers starts postgres:17-alpine)
```

CI runs on every push and pull request: Helm lint and schema validation, shell syntax, and the
[security workflow](.github/workflows/security.yml) (secret scan, dependency, image and manifest scans, CodeQL).
Contributors working with Claude Code: see [CLAUDE.md](CLAUDE.md).

## License

GNU Affero General Public License v3.0 or later, see [LICENSE](LICENSE).
