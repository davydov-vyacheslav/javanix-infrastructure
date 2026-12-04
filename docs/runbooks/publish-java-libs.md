# Publishing the shared Java libraries

The libraries are in [`shared/`](../../shared/README.md) (`javanix-common-identity`, `javanix-common-web`,
`javanix-common-testkit`). A tag `javanix-common-<name>-vX.Y.Z` publishes one of them to a **static Maven repository on the
GitHub Pages of this repository**: the branch `gh-pages`, the folder `maven/`. Why this way: [the decision](../decisions/shared-java-library.md).

```
https://davydov-vyacheslav.github.io/javanix-infrastructure/maven
```

Anyone can read it without credentials. The only credential involved is the workflow's own `GITHUB_TOKEN`.

## First release (once)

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
