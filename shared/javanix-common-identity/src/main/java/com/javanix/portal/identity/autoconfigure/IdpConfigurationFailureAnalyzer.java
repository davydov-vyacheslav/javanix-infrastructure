package com.javanix.portal.identity.autoconfigure;

import com.javanix.portal.identity.IdpProperties;
import java.util.stream.Collectors;
import org.springframework.boot.context.properties.ConfigurationPropertiesBindException;
import org.springframework.boot.context.properties.bind.validation.BindValidationException;
import org.springframework.boot.diagnostics.AbstractFailureAnalyzer;
import org.springframework.boot.diagnostics.FailureAnalysis;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;

/**
 * Says in words what is wrong when {@code portal.auth.idp.*} is missing or invalid, instead of the generic property
 * binding error: the usual causes are an app that was started without the chart values, and a test that builds a
 * context without the testkit's {@code PortalTestInfra}. Runs before Spring Boot's own binding analyzer.
 */
@Order(Ordered.HIGHEST_PRECEDENCE)
class IdpConfigurationFailureAnalyzer extends AbstractFailureAnalyzer<ConfigurationPropertiesBindException> {

    @Override
    protected FailureAnalysis analyze(Throwable rootFailure, ConfigurationPropertiesBindException cause) {
        if (cause.getBeanType() != IdpProperties.class) {
            return null;
        }
        var detail = details(cause);
        return new FailureAnalysis("The OIDC client of the portal identity provider is not configured correctly: the properties "
                + "portal.auth.idp.issuer, client-id and client-secret are required, the issuer and internal-url must not "
                + "end with a slash." + detail,
                "Set portal.auth.idp.issuer, portal.auth.idp.client-id and portal.auth.idp.client-secret (the chart values "
                        + "auth.idp.*; environment variables PORTAL_AUTH_IDP_ISSUER, PORTAL_AUTH_IDP_CLIENT_ID and "
                        + "PORTAL_AUTH_IDP_CLIENT_SECRET). In a test, use @PortalIntegrationTest from javanix-common-testkit, "
                        + "or import PortalTestInfra, which points them at the OIDC stub.",
                cause);
    }

    /** One line per rejected property, by name and reason; a rejected value is never printed (one of them is a secret). */
    private String details(Throwable failure) {
        var validation = findCause(failure, BindValidationException.class);
        if (validation == null) {
            return "";
        }
        var lines = validation.getValidationErrors().getAllErrors().stream()
                .map(error -> error instanceof org.springframework.validation.FieldError field
                        ? " - portal.auth.idp." + kebab(field.getField()) + ": " + field.getDefaultMessage()
                        : " - " + error.getDefaultMessage())
                .distinct()
                .collect(Collectors.joining("\n"));
        return lines.isEmpty() ? "" : "\nRejected:\n" + lines;
    }

    private static String kebab(String camelCase) {
        return camelCase.replaceAll("([a-z0-9])([A-Z])", "$1-$2").toLowerCase(java.util.Locale.ROOT);
    }
}
