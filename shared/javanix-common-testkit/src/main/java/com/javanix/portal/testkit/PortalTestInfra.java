package com.javanix.portal.testkit;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The identity provider stub and the request DSL, wired for the shared properties: {@code portal.auth.idp.issuer},
 * {@code client-id} and {@code client-secret} point at the stub. An app's own test infrastructure imports this and adds
 * its fixtures (users, sessions).
 */
@TestConfiguration(proxyBeanMethods = false)
public class PortalTestInfra {

    @Bean(destroyMethod = "stop")
    OidcStub oidcStub() {
        return new OidcStub();
    }

    @Bean
    DynamicPropertyRegistrar idpProperties(OidcStub idp) {
        return registry -> {
            registry.add("portal.auth.idp.issuer", idp::issuer);
            registry.add("portal.auth.idp.client-id", () -> OidcStub.CLIENT_ID);
            registry.add("portal.auth.idp.client-secret", () -> OidcStub.CLIENT_SECRET);
        };
    }

    @Bean
    Api api(MockMvc mvc) {
        return new Api(mvc);
    }
}
