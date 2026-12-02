# TODO (infrastructure)

Platform-level open items. The IdP has its own list in `authServer/TODO.md`.

## Observability (added 2026-12-02 at the request of proj-rwx)

Nothing observes the cluster yet. Apps emit, the platform collects; this item decides and builds the collecting side.

- [ ] Decide the stack and its footprint on the single 8 GB node (the hard limit) (Prometheus + Loki + Grafana, or a lighter option such as VictoriaMetrics/Alloy); measure RAM before choosing. Not part of any app chart.
- [ ] Metrics: apps expose Prometheus on a separate management port (proj-rwx: 8081, `/actuator/prometheus`, never behind the ingress). Provide one shared `ServiceMonitor` (and a dashboard ConfigMap convention) in `charts/portal-lib`, so apps do not ship their own; proj-rwx is deleting its own from its chart for this reason. NetworkPolicy: allow the monitoring namespace (label, e.g. `monitoring`) to reach the management port.
- [ ] Logs: apps write JSON to stdout; choose the collector and retention.
- [ ] Traces: optional OTLP endpoint (apps take it as a value); decide whether a collector is deployed at all.
- [ ] Alerts: CNPG backup age and failed backups, certificate expiry, IdP down (probe `/.well-known/openid-configuration`), pod restarts/OOM, disk of the node and the Postgres volume.
- [ ] Argo CD: add the stack as an Application in `gitops/root` (before the apps in the sync waves), with its own namespace and the labels above; keep it out of `local` k3d by default if it is too heavy.
- [ ] Document the contract in `docs/` (what an app must emit, what the platform provides) so proj-rwx and proj-skill follow it.

## portal-lib gaps (added 2026-12-02 at the request of proj-rwx)

portal-lib 0.1.0 has no knobs that proj-rwx needs; proj-rwx runs on a fallback until they exist.

- [x] (done in portal-lib 0.2.0, 2026-12-02) `probes.port`: probes can only target the container's HTTP port. proj-rwx serves health and Prometheus metrics on a separate management port (8081, never behind the ingress), so it cannot use it and currently probes `/actuator/health` on 8080 and runs without a metrics endpoint.
- [x] (done in 0.2.0, `extraPorts`; the ServiceMonitor itself is still open above) Extra container/Service ports (the management port above), so the shared ServiceMonitor from the observability item can scrape it.
- [x] (done in 0.2.0) `strategy` (Recreate vs RollingUpdate): proj-rwx wants Recreate (one replica, Phase 10 scheduler and the in-memory rate limiter cannot overlap); today it gets the library's RollingUpdate.
- [x] (done in 0.2.0, per-probe `path`) Separate startup/readiness/liveness paths (`/actuator/health/liveness`, `/readiness`); today one `probes.path` serves all three.
- [ ] Publish portal-lib as an OCI chart (the workflow publishes whatever `version` is in `charts/portal-lib/Chart.yaml` on merge to main; first release and making the package public: `docs/runbooks/publish-portal-lib-and-wire-ci.md`) (`oci://ghcr.io/davydov-vyacheslav/charts`); proj-rwx builds the dependency from a local tarball (`deploy/ci/portal-lib-local.sh`) until then.
