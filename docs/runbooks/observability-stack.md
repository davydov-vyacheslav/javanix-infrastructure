# Observability stack: decision (2026-12-02, not built yet)

Status: decided by the owner on 2026-12-02 (recommendation accepted). Scope of this phase (owner, 2026-12-02): metrics and logs; traces are removed for now and come back later as Tempo + Grafana (Alloy already takes OTLP; the app side is Micrometer Tracing plus an OTLP value in its chart). Metrics and logs are installed in the local k3d the same day (`envs/local/{victoria-metrics,victoria-logs,alloy}.yaml`, a step in `scripts/install.sh` that runs when an env has those files); alerts, production and `portal-lib` annotations are not built. Measured locally right after start with RWX scraped and all namespaces but kube-system and monitoring tailed: Alloy 68 Mi, VictoriaMetrics 53 Mi, VictoriaLogs 3 Mi (they grow with data). Open items: `TODO.md`. Apps emit, the platform collects (contract for apps: `service-rwx/docs/infra-contract.md` section 6).

## Decision

| Signal | Component | Why |
|---|---|---|
| Metrics | VictoriaMetrics, single-node (`victoria-metrics-single` chart) | Prometheus-compatible query and remote-write, one binary, a small fraction of Prometheus' RAM at this scale, built-in `vmui` to query |
| Logs | VictoriaLogs, single-node | One small binary, built-in UI, same operational model, lower RAM than Loki. Loki single-binary is the fallback (more mature, better with Grafana, roughly 150 to 400 MB); Alloy has `loki.write`, so switching is a change of URL and labels. (An earlier version of this page said Loki has a heavy index: wrong, Loki indexes only labels.) |
| Collector | Grafana Alloy, one Deployment pod (single node) | Scrapes metrics and tails pod logs, pushes to the two stores; discovers pods itself, so no Prometheus Operator CRDs are needed. Alloy is an OpenTelemetry Collector distribution (`otelcol.*`), so an agent plus gateway split buys nothing on one node |
| Dashboards | Grafana (owner, 2026-12-02: `vmui` is not liked) | Installed in the local k3d (`envs/local/grafana.yaml`): VictoriaMetrics as a Prometheus data source, VictoriaLogs through the `victoriametrics-logs-datasource` plugin (downloaded at pod start, needs internet). No Ingress, no persistence locally; `kubectl -n monitoring port-forward svc/grafana 3000:80`, user `admin`, password in the Secret `grafana`. No dashboards provisioned yet. Measured 136 Mi right after start, limit 256 Mi. Also needed later for traces |
| Traces | none now (owner, 2026-12-02: "for now"); later Tempo + Grafana | Tempo is mature and native to Grafana; VictoriaTraces is too young (owner decision 2026-12-02, replaces the earlier candidate). Apps will use Micrometer Tracing over OTLP, the endpoint is a chart value, so no app rewrite |

## App side: Micrometer, Actuator, logs

- Metrics: Micrometer is the API inside the app; Actuator exposes it at `/actuator/prometheus` on the management port (RWX: 8081, container-only). Both stay.
- Logs: Logback writes JSON (ECS) to stdout; Alloy tails the pods. Neither Actuator nor Micrometer is involved. The app does not know the backend.
- Traces (later): Micrometer Tracing bridged to OTLP.
- The IdP has no Actuator on purpose, so it has no metrics today (probe: `/.well-known/openid-configuration`). Metrics for it would need Actuator on a management port, as in RWX: open, owner decision.

Rejected: kube-prometheus-stack (operator, Prometheus, Alertmanager, Grafana: well over 1 GB of RAM for one node), Prometheus + Loki + Grafana by hand (three heavier services for what one node needs).

## Alternatives considered (maturity and weight)

Marks: ✅ chosen now, 🔜 chosen for later. RAM is a rough figure for one node and a small volume, from general knowledge, not measured here, except where marked "measured" (local k3d, 2026-12-02).

### Collector

| Option | Maturity | RAM | Note |
|---|---|---|---|
| ✅ Grafana Alloy | High | measured 68 Mi | Metrics, logs and OTLP in one process |
| OTel Collector (contrib) | High | 50 to 150 MB | Industry standard, vendor neutral; weaker at tailing pods through the Kubernetes API |
| Fluent Bit | Very high (CNCF graduated) | 15 to 50 MB | Logs only, lightest |
| Vector | High, owned by Datadog, future unclear | 30 to 80 MB | Strong transforms (VRL) |
| Prometheus agent mode | High | 50 to 100 MB | Metrics only |
| Promtail | End of life (March 2026) | | Do not use |
| Fluentd | Aging | 100 to 300 MB | Replaced by Fluent Bit |

### Metrics storage

| Option | Maturity | RAM | Note |
|---|---|---|---|
| ✅ VictoriaMetrics single | High | measured 53 Mi | PromQL compatible, one binary |
| Prometheus | Very high | 200 to 500 MB | The reference; heavier for one node |
| Mimir (monolithic) | High | 500 MB and up | For scale |
| Thanos | High | 300 MB and up | Add-on for many clusters |
| InfluxDB / TimescaleDB | High | 300 MB and up | Different query language |

### Logs storage

| Option | Maturity | RAM | Note |
|---|---|---|---|
| ✅ VictoriaLogs single | Medium (GA 2025) | measured 3 Mi at start, grows | One binary, LogsQL |
| Loki single binary | High | 150 to 400 MB | Fallback; label-only index |
| Elasticsearch / OpenSearch | Very high | 1 to 2 GB and up | Overkill here |
| ClickHouse based (SigNoz, HyperDX) | Medium | 1 GB and up | All signals, heavy |
| Graylog | High | 1.5 GB and up | Three components |
| Quickwit | Medium, now Datadog's, future unclear | 200 to 500 MB | For large volumes |

### Traces storage

| Option | Maturity | RAM | Note |
|---|---|---|---|
| 🔜 Tempo | High | 150 to 300 MB | Native to Grafana |
| VictoriaTraces | Low (young) | 50 to 150 MB | Jaeger compatible API |
| Jaeger v2 | High | 200 to 500 MB | Own UI, needs a store |
| Zipkin | High, fading | 100 to 300 MB | Old |

### UI, alerts, all-in-one

| Option | Maturity | RAM | Note |
|---|---|---|---|
| vmui (in VictoriaMetrics and VictoriaLogs) | Medium | 0 | Still available, replaced by Grafana for daily use |
| ✅ Grafana | Very high | measured 136 Mi | Chosen 2026-12-02 instead of waiting for traces |
| Perses | Low | 50 to 100 MB | Lighter, few integrations |
| Kibana / OpenSearch Dashboards | High | 300 to 700 MB | Only with Elasticsearch |
| vmalert (planned) | High | 20 to 50 MB | PromQL rules over VictoriaMetrics; needs Alertmanager (30 to 60 MB) for routing |
| Grafana Alerting | High | 0 (inside Grafana) | Comes with Grafana |
| kube-prometheus-stack | Very high | 1 GB and up | Rejected |
| Grafana LGTM (Loki, Grafana, Tempo, Mimir) | High | 1 GB and up | Too heavy for one node |
| SigNoz, Uptrace, OpenObserve | Medium | 300 MB to 2 GB and up | Young or heavy |

With Tempo and Grafana added the total is about 600 to 900 MB; revisit the 600 MB budget below when traces start.

## Footprint on the 8 GB node (estimates, measure before and after)

These are expected orders of magnitude for a handful of apps, not measurements; the TODO item "measure RAM" stays. Budget for the whole stack: at most about 600 MB resident, with memory limits set on every pod.

| Component | Expected RAM |
|---|---|
| VictoriaMetrics single | 100 to 200 MB |
| VictoriaLogs single | 100 to 200 MB |
| Alloy | 100 to 200 MB |
| Grafana (only if added) | 150 to 250 MB |

Already on the node: k3s, CNPG (one instance), the IdP, RWX (limit 768 Mi), Sealed Secrets, and the later pinmap (provisional limit 352 Mi, with its own tiles nginx) and skills. Retention is the other lever: start with 15 days of metrics and 7 days of logs, check disk after a week.

## How scraping works today

Alloy lists pods through the Kubernetes API and keeps those that have a container port named `management` (what `portal-lib` `extraPorts` creates), then scrapes `<pod ip>:<port>/actuator/prometheus` directly. The management port has no Service and no Ingress on purpose: metrics, `info` and health details must not be public. Only the namespace in the app's `networkPolicy.monitoringNamespaceLabels` can reach it. `kubectl port-forward` is only for a human peeking by hand.

Logs: Alloy tails the pods through the Kubernetes API (no hostPath, works in a Deployment) and pushes to VictoriaLogs' Loki endpoint, with the labels `namespace`, `pod`, `container`, `app`. JSON (ECS) lines arrive as text; read them in LogsQL with `| unpack_json`. Quick look: `kubectl -n monitoring port-forward svc/victoria-logs 9428:9428`, then open `http://localhost:9428/select/vmui` or `curl localhost:9428/select/logsql/query -d 'query={namespace="rwx"} | unpack_json | log.level:in(WARN,ERROR)'`.

Log cleanup (2026-12-02): VictoriaLogs unpacks JSON lines into fields, and without a hint stores `missing _msg field; see ...` as the message of every JSON line whose message is not named `_msg` (CNPG and other Go apps use `msg`, ECS uses `message`). Alloy's `loki.write` therefore sends the header `VL-Msg-Field: message,msg,log.message`, and a `loki.process` stage drops blank lines (Spring banner padding). The banner itself is app config (`spring.main.banner-mode=off`), not platform.

Grafana keeps no state (no persistence): dashboards are code, provisioned from `envs/<env>/grafana.yaml` (community dashboards by `gnetId` with a pinned revision, own ones as JSON later). Edit in the UI to experiment, then export the JSON into the repo; unsaved UI edits vanish with the pod. The JVM (Micrometer) dashboard selects by the `application` label, which Alloy copies from the pod label `app.kubernetes.io/name`.

What is scraped (2026-12-02, local k3d): pods with a port named `management` (apps: RWX, skills, pinmap, auth server; `/actuator/prometheus`; the keep-list of Alloy names metrics, not apps, so a new app needs no change there), the CNPG exporter (pod port `metrics`, 9187, pods with `cnpg.io/cluster`; the postgres chart's NetworkPolicy lets the monitoring namespace in), and Traefik (`kube-system`, port `metrics`, 9100). Alloy sets the `application` label (from `app.kubernetes.io/name`) on app metrics. Logs carry `namespace`, `pod`, `container` and `app` (the container name, overridden by `app.kubernetes.io/name`): `app` is the service name, so `{app="auth-server"}` separates services. Also scraped: the kubelet (`:10250`, the Alloy ClusterRole has `nodes/metrics`): cAdvisor for CPU, working-set memory, memory limit, network bytes of containers and `machine_*`, and `/metrics/resource` for CPU and memory of the node itself; plus the CNPG operator (`cnpg-system`, port `metrics`, 8080). **Keep-lists:** every scrape goes through a `prometheus.relabel` with a `keep` regex of metric names that a dashboard (or later an alert) uses; the rest is dropped before it is stored (the first version stored about 2,400 series, the Go runtime metrics of three components, all 270 Postgres settings and 150 Spring Security filter-chain counters; with keep-lists about 800). When a new panel needs a metric, add its name to the `keep` regex of that job in `envs/local/alloy.yaml`. The management scrape uses `honor_labels = true`: the apps emit their own `application` tag, and without it every series would exist twice (`exported_application`). Local VictoriaMetrics: about 800 series; its memory limit was raised to 384 Mi earlier (it sat at 89% of 256 Mi).

Dashboards (Grafana folder Portal, all from `envs/local/`): Portal overview (home: health of auth server, RWX, Skill Tree, Pin-map, PostgreSQL and Traefik, traffic and latency per service, JVM, Hikari, database size, errors in logs; node CPU and memory used of total; CPU and memory by namespace and by workload, where the workload name is derived from the pod name in PromQL, plus memory against the limit; the database panels filter `datname` by the list `idp|rwx|skills|pinmap`, the health row has one tile per app with `up{application="..."}`: a new app adds its name to both), Logs by service (an Explore-like view: a Service multi-select filled from the `app` values of the dashboard time range (default 24 hours: a service that logged nothing in the range is not in the list), a free-text filter, volume by service and one log panel; Grafana Explore stays available for anything else), JVM (Micrometer: vendored from grafana.com 4701 revision 10 into `dashboards/jvm-micrometer.json` and trimmed: no memory pools, class loading, garbage collection, buffer pools, non-heap, file descriptor, thread-state, process-memory or thread-pool panels; request rate and 5xx are one panel; rates use `[5m]` because the scrape interval is 60 s), PostgreSQL (`dashboards/cnpg.json`, own, 13 panels instead of the community 20417: up, connections against max, last backup age, failed WAL archivals, transactions, longest transaction, size, cache hit ratio, deadlocks, operator reconciles) and Traefik (17346, pinned revision). The variable query of the logs dashboard needs `limit` as a string (the plugin's Go struct).

Auth server Actuator (2026-12-02, owner asked for the IdP in the dashboards; this replaces the earlier "no Actuator, footprint" decision): only `prometheus`, on a container-only management port. Two traps: the default `management.server.port` must be `0` (AOT, see `CLAUDE.md`), and `SecurityConfig.managementChain` must permit `/actuator/**`.

## Consequence for portal-lib: annotations, not a ServiceMonitor

The earlier TODO planned one shared `ServiceMonitor` in `portal-lib`. With Alloy there is no Prometheus Operator, so the CRD does not exist. Instead `portal-lib` adds pod annotations when a value is set (proposal: `metrics.port` and `metrics.path`, default `/actuator/prometheus`; annotations `portal.dev/scrape: "true"`, `portal.dev/scrape-port`, `portal.dev/scrape-path`), and Alloy's discovery rules select on them. The NetworkPolicy side already exists in `portal-lib` 0.2.0: `networkPolicy.monitoringNamespaceLabels` lets the monitoring namespace reach the `extraPorts`. The management port of RWX (8081, container-only) is already in place.

## Build order

1. Namespace `monitoring` with its label, in `scripts/install.sh` before the apps; memory limits on every pod; off by default in `local` k3d (a flag), because it is heavy.
2. Alloy plus VictoriaMetrics: scrape RWX and the IdP; set `networkPolicy.monitoringNamespaceLabels` in their values.
3. VictoriaLogs and Alloy log tailing; check that no secret reaches the logs (ECS JSON, apps already promise this).
4. Alerts (vmalert is a small extra): CNPG backup age (needs backups first, they are not configured), certificate expiry, IdP down, pod restarts and OOM, node disk and the Postgres volume. Notification channel is an open owner question.
5. Measure RAM and disk, fix retention, record the numbers here.
