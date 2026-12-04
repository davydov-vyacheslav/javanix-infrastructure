package com.javanix.portal.identity.autoconfigure;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** The OAuth error code of a failed login is logged only when it is a standard one: the value comes from the request. */
class LoggedErrorCodesTests {

    @ParameterizedTest
    @ValueSource(strings = {"access_denied", "invalid_request", "invalid_grant", "invalid_id_token",
            "authorization_request_not_found", "temporarily_unavailable"})
    void aStandardCodeIsLoggedAsItIs(String code) {
        assertThat(LoggedErrorCodes.of(code)).isEqualTo(code);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "ACCESS_DENIED", "not_a_code", "access_denied\nINFO fake line", "access_denied ",
            "<script>alert(1)</script>"})
    void anythingElseIsLoggedAsOther(String code) {
        assertThat(LoggedErrorCodes.of(code)).isEqualTo("other");
    }

    @Test
    void aMissingCodeIsLoggedAsOther() {
        assertThat(LoggedErrorCodes.of(null)).isEqualTo("other");
    }

    @Test
    void aVeryLongValueIsNeverCopiedIntoTheLog() {
        assertThat(LoggedErrorCodes.of("a".repeat(10_000))).isEqualTo("other");
    }
}
