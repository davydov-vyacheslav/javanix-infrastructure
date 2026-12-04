package com.javanix.portal.identity.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import com.javanix.portal.identity.IdpProperties;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class IdpConfigurationFailureAnalyzerTests {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(IdpProperties.class)
    static class Idp {
    }

    @ConfigurationProperties("other.thing")
    @org.springframework.validation.annotation.Validated
    record Other(@jakarta.validation.constraints.NotBlank String name) {
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(Other.class)
    static class OtherConfig {
    }

    private final IdpConfigurationFailureAnalyzer analyzer = new IdpConfigurationFailureAnalyzer();

    @Test
    void aMissingIdpConfigurationIsExplainedWithTheProperties() {
        new ApplicationContextRunner().withUserConfiguration(Idp.class).run(context -> {
            var analysis = analyzer.analyze(context.getStartupFailure());

            assertThat(analysis).isNotNull();
            assertThat(analysis.getDescription()).contains("portal.auth.idp.issuer", "client-id", "client-secret");
            assertThat(analysis.getDescription()).contains("portal.auth.idp.client-id: must not be blank")
                    .contains("portal.auth.idp.client-secret: must not be blank");
            assertThat(analysis.getAction()).contains("PORTAL_AUTH_IDP_ISSUER", "@PortalIntegrationTest", "PortalTestInfra");
        });
    }

    @Test
    void aTrailingSlashIsReportedWithTheReason() {
        new ApplicationContextRunner().withUserConfiguration(Idp.class)
                .withPropertyValues("portal.auth.idp.issuer=http://127.0.0.1:1/", "portal.auth.idp.client-id=app",
                        "portal.auth.idp.client-secret=s3cret")
                .run(context -> {
                    var analysis = analyzer.analyze(context.getStartupFailure());

                    assertThat(analysis).isNotNull();
                    assertThat(analysis.getDescription()).contains("must not end with a slash")
                            .contains("Rejected:", "portal.auth.idp.issuer: must match")
                            // a rejected value is never printed: the secret of the same configuration must not leak
                            .doesNotContain("s3cret", "http://127.0.0.1:1/");
                });
    }

    @Test
    void aFailureOfAnotherPropertiesClassIsNotClaimed() {
        new ApplicationContextRunner().withUserConfiguration(OtherConfig.class)
                .run(context -> assertThat(analyzer.analyze(context.getStartupFailure())).isNull());
    }

    @Test
    void theAnalyzerIsRegisteredForSpringBoot() throws Exception {
        // read the file itself: instantiating every registered analyzer needs the arguments Spring Boot gives its own
        var resources = getClass().getClassLoader().getResources("META-INF/spring.factories");
        var registered = new StringBuilder();
        while (resources.hasMoreElements()) {
            try (var in = resources.nextElement().openStream()) {
                registered.append(new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8)).append('\n');
            }
        }

        assertThat(registered.toString()).contains("org.springframework.boot.diagnostics.FailureAnalyzer")
                .contains(IdpConfigurationFailureAnalyzer.class.getName());
    }
}
