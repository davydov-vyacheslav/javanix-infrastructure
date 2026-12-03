# Runbooks

| Runbook | Use it to |
|---|---|
| [infrastructure.md](infrastructure.md) | understand how the pieces fit and operate the whole platform (local today, VPS later) |
| [add-an-application.md](add-an-application.md) | give a new app its namespace, database, secrets, NetworkPolicies and Helm release |
| [publish-portal-lib-and-wire-ci.md](publish-portal-lib-and-wire-ci.md) | release the shared library chart, upgrade it in the apps, and let app repos use it and the reusable CI workflow |
| [release.md](release.md) | release auth-server, rwx, ui-widgets or portal-lib with `scripts/release.sh`: next version, tag, what the push starts |

Repository: https://github.com/davydov-vyacheslav/javanix-infrastructure (public).
