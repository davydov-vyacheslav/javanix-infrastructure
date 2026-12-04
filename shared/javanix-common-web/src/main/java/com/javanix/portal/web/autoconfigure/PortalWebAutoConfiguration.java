package com.javanix.portal.web.autoconfigure;

import com.javanix.portal.web.PortalLimits;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.util.Map;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.server.MimeMappings;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.server.servlet.ConfigurableServletWebServerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

/**
 * What every portal API needs next to security: the problem advice, the request size limit (ahead of the security
 * chain, so an anonymous request cannot make the server buffer a large body), the clock, and the SPA static resources.
 * Each bean backs off when the app defines its own.
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@EnableConfigurationProperties(PortalLimits.class)
public class PortalWebAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    ProblemAdvice problemAdvice() {
        return new ProblemAdvice();
    }

    @Bean
    @ConditionalOnMissingBean
    RequestSizeLimitFilter requestSizeLimitFilter(PortalLimits limits,
            @Lazy @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        return new RequestSizeLimitFilter(limits, resolver);
    }

    // Server-side timestamps come from here, never the client's. Truncated to microseconds because Postgres
    // timestamptz keeps no more: a response must equal what a later read returns.
    @Bean
    @ConditionalOnMissingBean(Clock.class)
    Clock clock() {
        return Clock.tick(Clock.systemUTC(), Duration.ofNanos(1000));
    }

    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(name = {"org.springframework.dao.QueryTimeoutException", "jakarta.persistence.QueryTimeoutException"})
    static class Timeouts {

        @Bean
        @ConditionalOnMissingBean
        QueryTimeoutAdvice queryTimeoutAdvice() {
            return new QueryTimeoutAdvice();
        }
    }

    /**
     * Serves the SPA from classpath:/static with an index.html fallback ({@code portal.web.spa.enabled=false} switches it
     * off). Boot's own static mapping is disabled by the platform defaults (spring.web.resources.add-mappings=false),
     * so this is the only "/**" handler.
     */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnProperty(prefix = "portal.web.spa", name = "enabled", havingValue = "true", matchIfMissing = true)
    static class Spa implements WebMvcConfigurer {

        @Override
        public void addResourceHandlers(ResourceHandlerRegistry registry) {
            registry.addResourceHandler("/assets/**")
                    .addResourceLocations("classpath:/static/assets/")
                    .setCacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePublic().immutable());

            registry.addResourceHandler("/**")
                    .addResourceLocations("classpath:/static/")
                    .setCacheControl(CacheControl.noCache())
                    .resourceChain(true)
                    .addResolver(new SpaFallbackResolver());
        }

        // Boot 4 has no server.servlet.mime-mappings property and Tomcat does not know .webmanifest, which the
        // resource handler would then serve as application/octet-stream.
        @Bean
        WebServerFactoryCustomizer<ConfigurableServletWebServerFactory> webManifestMimeType() {
            return factory -> factory.addMimeMappings(new MimeMappings(Map.of("webmanifest", "application/manifest+json")));
        }
    }

    static class SpaFallbackResolver extends PathResourceResolver {

        @Override
        protected Resource getResource(String resourcePath, Resource location) throws IOException {
            if (resourcePath.startsWith("api/") || resourcePath.startsWith("actuator/")
                    || resourcePath.equals("api") || resourcePath.equals("actuator")) {
                return null; // must stay a 404 problem, never index.html
            }
            Resource requested = super.getResource(resourcePath, location);
            if (requested != null) {
                return requested;
            }
            Resource index = new ClassPathResource("static/index.html");
            return index.exists() ? index : null;
        }
    }
}
