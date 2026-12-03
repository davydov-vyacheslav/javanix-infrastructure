# Architecture diagrams

`portal-c4.drawio` (open with draw.io / diagrams.net) has two pages in the C4 notation:

1. **C4 L1 - System Context**: the portal, its users and the external systems.
   ![context](portal-c4-context.png)
2. **C4 L2 - Containers**: the infrastructure and main components inside the single-node k3s cluster, grouped by
   Kubernetes namespace (`persistence` holds the shared PostgreSQL, `portal-apps` the local apps.json), including `monitoring` (Alloy, VictoriaMetrics, VictoriaLogs; Grafana + Tempo planned). Solid = exists, dashed and faded = planned.
   ![containers](portal-c4-containers.png)

The PNGs are exports of the two pages; edit the `.drawio` file and re-export when the architecture changes.
