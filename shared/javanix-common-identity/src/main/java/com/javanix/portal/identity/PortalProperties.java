package com.javanix.portal.identity;

import java.net.URI;
import java.util.List;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * {@code portal.*}.
 *
 * @param appsUrl  public URL of the portal's {@code apps.json} ({@code portal.apps-url}), null without an app switcher;
 *                 an http or https URL with a host and no user info (it ends up in the CSP)
 * @param security {@code portal.security.*}
 */
@ConfigurationProperties("portal")
public record PortalProperties(URI appsUrl, @DefaultValue Security security) {

    public PortalProperties {
        if (appsUrl != null && (!List.of("http", "https").contains(appsUrl.getScheme()) || appsUrl.getHost() == null
                || appsUrl.getUserInfo() != null)) {
            throw new IllegalArgumentException("portal.apps-url must be an http or https URL with a host and no user info");
        }
    }

    /**
     * @param enabled        {@code false} switches the whole security autoconfiguration off (an app with its own chains)
     * @param avatarHost     the one third-party image host of every app: the IdP's picture claim is a GitHub avatar;
     *                       blank removes it from the CSP
     * @param publicGet      request patterns readable by anyone with GET and no session (for example
     *                       {@code /api/v1/info}); everything else under {@code /api/**} needs a session
     * @param csp            directives added to the content security policy, by directive name; a source is added to the
     *                       directive when it exists in the base policy, a new directive is appended
     *                       ({@code portal.security.csp.worker-src=blob:})
     * @param signUpLocales  the locales an account can start with; the first is the default when the IdP callback's
     *                       Accept-Language matches none
     */
    public record Security(
            @DefaultValue("true") boolean enabled,
            @DefaultValue("https://avatars.githubusercontent.com") String avatarHost,
            @DefaultValue List<String> publicGet,
            @DefaultValue Map<String, List<String>> csp,
            @DefaultValue({"en", "ru", "uk"}) List<String> signUpLocales) {
    }
}
