package com.javanix.portal.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.javanix.portal.identity.testapp.IntegrationTest;
import com.javanix.portal.identity.testapp.Sessions;
import com.javanix.portal.testkit.Api;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.session.MapSessionRepository;

/** Who may call what: anonymous, the CSRF double-submit, logout, the public paths. */
@IntegrationTest
class SecurityRulesTests {

    @Autowired Api api;
    @Autowired MapSessionRepository sessions;

    @ParameterizedTest
    @CsvSource({"GET,/api/v1/me", "DELETE,/api/v1/me", "PATCH,/api/v1/settings", "GET,/api/v1/other"})
    void anonymousIsProblem401(String method, String path) {
        api.send(HttpMethod.valueOf(method), path, "{}").expectProblem(401, "unauthorized");
    }

    @Test
    void theConfiguredPublicPathNeedsNoSessionAndStartsNone() {
        var res = api.get("/api/v1/info").expect(200);

        assertThat(res.<String>json("$.version")).isEqualTo("test");
        assertThat(res.cookie("SESSION")).as("an anonymous read creates no session").isNull();
    }

    @Test
    void thePublicPathIsReadOnly() {
        api.send(HttpMethod.PUT, "/api/v1/info", "{}").expectProblem(401, "unauthorized");
    }

    @ParameterizedTest
    @CsvSource({"POST,/api/v1/auth/logout", "DELETE,/api/v1/me", "PATCH,/api/v1/settings"})
    void mutationWithoutCsrfTokenIsProblem403AndChangesNothing(String method, String path) {
        var user = Sessions.signedIn(sessions, UUID.randomUUID());
        api.withCookie(user).noCsrf().send(HttpMethod.valueOf(method), path, "{}").expectProblem(403, "csrf");
        api.withCookie(user).get("/api/v1/me").expect(200);
    }

    @Test
    void csrfIsCheckedBeforeAuthentication() {
        api.noCsrf().send(HttpMethod.PATCH, "/api/v1/settings", "{}").expectProblem(403, "csrf");
    }

    @Test
    void aMutationWithTheTokenPasses() {
        var user = Sessions.signedIn(sessions, UUID.randomUUID());
        api.withCookie(user).send(HttpMethod.PATCH, "/api/v1/settings", "{}").expect(204);
    }

    @Test
    void logoutInvalidatesSessionAndIsIdempotent() {
        var user = Sessions.signedIn(sessions, UUID.randomUUID());
        api.withCookie(user).post("/api/v1/auth/logout").expect(200);
        api.withCookie(user).get("/api/v1/me").expectProblem(401, null);
        // no session, or a session without an IdP login: back to the app
        assertThat(api.withCookie(user).post("/api/v1/auth/logout").expect(200).<String>json("$.redirectUrl")).isEqualTo("/");
        assertThat(api.noCsrf().post("/api/v1/auth/logout").expect(200).<String>json("$.redirectUrl")).isEqualTo("/");
    }

    @Test
    void theSpaShellIsReadableWithoutASession() {
        // GET on anything outside /api is permitted: the SPA decides what to render when /me is 401
        assertThat(api.get("/some/route").raw().getStatus()).isNotIn(401, 403);
    }
}
