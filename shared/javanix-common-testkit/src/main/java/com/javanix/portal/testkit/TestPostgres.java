package com.javanix.portal.testkit;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** A real Postgres for the tests, wired as the app's data source by {@code @ServiceConnection}. */
@TestConfiguration(proxyBeanMethods = false)
public class TestPostgres {

    /** Keep in sync with the Postgres version of the platform (the portal's CNPG cluster). */
    public static final String IMAGE = "postgres:18-alpine";

    @Bean
    @ServiceConnection
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(IMAGE);
    }
}
