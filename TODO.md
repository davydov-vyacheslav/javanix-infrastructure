# TODO (infrastructure)

Platform-level open items. The IdP has its own list in `authServer/TODO.md`.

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
- [ ] RWX JVM footprint (found 2026-12-03 on the dashboards): the pod holds about 440 MiB (limit 768 MiB, request 512 MiB) with only about 70 MiB of heap in use. Its only flag is `-XX:MaxRAMPercentage=70`; nothing bounds code cache, metaspace, GC or thread stacks. The IdP, tuned with `-Xmx96m`, SerialGC, `TieredStopAtLevel=1` and code cache/metaspace caps (see `authServer/Dockerfile`), sits at about 140 MiB. Recommend to proj-rwx a bounded flag set (target about 200 to 250 MiB, e.g. `-Xmx` 128 to 192m, a lower-footprint GC, caps on metaspace and code cache), measured under its real load; then lower its memory request/limit. RWX lives in its own repo.
- [ ] Install: add the stack to `scripts/install.sh` (before the apps), with its own namespace and the labels above; keep it out of `local` k3d by default if it is too heavy.
- [ ] Document the contract in `docs/` (what an app must emit, what the platform provides) so proj-rwx and proj-skill follow it.

## portal-lib gaps (added 2026-12-02 at the request of proj-rwx)

portal-lib 0.1.0 has no knobs that proj-rwx needs; proj-rwx runs on a fallback until they exist.

- [x] (done in portal-lib 0.2.0, 2026-12-02) `probes.port`: probes can only target the container's HTTP port. proj-rwx serves health and Prometheus metrics on a separate management port (8081, never behind the ingress), so it cannot use it and currently probes `/actuator/health` on 8080 and runs without a metrics endpoint.
- [x] (done in 0.2.0, `extraPorts`; the ServiceMonitor itself is still open above) Extra container/Service ports (the management port above), so the shared ServiceMonitor from the observability item can scrape it.
- [x] (done in 0.2.0) `strategy` (Recreate vs RollingUpdate): proj-rwx wants Recreate (one replica, Phase 10 scheduler and the in-memory rate limiter cannot overlap); today it gets the library's RollingUpdate.
- [x] (done in 0.2.0, per-probe `path`) Separate startup/readiness/liveness paths (`/actuator/health/liveness`, `/readiness`); today one `probes.path` serves all three.
- [ ] Publish portal-lib as an OCI chart (the workflow publishes whatever `version` is in `charts/portal-lib/Chart.yaml` on merge to main; first release and making the package public: `docs/runbooks/publish-portal-lib-and-wire-ci.md`) (`oci://ghcr.io/davydov-vyacheslav/charts`); proj-rwx builds the dependency from a local tarball (`deploy/ci/portal-lib-local.sh`) until then.
