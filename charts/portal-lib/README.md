# portal-lib

Library chart (renders nothing on its own). An application chart depends on it and calls three templates:

```yaml
# Chart.yaml of the app
dependencies:
  - name: portal-lib
    version: 0.3.0
    repository: oci://ghcr.io/davydov-vyacheslav/charts   # file://../../charts/portal-lib inside this repo
```

```yaml
# templates/workload.yaml of the app
{{ include "portal-lib.deployment" (dict "context" . "env" (include "myapp.env" .)) }}
---
{{ include "portal-lib.service" . }}
---
{{ include "portal-lib.ingress" . }}
```

`portal-lib.deployment` takes a dict: `context` (required, the root `.`) and optional YAML fragments `env` (list of
EnvVar), `volumes`, `volumeMounts`, plus `podAnnotations` (a map, e.g. a config checksum). Names: the release name is
the name of every object; the container is named after the chart.

## Values the app provides

| Key | Default | Meaning |
|---|---|---|
| `image.repository`, `image.tag`, `image.pullPolicy` | tag: `Chart.appVersion`, `IfNotPresent` | |
| `replicaCount` | `1` | |
| `containerPort` | `8080` | the container's HTTP port |
| `probes.path` | required | HTTP path for the three probes |
| `probes.port` | `http` | port name or number the probes use (e.g. a management port) |
| `probes.startup` / `.readiness` / `.liveness` | see `_deployment.tpl` | overrides merged over the defaults (`periodSeconds`, `failureThreshold`, ...); each may set its own `path` |
| `strategy` | library default (RollingUpdate) | the Deployment `strategy`, e.g. `{type: Recreate}` |
| `extraPorts` | none | list of `{name, port, internal}`: container ports, and Service ports unless `internal: true` |
| `resources` | none | |
| `runAsUser` | `10001` | the image must run as this numeric user |
| `tmpSize` | `64Mi` | size of the `emptyDir` on `/tmp` (the root filesystem is read-only) |
| `shutdownDelaySeconds` | `5` | `preStop` sleep, so the ingress stops routing to a terminating pod first |
| `service.port` | `80` | |
| `ingress.enabled`, `.host`, `.className`, `.annotations`, `.tls.enabled`, `.tls.secretName`, `.tls.clusterIssuer` | disabled | `clusterIssuer` adds the cert-manager annotation |

Two more templates:

- `portal-lib.networkpolicy` (root context): renders when `networkPolicy.enabled`. Ingress only: the ingress controller's namespace (`networkPolicy.ingressControllerNamespaceLabels`, default kube-system) reaches the app port; `networkPolicy.appClientsNamespaceLabels`, if set, also reaches the app port (other apps calling this one in-cluster, e.g. the IdP's token endpoint); `networkPolicy.monitoringNamespaceLabels`, if set, reaches the `extraPorts`. Extra ports are never open to the ingress controller.
- Spring convention (`_spring.tpl`): `portal-lib.springEnv` (the pointer to `/config`), `portal-lib.springVolumeMounts` (`/config`, `/secrets`) and `portal-lib.springVolumes`, which projects Secret keys as files named after the Spring property, for `configtree:`. See the header of `_spring.tpl` for the argument shape; authServer is the example.
- Standard app wrappers (`_spring.tpl`), for apps with a database and an OIDC client of the portal IdP (skills, rwx):
  - `portal-lib.springAppEnv` (root context): `springEnv` plus `MANAGEMENT_SERVER_PORT` (from the `extraPorts` entry named `management`) and, only when `javaOpts` is set, `JAVA_TOOL_OPTIONS` (empty keeps the image's flags).
  - `portal-lib.springAppVolumes` (`dict "context" . "prefix" "<app>"`): `springVolumes` with the database Secret (`database.existingSecret`: `username`, `password` as `spring.datasource.*`) and the IdP client Secret (`auth.idp.existingSecret`: `client-secret` as `<prefix>.auth.idp.client-secret`).
  - Call sites: `"env" (include "portal-lib.springAppEnv" .)` and `"volumes" (include "portal-lib.springAppVolumes" (dict "context" . "prefix" "skills"))`.

Every pod gets: non-root, read-only root filesystem, no capabilities, `RuntimeDefault` seccomp, no service account
token.
