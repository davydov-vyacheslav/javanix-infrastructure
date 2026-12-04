package com.javanix.portal.identity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class PortalPropertiesTests {

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(PortalProperties.class)
    static class Props {
    }

    private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(Props.class);

    @Test
    void unsetAndEmptyMeanNoSwitcher() {
        // the empty value is what an application.yaml yields when the environment variable is not set
        for (var runnerWith : new ApplicationContextRunner[] {runner, runner.withPropertyValues("portal.apps-url=")}) {
            runnerWith.run(context -> assertThat(context.getBean(PortalProperties.class).appsUrl()).isNull());
        }
    }

    @Test
    void theSecurityDefaultsAreTheOnesEveryAppStartsFrom() {
        runner.run(context -> {
            var security = context.getBean(PortalProperties.class).security();
            assertThat(security.enabled()).isTrue();
            assertThat(security.avatarHost()).isEqualTo("https://avatars.githubusercontent.com");
            assertThat(security.publicGet()).isEmpty();
            assertThat(security.csp()).isEmpty();
            assertThat(security.signUpLocales()).containsExactly("en", "ru", "uk");
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://auth.example.com/apps.json", "javascript:alert(1)", "//auth.example.com/apps.json",
            "/apps.json", "http:foo", "https://user@auth.example.com/apps.json", "https://user:pw@auth.example.com/"})
    void aNonHttpUrlFailsStartup(String value) {
        runner.withPropertyValues("portal.apps-url=" + value).run(context -> assertThat(context).hasFailed());
    }

    @Test
    void securityPropertiesBindListsAndTheDirectiveMap() {
        runner.withPropertyValues("portal.security.public-get=/a,/b/**", "portal.security.csp.img-src=blob:,data:",
                "portal.security.sign-up-locales=uk,en").run(context -> {
                    var security = context.getBean(PortalProperties.class).security();
                    assertThat(security.publicGet()).containsExactly("/a", "/b/**");
                    assertThat(security.csp()).containsEntry("img-src", java.util.List.of("blob:", "data:"));
                    assertThat(security.signUpLocales()).containsExactly("uk", "en");
                });
    }
}
