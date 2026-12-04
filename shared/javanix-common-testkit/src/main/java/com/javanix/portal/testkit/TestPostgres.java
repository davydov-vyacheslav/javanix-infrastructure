package com.javanix.portal.testkit;

import java.util.function.UnaryOperator;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * A real Postgres for the tests, wired as the app's data source by {@code @ServiceConnection}.
 *
 * <p>The image has the major version of the platform (the portal's CloudNativePG cluster runs PostgreSQL 17, and so do
 * the apps' {@code image-smoke.sh}), so the migrations are tested on the engine they run on. An app that must test
 * against another image sets the system property {@value #IMAGE_PROPERTY} (for example in the Gradle {@code test} task)
 * or the environment variable {@value #IMAGE_ENV}; the property wins over the variable, and a blank value is ignored.
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestPostgres {

    /** The image used when nothing overrides it: the Postgres major of the platform. */
    public static final String DEFAULT_IMAGE = "postgres:17-alpine";

    /** The same as {@link #DEFAULT_IMAGE}, kept for code that read the constant before 0.1.1. */
    public static final String IMAGE = DEFAULT_IMAGE;

    public static final String IMAGE_PROPERTY = "portal.testkit.postgres-image";

    public static final String IMAGE_ENV = "PORTAL_TESTKIT_POSTGRES_IMAGE";

    /** The image the tests run on: the system property, else the environment variable, else {@link #DEFAULT_IMAGE}. */
    public static String image() {
        return resolve(System::getProperty, System::getenv);
    }

    static String resolve(UnaryOperator<String> property, UnaryOperator<String> environment) {
        var fromProperty = property.apply(IMAGE_PROPERTY);
        if (fromProperty != null && !fromProperty.isBlank()) {
            return fromProperty.strip();
        }
        var fromEnvironment = environment.apply(IMAGE_ENV);
        if (fromEnvironment != null && !fromEnvironment.isBlank()) {
            return fromEnvironment.strip();
        }
        return DEFAULT_IMAGE;
    }

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(image());
    }
}
