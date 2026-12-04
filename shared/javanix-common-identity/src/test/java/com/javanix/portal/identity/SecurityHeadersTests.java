package com.javanix.portal.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.javanix.portal.identity.testapp.IntegrationTest;
import com.javanix.portal.identity.testapp.Sessions;
import com.javanix.portal.testkit.Api;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.session.MapSessionRepository;

/** The base content security policy and the headers every response carries. */
@IntegrationTest
class SecurityHeadersTests {

    @Autowired Api api;
    @Autowired MapSessionRepository sessions;

    @Test
    void everyKindOfResponseCarriesThePolicyAndTheHeaders() {
        var user = Sessions.signedIn(sessions, UUID.randomUUID());
        var expected = new String[] {"default-src 'self'", "script-src 'self'", "style-src 'self' 'unsafe-inline'",
                "img-src 'self' data: https://avatars.githubusercontent.com", "font-src 'self' data:",
                "connect-src 'self'", "object-src 'none'", "base-uri 'self'", "form-action 'self'",
                "frame-ancestors 'none'"};
        for (var response : new Api.Res[] {api.get("/some/route"), api.withCookie(user).get("/api/v1/me"),
                api.get("/api/v1/nope"), api.get("/api/v1/info")}) {
            assertThat(response.header("Content-Security-Policy")).contains(expected);
            assertThat(response.header("Referrer-Policy")).isEqualTo("no-referrer");
            assertThat(response.header("X-Content-Type-Options")).isEqualTo("nosniff");
        }
    }

    @Test
    void theBasePolicyNamesNoHostBesidesTheAvatarCdnAndOpensNoWorkerNoBlobNoEval() {
        var csp = api.get("/some/route").header("Content-Security-Policy");

        assertThat(java.util.regex.Pattern.compile("https?://[^\\s;]+").matcher(csp).results()
                .map(java.util.regex.MatchResult::group).distinct().toList())
                .containsExactly("https://avatars.githubusercontent.com");
        assertThat(csp).doesNotContain("worker-src").doesNotContain("blob:").doesNotContain("'unsafe-eval'");
    }

    @Test
    void healthIsPublicAndTheRestOfTheActuatorNeedsASessionWithoutAManagementPort() {
        assertThat(api.get("/actuator/health").expect(200).<String>json("$.status")).isEqualTo("UP");
        api.get("/actuator/prometheus").expectProblem(401, "unauthorized");
    }
}
