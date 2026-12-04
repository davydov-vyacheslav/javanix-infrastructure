package com.javanix.portal.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.javanix.portal.identity.testapp.IntegrationTest;
import com.javanix.portal.testkit.Api;
import java.util.Collection;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

/**
 * The per-app differences, said in properties and in a customizer bean: the apps.json origin, a map's worker and blob
 * images, cover hosts in two directives, a manifest, public GET paths. This is how pinmap, rwx and skills differ.
 */
@IntegrationTest
@Import(ConfiguredPolicyTests.Customizer.class)
@TestPropertySource(properties = {
        "portal.apps-url=https://auth.example.com:8443/apps.json",
        "portal.security.public-get=/api/v1/info,/api/v1/geo/**",
        "portal.security.csp.img-src=blob:",
        "portal.security.csp.worker-src='self',blob:",
        "portal.security.csp.child-src='self',blob:"})
class ConfiguredPolicyTests {

    @TestConfiguration(proxyBeanMethods = false)
    static class Customizer {

        @Bean
        PortalSecurityCustomizer cover() {
            return new PortalSecurityCustomizer() {
                @Override
                public void contentSecurityPolicy(ContentSecurityPolicy csp) {
                    csp.add("img-src", "https://covers.example.org").add("connect-src", "https://covers.example.org")
                            .add("manifest-src", "'self'");
                }

                @Override
                public void publicGet(Collection<String> patterns) {
                    patterns.add("/api/v1/shared/*");
                }
            };
        }
    }

    @Autowired Api api;

    @Test
    void theAppsOriginIsInImgAndConnectAndNothingElseOfItsUrl() {
        var csp = api.get("/some/route").header("Content-Security-Policy");

        assertThat(csp).contains(
                "img-src 'self' data: https://avatars.githubusercontent.com https://auth.example.com:8443 blob: https://covers.example.org;",
                "connect-src 'self' https://auth.example.com:8443 https://covers.example.org;")
                .doesNotContain("apps.json");
    }

    @Test
    void additionalDirectivesAreAppendedAfterTheBaseOnes() {
        var csp = api.get("/some/route").header("Content-Security-Policy");

        assertThat(csp).endsWith("frame-ancestors 'none'; worker-src 'self' blob:; child-src 'self' blob:; manifest-src 'self'");
    }

    @Test
    void publicGetPathsFromThePropertiesAndTheCustomizerAreOpenForGetOnly() {
        api.get("/api/v1/geo/cities").expect(404); // permitted, and there is no such handler
        api.get("/api/v1/shared/abc").expect(404);
        api.get("/api/v1/private").expectProblem(401, "unauthorized");
        api.send(org.springframework.http.HttpMethod.PUT, "/api/v1/shared/abc", "{}").expectProblem(401, "unauthorized");
    }
}
