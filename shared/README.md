# Shared Java libraries of the portal

The code that the portal apps (`service-skills`, `service-pinmap`, `service-rwx`) used to keep as three copies, one
Gradle build with one library per purpose. Decision, hosting and timing: [docs/decisions/shared-java-library.md](../docs/decisions/shared-java-library.md).
Release and publishing: [docs/runbooks/publish-java-libs.md](../docs/runbooks/publish-java-libs.md).

| Library | Contains | Tests |
|---|---|---|
| `javanix-common-identity` | OIDC client login and the session security of an app: `IdpProperties` (`portal.auth.idp.*`), `PortalProperties` (`portal.*`), the security filter chains (CSRF double-submit, `SESSION` cookie, content security policy, `Referrer-Policy`, the management chain), the sign-in and sign-out handlers, `UserPrincipal`, `ManagementPortGuard`, the security problems (401, 403, `csrf`) | 109 |
| `javanix-common-web` | `Problems` and the exceptions every API maps to a stable `code`, the problem advice, `RequestSizeLimitFilter` (413), the SPA static resources, the `Clock`, and the platform defaults (probes and Prometheus, graceful shutdown, forwarded headers, a 30-day session) | 17 |
| `javanix-common-testkit` | for test scope: `OidcStub` (a stand-in for the portal IdP), `TestPostgres`, `PortalTestInfra` and `@PortalIntegrationTest`, the `Api` MockMvc DSL, `Parallel`, `PortalArchitectureRules` (the common ArchUnit rules) | 21 |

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

The charts follow in the same step: `portal-lib.springAppVolumes` drops its `prefix` parameter and mounts the secret file as
`portal.auth.idp.client-secret` (a `portal-lib` version bump, a breaking change), and each app chart's ConfigMap renders
`portal.auth.idp.*` and `portal.apps-url`. Apps pin the new `portal-lib` and the library versions together.

## Build and test

```
cd shared
./gradlew build                      # all three, with tests (no Docker needed)
./gradlew :javanix-common-web:test
./gradlew publish -PpagesDir=/tmp/maven -Pversion=0.1.0     # a local repository laid out like the Pages site
```

Each library has its own version in its `gradle.properties` (`0.1.0-SNAPSHOT` until released); CI sets it from the tag with
`-Pversion`. Co-development with an app, without publishing:
`includeBuild("../infrastructure/shared")` in the app's `settings.gradle.kts` (never committed; the app's Docker and CI
builds use the published version). Gradle substitutes the modules `com.javanix.portal:javanix-common-*` by itself.
