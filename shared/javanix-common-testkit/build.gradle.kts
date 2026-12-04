// Test support of the portal apps: the OIDC identity provider stub, the Postgres test container, the MockMvc request
// DSL, the parallel runner and the common ArchUnit rules. For test scope only; compileOnly like the others, so an app
// that has the test starters (as every portal app has) gets no extra dependencies from it.
dependencies {
    val boot = platform(libs.spring.boot.dependencies)

    compileOnly(boot)
    compileOnly("org.springframework.boot:spring-boot-starter-test")
    compileOnly("org.springframework.boot:spring-boot-starter-webmvc-test")
    compileOnly("org.springframework.boot:spring-boot-testcontainers")
    compileOnly("org.springframework.boot:spring-boot-starter-security-oauth2-client")
    compileOnly("org.springframework.boot:spring-boot-starter-webmvc")
    compileOnly("org.testcontainers:testcontainers-postgresql")
    compileOnly(libs.archunit)

    testImplementation(boot)
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc")
    testImplementation("org.springframework.boot:spring-boot-starter-security-oauth2-client")
    testImplementation(libs.archunit)
    testImplementation("jakarta.persistence:jakarta.persistence-api")
    testImplementation("jakarta.annotation:jakarta.annotation-api")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
