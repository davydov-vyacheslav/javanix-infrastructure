package com.javanix.portal.identity.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

class ManagementPortGuardTests {

    @Test
    void theSamePortFailsStartup() {
        assertThatThrownBy(() -> new ManagementPortGuard(8080, 8080, false))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("management.server.port must differ");
    }

    @Test
    void anUnsetPortFailsStartupWhenRunningTheImage() {
        assertThatThrownBy(() -> new ManagementPortGuard(null, 8080, true))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("must be set");
        assertThatCode(() -> new ManagementPortGuard(8081, 8080, true)).doesNotThrowAnyException();
    }

    @Test
    void aSeparateOrUnsetPortStarts() {
        assertThatCode(() -> new ManagementPortGuard(8081, 8080, false)).doesNotThrowAnyException();
        assertThatCode(() -> new ManagementPortGuard(null, 8080, false)).doesNotThrowAnyException();
        // a random port (0) in a test is never the app port
        assertThatCode(() -> new ManagementPortGuard(0, 8080, false)).doesNotThrowAnyException();
    }
}
