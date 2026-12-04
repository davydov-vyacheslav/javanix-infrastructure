package com.javanix.portal.web;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code portal.limits.*}: what every portal app bounds. The services are public and sign-up is open, so every request
 * body has a bound; beyond it the answer is 413 {@code payload_too_large}. The per-user collection limits are the app's
 * own (its own properties, answered with {@link LimitReachedException}).
 *
 * @param maxBodyBytes the largest request body, in bytes (default 1 MiB)
 */
@ConfigurationProperties("portal.limits")
public record PortalLimits(@DefaultValue("1048576") int maxBodyBytes) {
}
