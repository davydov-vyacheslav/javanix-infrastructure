// OIDC client login and session security of the portal apps: the properties, the security filter chains, the session
// principal, the login and logout handlers and the security problems. No JPA entities and no tables here (step 2).
// Every Spring dependency is compileOnly: the app brings its own Boot, the autoconfiguration backs off without the classes.
dependencies {
    val boot = platform(libs.spring.boot.dependencies)

    compileOnly(boot)
    annotationProcessor(boot)
    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    compileOnly("org.springframework.boot:spring-boot-starter-webmvc")
    compileOnly("org.springframework.boot:spring-boot-starter-security")
    compileOnly("org.springframework.boot:spring-boot-starter-security-oauth2-client")
    compileOnly("org.springframework.boot:spring-boot-starter-actuator")
    compileOnly("org.springframework.boot:spring-boot-starter-validation")
    compileOnly("org.springframework.session:spring-session-core")

    testImplementation(boot)
    testImplementation(project(":javanix-common-testkit"))
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc")
    testImplementation("org.springframework.boot:spring-boot-starter-security")
    testImplementation("org.springframework.boot:spring-boot-starter-security-oauth2-client")
    testImplementation("org.springframework.boot:spring-boot-starter-actuator")
    testImplementation("org.springframework.boot:spring-boot-starter-validation")
    testImplementation("org.springframework.session:spring-session-core")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testImplementation("org.springframework.security:spring-security-test")
    testRuntimeOnly("io.micrometer:micrometer-registry-prometheus")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
