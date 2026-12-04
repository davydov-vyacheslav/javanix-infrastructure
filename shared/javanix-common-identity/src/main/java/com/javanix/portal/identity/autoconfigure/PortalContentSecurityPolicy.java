package com.javanix.portal.identity.autoconfigure;

import com.javanix.portal.identity.ContentSecurityPolicy;
import com.javanix.portal.identity.PortalProperties;
import com.javanix.portal.identity.PortalSecurityCustomizer;
import java.util.List;

/**
 * The base policy of every portal app, then the properties, then the customizers. Everything the SPA loads comes from
 * the app's own origin (one bundle, the API behind the same host). Styles may be inline because the SPAs set style
 * attributes; scripts may not. The only other origins are the avatar host and the host of {@code apps.json}: the
 * switcher fetches the file (connect-src) and shows the icons served next to it (img-src). Anything else an app needs
 * (a map's worker and blob images, cover hosts, a manifest) is added by that app.
 */
final class PortalContentSecurityPolicy {

    private PortalContentSecurityPolicy() {
    }

    static ContentSecurityPolicy of(PortalProperties portal, List<PortalSecurityCustomizer> customizers) {
        var apps = portal.appsUrl();
        var portalOrigin = apps == null ? "" : apps.getScheme() + "://" + apps.getAuthority();
        var csp = new ContentSecurityPolicy()
                .set("default-src", "'self'")
                .set("script-src", "'self'")
                .set("style-src", "'self'", "'unsafe-inline'")
                .set("img-src", "'self'", "data:")
                .add("img-src", portal.security().avatarHost(), portalOrigin)
                .set("font-src", "'self'", "data:")
                .set("connect-src", "'self'")
                .add("connect-src", portalOrigin)
                .set("object-src", "'none'")
                .set("base-uri", "'self'")
                .set("form-action", "'self'")
                .set("frame-ancestors", "'none'");
        portal.security().csp().forEach((directive, sources) -> csp.add(directive, sources.toArray(String[]::new)));
        customizers.forEach(c -> c.contentSecurityPolicy(csp));
        return csp;
    }
}
