package com.javanix.portal.web.autoconfigure;

import java.util.LinkedHashMap;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.SpringApplication;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;

/**
 * The platform defaults of a portal app, as the lowest-precedence property source: anything in the app's own
 * configuration, an environment variable or the chart's ConfigMap wins. They are the contract with the platform
 * (docs/infra-contract.md of the apps): probes and Prometheus on the management port, graceful shutdown, the proxy's
 * forwarded headers, the problem details of Spring MVC, a 30-day session. What is not here on purpose: the management
 * port itself (decided at AOT time, set by the image and the chart), JSON logs (the chart sets the structured format),
 * pool and thread sizes (the memory budget of each app).
 */
public class PortalDefaultsEnvironmentPostProcessor implements EnvironmentPostProcessor {

    static final String NAME = "portalDefaults";

    @Override
    public void postProcessEnvironment(ConfigurableEnvironment environment, SpringApplication application) {
        if (environment.getPropertySources().contains(NAME)) {
            return;
        }
        var defaults = new LinkedHashMap<String, Object>();
        defaults.put("spring.main.banner-mode", "off");
        defaults.put("spring.web.resources.add-mappings", "false");
        defaults.put("spring.mvc.problemdetails.enabled", "true");
        defaults.put("spring.session.timeout", "30d");
        defaults.put("server.shutdown", "graceful");
        // behind a proxy: lets the session cookie get Secure from X-Forwarded-Proto, plain http on localhost
        defaults.put("server.forward-headers-strategy", "framework");
        defaults.put("management.endpoints.web.exposure.include", "health,prometheus");
        defaults.put("management.endpoint.health.probes.enabled", "true");
        defaults.put("management.metrics.tags.application", "${spring.application.name:application}");
        defaults.put("management.metrics.tags.version", "${build.version:unknown}");
        environment.getPropertySources().addLast(new MapPropertySource(NAME, defaults));
    }
}
