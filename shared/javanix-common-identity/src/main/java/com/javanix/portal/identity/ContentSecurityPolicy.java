package com.javanix.portal.identity;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * The content security policy while it is assembled: the base policy of the library, then the additions of the
 * {@code portal.security.csp.*} properties, then every {@link PortalSecurityCustomizer}. Directive order is the order of
 * first appearance; a source is never repeated within a directive.
 */
public final class ContentSecurityPolicy {

    private final Map<String, LinkedHashSet<String>> directives = new LinkedHashMap<>();

    /** Replaces the sources of a directive (creates it when absent). */
    public ContentSecurityPolicy set(String directive, String... sources) {
        directives.put(directive, new LinkedHashSet<>(java.util.List.of(sources)));
        return this;
    }

    /** Adds sources to a directive (creates it when absent); a blank source is ignored. */
    public ContentSecurityPolicy add(String directive, String... sources) {
        var set = directives.computeIfAbsent(directive, d -> new LinkedHashSet<>());
        for (var source : sources) {
            if (source != null && !source.isBlank()) {
                set.add(source.strip());
            }
        }
        return this;
    }

    public ContentSecurityPolicy remove(String directive) {
        directives.remove(directive);
        return this;
    }

    public boolean has(String directive) {
        return directives.containsKey(directive);
    }

    /** The header value. */
    public String build() {
        return directives.entrySet().stream()
                .map(e -> e.getValue().isEmpty() ? e.getKey() : e.getKey() + " " + String.join(" ", e.getValue()))
                .collect(Collectors.joining("; "));
    }

    @Override
    public String toString() {
        return build();
    }
}
