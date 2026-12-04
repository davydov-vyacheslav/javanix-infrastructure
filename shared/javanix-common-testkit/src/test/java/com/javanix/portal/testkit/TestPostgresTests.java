package com.javanix.portal.testkit;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class TestPostgresTests {

    private static java.util.function.UnaryOperator<String> of(Map<String, String> values) {
        return values::get;
    }

    @Test
    void theDefaultIsThePostgresMajorOfThePlatform() {
        assertThat(TestPostgres.resolve(of(Map.of()), of(Map.of()))).isEqualTo("postgres:17-alpine");
        assertThat(TestPostgres.IMAGE).isEqualTo(TestPostgres.DEFAULT_IMAGE);
    }

    @Test
    void theSystemPropertyOverridesTheDefault() {
        var property = of(Map.of(TestPostgres.IMAGE_PROPERTY, "postgres:16-alpine"));

        assertThat(TestPostgres.resolve(property, of(Map.of()))).isEqualTo("postgres:16-alpine");
    }

    @Test
    void theEnvironmentVariableOverridesTheDefault() {
        var environment = of(Map.of(TestPostgres.IMAGE_ENV, "postgres:18-alpine"));

        assertThat(TestPostgres.resolve(of(Map.of()), environment)).isEqualTo("postgres:18-alpine");
    }

    @Test
    void thePropertyWinsOverTheEnvironmentVariable() {
        var property = of(Map.of(TestPostgres.IMAGE_PROPERTY, "postgres:16-alpine"));
        var environment = of(Map.of(TestPostgres.IMAGE_ENV, "postgres:18-alpine"));

        assertThat(TestPostgres.resolve(property, environment)).isEqualTo("postgres:16-alpine");
    }

    @Test
    void aBlankValueIsIgnoredAndASurroundingSpaceIsStripped() {
        var blank = of(Map.of(TestPostgres.IMAGE_PROPERTY, "  ", TestPostgres.IMAGE_ENV, " postgres:15-alpine "));

        assertThat(TestPostgres.resolve(blank, blank)).isEqualTo("postgres:15-alpine");
    }
}
