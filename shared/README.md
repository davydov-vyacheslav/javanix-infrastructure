# Shared Java libraries of the portal

The code that the portal apps (`service-skills`, `service-pinmap`, `service-rwx`) used to keep as three copies, one
Gradle build with one library per purpose. Decision, hosting and timing: [docs/decisions/shared-java-library.md](../docs/decisions/shared-java-library.md).
Release and publishing: [docs/runbooks/publish-java-libs.md](../docs/runbooks/publish-java-libs.md).

| Library | Contains | Tests |
|---|---|---|
| `javanix-common-identity` | OIDC client login and the session security of an app: `IdpProperties` (`portal.auth.idp.*`), `PortalProperties` (`portal.*`), the security filter chains (CSRF double-submit, `SESSION` cookie, content security policy, `Referrer-Policy`, the management chain), the sign-in and sign-out handlers, `UserPrincipal`, `ManagementPortGuard`, the security problems (401, 403, `csrf`) | 113 |
| `javanix-common-web` | `Problems` and the exceptions every API maps to a stable `code`, the problem advice, `RequestSizeLimitFilter` (413), the SPA static resources, the `Clock`, and the platform defaults (probes and Prometheus, graceful shutdown, forwarded headers, a 30-day session) | 17 |
| `javanix-common-testkit` | for test scope: `OidcStub` (a stand-in for the portal IdP), `TestPostgres` (PostgreSQL 17 like the platform, overridable), `PortalTestInfra` and `@PortalIntegrationTest`, the `Api` MockMvc DSL, `Parallel`, `PortalArchitectureRules` (the common ArchUnit rules) | 28 |

Not here yet (step 2, after the schema is frozen): the user and credential entities, `AccountService`, the `/me` and
account controllers, the Flyway tables. The app provides them behind one SPI, `PortalAccounts`.

The libraries are independent: none depends on another, so a tag publishes one of them. Every Spring dependency is
`compileOnly`: the published POM has no dependencies, the app brings its own Spring Boot and the autoconfiguration backs
off when a class is missing. Baseline the libraries are built and tested against: Spring Boot 4.2.0, Java 25.

## Use in an app

```kotlin
// settings.gradle.kts or build.gradle.kts
repositories {
    mavenCentral()
    maven { url = uri("https://davydov-vyacheslav.github.io/javanix-infrastructure/maven") }
}

dependencies {
    implementation("com.javanix.portal:javanix-common-identity:0.1.0")
    implementation("com.javanix.portal:javanix-common-web:0.1.0")
    testImplementation("com.javanix.portal:javanix-common-testkit:0.1.0")
}
```

The app needs what it already has: `spring-boot-starter-webmvc`, `-security`, `-security-oauth2-client`, `-actuator`,
`-validation` and `spring-session-core` (a session store: JDBC in the apps). The one thing it implements:

```java
@Bean
PortalAccounts accounts(AccountService service) {
    return service::loginOrCreate;          // UUID loginOrCreate(ExternalProfile profile, String signUpLocale)
}
```

## Extension points: how the three apps differ

What differs per app is said in properties (`portal.security.*`) or by a `PortalSecurityCustomizer` bean, never by a copy
of the security configuration. Properties can be set from the environment (`PORTAL_SECURITY_PUBLIC_GET`, ...).

| Property | Meaning | skills | pinmap | rwx |
|---|---|---|---|---|
| `portal.apps-url` | public URL of the portal `apps.json`; its origin is added to `img-src` and `connect-src` | set by the chart | set by the chart | set by the chart |
| `portal.security.public-get` | request patterns anyone may GET without a session | `/api/v1/info` | `/api/v1/info`, `/api/v1/geo/**`, `/api/v1/shared/*` | none |
| `portal.security.csp.<directive>` | sources added to a CSP directive, or a new directive | none | `img-src: blob:`, `worker-src: 'self', blob:`, `child-src: 'self', blob:` (MapLibre) | `img-src` and `connect-src`: the cover hosts (the service worker fetches them), `worker-src: 'self'`, `manifest-src: 'self'` |
| `portal.security.avatar-host` | the one third-party image host (the IdP's picture claim) | default (GitHub avatars) | default | default |
| `portal.security.sign-up-locales` | the locales an account can start with, the first is the default | `en, ru, uk` (default) | default | default |
| `portal.security.enabled` | `false` switches the whole security autoconfiguration off | true | true | true |
| `portal.limits.max-body-bytes` | the largest request body (413) | 1 MiB (default) | 1 MiB | 1 MiB |
| `portal.web.spa.enabled` | the SPA static resources and index fallback | true | true | true |

`PortalSecurityCustomizer` (a bean, ordered with `@Order`) has three defaults-empty methods: `publicGet(Collection<String>)`,
`contentSecurityPolicy(ContentSecurityPolicy)` (the full builder: `add`, `set`, `remove`) and `customize(HttpSecurity)`
(the last word, before the chain is built). App-specific problems stay in the app as their own `@RestControllerAdvice`
(rwx: `GoneException`, `DuplicateException`); the shared advice maps `InvalidRequestException`, `NotFoundException`,
`LimitReachedException`, `PayloadTooLargeException`, `RuleViolationException` (status and code), the Bean Validation
failures and, when JPA is on the classpath, a query timeout (503 `timeout`). To override a shared mapping give the app
advice `@Order(Ordered.HIGHEST_PRECEDENCE)` (the shared one is at `HIGHEST_PRECEDENCE + 10`).

The content security policy the libraries produce: `default-src 'self'; script-src 'self'; style-src 'self' 'unsafe-inline';
img-src 'self' data: <avatar host> <apps.json origin>; font-src 'self' data:; connect-src 'self' <apps.json origin>;
object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'`, then the additions. The order of
sources inside a directive can differ from an app's current string (pinmap: `blob:` came before the avatar host); an app
test that compares the whole string changes when the app is wired.

## Property migration (when an app is wired to the libraries)

| Old (per app, `<app>` is `skills`, `pinmap` or `rwx`) | New | Environment variable |
|---|---|---|
| `<app>.auth.idp.issuer` | `portal.auth.idp.issuer` | `PORTAL_AUTH_IDP_ISSUER` |
| `<app>.auth.idp.internal-url` | `portal.auth.idp.internal-url` | `PORTAL_AUTH_IDP_INTERNAL_URL` |
| `<app>.auth.idp.client-id` | `portal.auth.idp.client-id` | `PORTAL_AUTH_IDP_CLIENT_ID` |
| `<app>.auth.idp.client-secret` (configtree file) | `portal.auth.idp.client-secret` (file named so) | `PORTAL_AUTH_IDP_CLIENT_SECRET` |
| `<app>.portal.apps-url` | `portal.apps-url` | `PORTAL_APPS_URL` |
| `<app>.limits.max-body-bytes` | `portal.limits.max-body-bytes` | `PORTAL_LIMITS_MAX_BODY_BYTES` |
| (hand-written CSP, public matchers) | `portal.security.*` | `PORTAL_SECURITY_*` |

The charts follow in the same step, and no `portal-lib` release is needed: `portal-lib.springAppVolumes` already takes the
prefix as a parameter, so an app chart passes `"prefix" "portal"` (the secret file is then named
`portal.auth.idp.client-secret`), and its ConfigMap renders `portal.auth.idp.*` and `portal.apps-url`. (Dropping the
parameter from `portal-lib` altogether is an optional later clean-up, a breaking change of the chart.) The apps pin the
library versions together.

## The testkit contract (`javanix-common-testkit`, test scope)

`@PortalIntegrationTest` is a full-stack test on a real PostgreSQL, the OIDC stub and MockMvc, with one cached Spring
context for all test classes. It brings `PortalTestInfra` (the stub, the `portal.auth.idp.*` properties pointing at it and
the `Api` bean) and `TestPostgres`. What the app adds is its own test users: a type that implements
`Api.SessionCarrier` (`Cookie cookie()`, the SESSION cookie of a signed-in user, created through the app's own fixtures).

```java
@Target(TYPE) @Retention(RUNTIME)
@PortalIntegrationTest
@Import(TestInfra.class)          // the app's TestUsers (creates and signs in users) and the like
public @interface IntegrationTest { }

@IntegrationTest
class SettingsTests {
    @Autowired Api api;
    @Autowired TestUsers users;

    @Test void anonymousIsRejected() { api.get("/api/v1/settings").expectProblem(401, "unauthorized"); }
    @Test void aUserReadsHisSettings() { api.as(users.newUser()).get("/api/v1/settings").expect(200); }
}
```

- **A test with a real server** (`webEnvironment = RANDOM_PORT`) that does not use the annotation must import both
  `PortalTestInfra` and `TestPostgres` itself. Without them `portal.auth.idp.*` is missing and the context fails at startup
  with an explanation of what to set (the failure analyzer of `javanix-common-identity`).
- **PostgreSQL image.** `postgres:17-alpine`, the major of the platform. To test against another one set the system property
  `portal.testkit.postgres-image` (in Gradle: `systemProperty("portal.testkit.postgres-image", "postgres:18-alpine")` in the
  `test` task) or the environment variable `PORTAL_TESTKIT_POSTGRES_IMAGE`; the property wins, a blank value is ignored.
- `Api.as(user)` fails at once, with a message, when the user's `cookie()` is `null` (a user that was not created through the
  app's fixtures).
- Do not add per-class `@MockBean` or properties to a class that uses the shared context: it creates another context.
- **ArchUnit is the app's dependency.** The testkit declares it `compileOnly`, so an app that calls `PortalArchitectureRules`
  has `testImplementation("com.tngtech.archunit:archunit-junit5:1.5.1")` itself (every portal app already does for its
  `ArchitectureTests`); the same holds for the Spring test starters and `spring-boot-testcontainers`.

### The ArchUnit rules and frozen stores

`PortalArchitectureRules` rules have **fixed descriptions** (`portal: no native queries (...)` and so on), because ArchUnit's
`FreezingArchRule` keys its store on the description of the rule. A description rendered from the predicates changes with the
ArchUnit version and with how a class name is written (an early copy of the rules stored `org.mapstruct.Mapper` where a
later one rendered `@Mapper`), and the frozen violations are silently orphaned. Changing one of these strings is a breaking
change of the library. An app that already has a frozen store written by its own copy of the rules regenerates it once when
it switches: delete the files of the old keys under `archunit_store` (and the line in `stored.rules`) and let ArchUnit create
the new ones (`freeze.store.default.allowStoreCreation=true` in the test `archunit.properties`). An empty store needs nothing.

## Release notes

### 0.1.1 (`javanix-common-identity` and `javanix-common-testkit`; `javanix-common-web` is unchanged)

- identity: a failure analyzer explains a missing or invalid `portal.auth.idp.*` (the properties, the chart values, the
  environment variables, and `@PortalIntegrationTest`/`PortalTestInfra` for tests) instead of the generic binding error.
- testkit: `TestPostgres` uses PostgreSQL 17, the platform's major (it was 18), and can be overridden; `Api.as(user)` explains a
  user without a session; the `PortalArchitectureRules` descriptions are fixed text (stable frozen-store keys); the contract is
  written down above.
- web: a stray duplicate of `PortalDefaultsEnvironmentPostProcessor.java` outside `src/main/java` was removed from the sources.
  It was never compiled, so the published jar does not change and no new version is needed.

### 0.1.0

The first release: the security core, the web basics, the testkit.

## Build and test

```
cd shared
./gradlew build                      # all three, with tests (no Docker: the Postgres container is for apps' tests)
./gradlew :javanix-common-web:test
./gradlew publish -PpagesDir=/tmp/maven -Pversion=0.1.0     # a local repository laid out like the Pages site
```

Each library is versioned by its own release tag (`javanix-common-<name>-vX.Y.Z`): CI builds and publishes with `-Pversion` taken from the tag. The `gradle.properties` of a module holds only the placeholder `0.0.0-SNAPSHOT` for local builds and is never edited for a release. An app that uses `includeBuild` for co-development gets the library from the included build whatever version it pins.
`-Pversion`. Co-development with an app, without publishing:
`includeBuild("../infrastructure/shared")` in the app's `settings.gradle.kts` (never committed; the app's Docker and CI
builds use the published version). Gradle substitutes the modules `com.javanix.portal:javanix-common-*` by itself.
