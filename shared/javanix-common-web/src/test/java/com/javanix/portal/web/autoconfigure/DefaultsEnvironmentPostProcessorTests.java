package com.javanix.portal.web.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.mock.env.MockEnvironment;

class DefaultsEnvironmentPostProcessorTests {

    private final PortalDefaultsEnvironmentPostProcessor processor = new PortalDefaultsEnvironmentPostProcessor();

    @Test
    void itIsRegisteredWithSpringBoot() throws Exception {
        var registered = new java.util.ArrayList<String>();
        var resources = getClass().getClassLoader().getResources("META-INF/spring.factories");
        while (resources.hasMoreElements()) {
            var properties = org.springframework.core.io.support.PropertiesLoaderUtils
                    .loadProperties(new org.springframework.core.io.UrlResource(resources.nextElement()));
            registered.add(properties.getProperty(EnvironmentPostProcessor.class.getName(), ""));
        }

        assertThat(registered).anyMatch(v -> v.contains(PortalDefaultsEnvironmentPostProcessor.class.getName()));
    }

    @Test
    void theDefaultsAreAddedAtTheLowestPrecedence() {
        var env = new MockEnvironment().withProperty("server.shutdown", "immediate").withProperty("spring.application.name", "demo");

        processor.postProcessEnvironment(env, null);

        assertThat(env.getProperty("server.shutdown")).as("the app's own value wins").isEqualTo("immediate");
        assertThat(env.getProperty("server.forward-headers-strategy")).isEqualTo("framework");
        assertThat(env.getProperty("management.endpoints.web.exposure.include")).isEqualTo("health,prometheus");
        assertThat(env.getProperty("management.endpoint.health.probes.enabled")).isEqualTo("true");
        assertThat(env.getProperty("management.metrics.tags.application")).isEqualTo("demo");
        assertThat(env.getProperty("management.metrics.tags.version")).isEqualTo("unknown");
        assertThat(env.getPropertySources().stream().map(s -> s.getName()).toList().getLast())
                .isEqualTo(PortalDefaultsEnvironmentPostProcessor.NAME);
    }

    @Test
    void itDoesNotDecideTheManagementPortOrTheLogFormat() {
        var env = new MockEnvironment();

        processor.postProcessEnvironment(env, null);

        assertThat(env.getProperty("management.server.port")).isNull();
        assertThat(env.getProperty("logging.structured.format.console")).isNull();
    }

    @Test
    void runningItTwiceAddsOneSource() {
        var env = new MockEnvironment();

        processor.postProcessEnvironment(env, null);
        processor.postProcessEnvironment(env, null);

        assertThat(env.getPropertySources().stream().filter(s -> s.getName().equals(PortalDefaultsEnvironmentPostProcessor.NAME)))
                .hasSize(1);
    }
}
