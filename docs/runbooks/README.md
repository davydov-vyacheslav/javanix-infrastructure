# Runbooks

| Runbook | Use it to |
|---|---|
| [infrastructure.md](infrastructure.md) | understand how the pieces fit and operate the whole platform (local today, VPS later) |
| [add-an-application.md](add-an-application.md) | give a new app its namespace, database, secrets, NetworkPolicies and Helm release |
| [publish-portal-lib-and-wire-ci.md](publish-portal-lib-and-wire-ci.md) | release the shared library chart, upgrade it in the apps, and let app repos use it and the reusable CI workflow |
| [app-ci.md](app-ci.md) | adopt or change the reusable CI workflow of the apps (`app-ci.yml`, inputs, order of pushing, first-run checklist) |
| [shared-copies.md](shared-copies.md) | check that the security and common code copied in skills, pinmap and rwx has not drifted (`scripts/check-shared-copies.sh`) |
| [publish-java-libs.md](publish-java-libs.md) | release the shared Java libraries (`shared/`) to the static Maven repository on GitHub Pages, and use them from an app |
| [release.md](release.md) | release idp (the identity provider), rwx, skills, pinmap, ui-widgets, the shared Java libraries or portal-lib with `scripts/release.sh`: next version, tag, what the push starts |

Repository: https://github.com/davydov-vyacheslav/javanix-infrastructure (public).
