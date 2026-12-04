package com.javanix.portal.identity;

import java.util.Collection;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;

/**
 * The extension point of the shared security configuration: an app (or a library) registers a bean of this type for what
 * differs per app and the properties cannot say. Everything has a default, override what you need. Customizers are
 * applied in {@code @Order}.
 */
public interface PortalSecurityCustomizer {

    /** Add request patterns that anyone may GET without a session (same as {@code portal.security.public-get}). */
    default void publicGet(Collection<String> patterns) {
    }

    /** Adjust the content security policy (same as {@code portal.security.csp.*}, with the full builder). */
    default void contentSecurityPolicy(ContentSecurityPolicy csp) {
    }

    /** The last word on the main filter chain, called before it is built. Prefer the two methods above. */
    default void customize(HttpSecurity http) throws Exception {
    }
}
