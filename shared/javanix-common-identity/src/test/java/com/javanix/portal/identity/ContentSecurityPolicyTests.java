package com.javanix.portal.identity;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ContentSecurityPolicyTests {

    @Test
    void directivesKeepTheirFirstOrderAndASourceIsNeverRepeated() {
        var csp = new ContentSecurityPolicy().set("default-src", "'self'").add("img-src", "'self'", "data:")
                .add("img-src", "data:", "blob:").add("default-src", "'self'");

        assertThat(csp.build()).isEqualTo("default-src 'self'; img-src 'self' data: blob:");
    }

    @Test
    void blankSourcesAreIgnoredAndAnEmptyDirectiveIsNotWritten() {
        var csp = new ContentSecurityPolicy().add("img-src", "", " ", null).set("object-src", "'none'");

        assertThat(csp.build()).isEqualTo("img-src; object-src 'none'");
    }

    @Test
    void setReplacesAndRemoveDrops() {
        var csp = new ContentSecurityPolicy().set("a", "x").set("a", "y").set("b", "z").remove("b");

        assertThat(csp.build()).isEqualTo("a y");
        assertThat(csp.has("b")).isFalse();
    }
}
