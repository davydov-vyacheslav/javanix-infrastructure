# Decision: the shared Java library (2026-12-04)

Status: decided (the owner chose variant A). Step 1 is built (2026-12-04): `shared/` with three libraries, the publishing pipeline and the runbook, proven locally; not released or wired into the apps yet.

## Decision

- The shared backend code of the portal apps (identity and OIDC login, the security configuration, `common` problem handling, observability, the test kit and the common ArchUnit rules) lives in **this repository**, in the folder `shared/`, split by purpose into sibling libraries of one Gradle build: `javanix-common-identity`, `javanix-common-web` and `javanix-common-testkit` (more by purpose later). No new repository.
- Each library is a module of that build (`java-library` and `maven-publish`, group `com.javanix.portal`, artifact id = folder name) with its own version. Release tags carry the library name as a prefix, without a slash: `javanix-common-identity-vX.Y.Z` (the style of `scripts/release.sh`, extended with the three products). The version of the artifact is taken from the tag.
- **Hosting: a static Maven repository on the GitHub Pages of this repository** (branch `gh-pages`, folder `maven/`, URL `https://davydov-vyacheslav.github.io/javanix-infrastructure/maven`). A workflow triggered by the tag publishes the jars, sources, `.pom` and checksums and keeps the earlier versions. Consumers add the URL to their `repositories` and pin an exact version in `libs.versions.toml`. No token is needed to build, so contributors and the Docker builds need no secret. The repository stays public (AGPL).
- Rejected: GitHub Packages (a token is required to read a Maven package, even a public one; revisit if Pages is not wanted, only the consumers' URL changes), JitPack (a third party, uncertain coordinates for a subfolder), Maven Central (too heavy for a personal portal), a git submodule (awkward Docker contexts).
- Co-development: `includeBuild("../infrastructure/shared")` in an app's `settings.gradle.kts`, never committed. Docker and CI builds use the published version only.

## Built so far (step 1)

See [shared/README.md](../../shared/README.md): the libraries, the extension points that carry the differences of the three apps, the property migration (`<app>.auth.idp.*` becomes `portal.auth.idp.*`) and the tests (109, 17 and 21). Publishing: [docs/runbooks/publish-java-libs.md](../runbooks/publish-java-libs.md). Proven locally: all three published to a directory laid out like the Pages site, and a throwaway Spring Boot app resolved them from there, started with their autoconfiguration (with Spring AOT, as the images run), and passed a smoke test. Not proven: a real run of the workflow on GitHub and Pages hosting.

## When and how

- Not before the first deploy of `skills` (the code has never run in production; a shared artifact would freeze unknown bugs). Until then `scripts/check-shared-copies.sh` guards the copies (see `docs/runbooks/shared-copies.md`).
- Extract from the hardened copies (the security hardening of 2026-12-04 in pinmap, skills and rwx), in two steps: (1) security core, `common`, observability, the identity test kit and the common ArchUnit rules; (2) the identity layer (entities, `AccountService`, controllers) once the schema is frozen.
- Wire the apps in turn: skills, pinmap, rwx. After each: `bootJar` (AOT) and `image-smoke.sh`.
- One breaking step with the portal chart: the property prefix becomes `portal.auth.idp.*` and `portal.*` instead of `{app}.auth.idp.*`; the `prefix` parameter of `portal-lib` is dropped and `portal-lib` gets a version bump.
- Open points to settle when it starts: the published-artifact layout (one starter plus one test-kit artifact), the CI path filter for this folder, enabling Pages for this repository, the Spring Boot and Modulith baseline shared by all apps (rwx is still on 4.1.2 and 2.1.2).

See also `TODO.md`, "Shared components (decided 2026-12-04)".
