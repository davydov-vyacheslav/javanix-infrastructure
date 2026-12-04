# Publishing the shared Java libraries

The libraries are in [`shared/`](../../shared/README.md) (`javanix-common-identity`, `javanix-common-web`,
`javanix-common-testkit`). A tag `javanix-common-<name>-vX.Y.Z` publishes one of them to a **static Maven repository on the
GitHub Pages of this repository**: the branch `gh-pages`, the folder `maven/`. Why this way: [the decision](../decisions/shared-java-library.md).

```
https://davydov-vyacheslav.github.io/javanix-infrastructure/maven
```

Anyone can read it without credentials. The only credential involved is the workflow's own `GITHUB_TOKEN`.

## First release (once; done on 2026-12-04: the three libraries are at 0.1.0 and the site is live)

The branch `gh-pages` does not exist until the first publish, and GitHub Pages can only be switched on for a branch that
exists. So:

1. Make sure `shared/` and the two workflows (`publish-java-libs.yml`, `java-libs-ci.yml`) are on `main` and the CI run of
   `java-libs-ci.yml` is green (Actions tab).
2. Release the first library (the three are independent, any order):
   ```
   scripts/release.sh javanix-common-identity minor        # 0.0.0 -> 0.1.0, asks to confirm; -n for a dry run
   scripts/release.sh javanix-common-web minor
   scripts/release.sh javanix-common-testkit minor
   ```
   Each pushes an annotated tag; the workflow `publish-java-libs` builds and tests that library, creates the orphan branch
   `gh-pages` if needed, publishes into `maven/`, writes `index.html` and pushes.
3. Settings, Pages: **Source: Deploy from a branch**, branch `gh-pages`, folder `/ (root)`. The first deployment takes a
   minute or two.
4. Check it:
   ```
   curl -fsS https://davydov-vyacheslav.github.io/javanix-infrastructure/maven/com/javanix/portal/javanix-common-identity/maven-metadata.xml
   curl -fsSI https://davydov-vyacheslav.github.io/javanix-infrastructure/maven/com/javanix/portal/javanix-common-identity/0.1.0/javanix-common-identity-0.1.0.pom
   ```
   and open the root URL (the index page lists every artifact and its versions).

If the workflow fails: the Actions log says which step; the tag can be removed (`git push origin :refs/tags/<tag>` and
`git tag -d <tag>`) and made again after the fix, because nothing was published before the last step.

## Release 0.1.1 (the fixes found by the skills pilot)

What changed and why: [shared/README.md, Release notes](../../shared/README.md). Which libraries to tag: **identity and testkit**.
`javanix-common-web` is unchanged (the stray file that was removed from its sources was never compiled, the jar is identical), so it
stays at 0.1.0.

```
# on main, clean tree, CI of shared/ green
scripts/release.sh javanix-common-identity patch -n     # dry run: 0.1.0 -> 0.1.1
scripts/release.sh javanix-common-identity patch
scripts/release.sh javanix-common-testkit patch
```

Check the two new versions in `maven-metadata.xml` on the site, then bump the pins of the wired apps: `javanix-common-identity` and
`javanix-common-testkit` to 0.1.1 in their `libs.versions.toml` (the web library stays at 0.1.0). Two visible effects in an app after
the bump: its Testcontainers tests run on PostgreSQL 17 (the platform's major; an app that wants another image sets
`portal.testkit.postgres-image`), and a frozen ArchUnit store written by an app's own copy of the rules must be regenerated once
(see [shared/README.md](../../shared/README.md), "The ArchUnit rules and frozen stores"; an empty store needs nothing).

## Every later release

`scripts/release.sh <library> <major|minor|patch>`. The tag must be on `main`. **A published version is immutable**: the
workflow refuses a version that already exists in the repository. A mistake is fixed by the next patch version; a bad
version is removed by hand from the `gh-pages` branch (delete its folder and the line in `maven-metadata.xml`) and must
never be reused. Releases queue (one publisher at a time) and the push retries when another release pushed first.

## Use a library in an app

```kotlin
repositories {
    mavenCentral()
    maven { url = uri("https://davydov-vyacheslav.github.io/javanix-infrastructure/maven") }
}
dependencies {
    implementation("com.javanix.portal:javanix-common-identity:0.1.0")
}
```

Pin the exact version (in `gradle/libs.versions.toml`). The app's Docker and CI builds resolve from the URL, no token and no
build secret. What each library gives and the properties it reads: [shared/README.md](../../shared/README.md).

**Co-development** without publishing: in the app's `settings.gradle.kts` (never committed)
```kotlin
includeBuild("../infrastructure/shared")
```
Gradle substitutes `com.javanix.portal:javanix-common-*` by the projects of that build whatever version the app asks for (tried:
an app resolved all three from the included build with an empty Maven repository).

## Wiring an app to the libraries (recipe proved on service-skills, 2026-12-04)

The pilot was `service-skills` (change `shared-libraries` in its `docs/openspec/changes/`). In order:

1. **Gradle.** In `backend/gradle/libs.versions.toml` pin the three versions exactly (`javanix-common-identity`, `-web`, `-testkit`) and the libraries; in `build.gradle.kts` add the repository
   `maven { url = uri("https://davydov-vyacheslav.github.io/javanix-infrastructure/maven"); content { includeGroup("com.javanix.portal") } }`,
   `implementation(libs.javanix.common.identity)`, `implementation(libs.javanix.common.web)` and `testImplementation(libs.javanix.common.testkit)`. The app keeps its own Spring starters (the libraries declare Spring `compileOnly`).
2. **Delete the copies** the libraries own: the security package (properties, security configuration, handlers, principal, management-port guard), the user service and success handler, the identity exceptions and `ExternalProfile`, the identity problem advice, and in `common` the exceptions, `Problems`, `ProblemAdvice`, `Violation`, `ApiMapping`, the request size filter, the SPA resources config and the clock bean. Imports become `com.javanix.portal.identity.*` and `com.javanix.portal.web.*`.
3. **The one SPI.** Make the account service implement `com.javanix.portal.identity.PortalAccounts` (`UUID loginOrCreate(ExternalProfile, String signUpLocale)`); keep its `@Retryable` and `@Transactional`. `CurrentUserProvider` reads `com.javanix.portal.identity.UserPrincipal`. Nothing else of the app changes.
4. **Properties.** `<app>.auth.idp.*` becomes `portal.auth.idp.*`, `<app>.portal.apps-url` becomes `portal.apps-url`, `<app>.limits.max-body-bytes` becomes `portal.limits.max-body-bytes`; what differed per app is `portal.security.public-get` and `portal.security.csp.<directive>` (or a `PortalSecurityCustomizer` bean). The platform defaults (probes, Prometheus, graceful shutdown, forwarded headers, problem details, 30-day session) come from the library's lowest-precedence property source: remove them from `application.yaml`. Keep `spring.application.name` and the `build-info` import (the metric tags use them).
5. **Chart.** In the ConfigMap template render `portal:` with `auth.idp.*` and `apps-url` instead of the app's key; in the workload `portal-lib.springAppVolumes` gets `"prefix" "portal"` (the secret file is `portal.auth.idp.client-secret`); `image-smoke.sh` and the local `.env.example` use `PORTAL_AUTH_IDP_*`. No `portal-lib` change or release is needed: the prefix is already a parameter.
6. **Tests.** Delete the tests of the deleted classes (their twins are in the libraries). The app's `@IntegrationTest` becomes `@PortalIntegrationTest` plus `@Import(<the app's TestInfra>)`, and `TestInfra` keeps only the app's fixtures (the test users); the test user type implements `Api.SessionCarrier` (a public `cookie()`). A test that starts its own context imports `PortalTestInfra` and `TestPostgres`. `ArchitectureTests` calls `PortalArchitectureRules`.
7. **Verify**: `./gradlew test`; `./gradlew bootJar` (runs `processAot`); `docker build` (the libraries come from the public URL, no credentials); the app's `image-smoke.sh`; then compare the observable behaviour of the image with the old one (the policy header byte for byte, cookies, problem codes, the logout JSON, the 413).

Gotchas found:

- Boot applies `server.servlet.session.cookie.*` only through an embedded server, so the library sets the cookie explicitly; do not set those properties in the app.
- (Fixed in 0.1.1: the startup failure now explains the missing properties and what to import.) A test class that built its context from the old `TestInfra` alone (for example a management-port test with a real server) now needs `PortalTestInfra` as well, or the IdP properties are missing and the context fails with a bind error.
- The serialized session principal is a new class (`com.javanix.portal.identity.UserPrincipal`): sessions written by the earlier build are unreadable. Harmless before the first deploy.
- `scripts/check-shared-copies.sh` treats an app whose `libs.versions.toml` names `javanix-common-*` as wired (reported as LIBRARY) and takes the first app that still has a copy as the reference.

## How the artifacts are verified

- Gradle checks the SHA-1 and SHA-256 files next to every artifact (the workflow's `publish` writes MD5, SHA-1, SHA-256 and
  SHA-512). To pin them in an app, use Gradle's dependency verification
  (`./gradlew --write-verification-metadata sha256 build`, commit `gradle/verification-metadata.xml`).
- The POM carries no dependencies (every Spring dependency is `compileOnly`); the Gradle module metadata (`.module`) is published
  next to it. The jars have no signature: the repository is trusted as the repository of the owner (HTTPS on `github.io`, written
  only by the workflow with the repository's own token).
- Compatibility baseline: Spring Boot 4.2.0 and Java 25. `service-rwx` is still on Spring Boot 4.1.2 and Modulith 2.1.2: bring it to the
  portal baseline before wiring it (the libraries compile against 4.2.0 classes; an app on 4.1.x must be tested, not assumed).

## What the workflow does, step by step

`publish-java-libs.yml` (tag `javanix-common-*-v*`): parse the tag (`shared/scripts/resolve-tag.sh`), require the tagged commit
on `main`, JDK 25 and Gradle, `./gradlew :<library>:build -Pversion=<version>` (tests included), get `gh-pages`, refuse an existing
version, `./gradlew :<library>:publish -PpagesDir=pages/maven -Pversion=<version>`, `shared/scripts/pages-index.sh pages`, commit,
push (three tries). Pull requests that touch `shared/` run `java-libs-ci.yml` (build, tests and a dry-run publish with the index).
Actions are pinned by SHA (the same ones as in the app repositories).
