// What every portal API needs next to security: problem+json with stable codes, the request size limit, the SPA static
// resources, the clock, and the platform defaults (management port, probes, metrics tags, graceful shutdown).
dependencies {
    val boot = platform(libs.spring.boot.dependencies)

    compileOnly(boot)
    annotationProcessor(boot)
    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    compileOnly("org.springframework.boot:spring-boot-starter-webmvc")
    compileOnly("org.springframework.boot:spring-boot-starter-validation")
    // only for the query timeout advice: the classes are matched by name at runtime, the app brings its own JPA
    compileOnly("jakarta.persistence:jakarta.persistence-api")
    compileOnly("org.springframework:spring-tx")

    testImplementation(boot)
    testImplementation(project(":javanix-common-testkit"))
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc")
    testImplementation("org.springframework.boot:spring-boot-starter-validation")
    testImplementation("jakarta.persistence:jakarta.persistence-api")
    testImplementation("org.springframework:spring-tx")
    testImplementation("org.springframework.boot:spring-boot-starter-actuator")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
    testRuntimeOnly("io.micrometer:micrometer-registry-prometheus")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
