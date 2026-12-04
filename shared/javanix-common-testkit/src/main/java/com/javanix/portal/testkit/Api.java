package com.javanix.portal.testkit;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

/**
 * Immutable request DSL over MockMvc; see {@link PortalIntegrationTest}. Non-GET calls carry a CSRF token unless
 * {@link #noCsrf()}.
 *
 * <pre>{@code
 * api.as(userA).patch("/api/v1/settings", body).expect(200);   // userA is a SessionCarrier
 * api.get("/api/v1/me").expectProblem(401, "unauthorized");    // anonymous
 * }</pre>
 */
public class Api {

    private final MockMvc mvc;
    private final Cookie session;
    private final boolean csrf;
    private final String accept;
    private final Map<String, String> headers;

    /** What the DSL needs of a test user: the session cookie. The app's test user type implements it. */
    public interface SessionCarrier {
        Cookie cookie();
    }

    public Api(MockMvc mvc) {
        this(mvc, null, true, null, Map.of());
    }

    private Api(MockMvc mvc, Cookie session, boolean csrf, String accept, Map<String, String> headers) {
        this.mvc = mvc;
        this.session = session;
        this.csrf = csrf;
        this.accept = accept;
        this.headers = headers;
    }

    /**
     * Calls as this user. The user type of the app implements {@link SessionCarrier}; its {@code cookie()} is the SESSION
     * cookie of a signed-in session, so a user that has no session yet (not created through the app's test fixtures) is
     * a test setup mistake and fails here with that message, not later as a mysterious 401.
     */
    public Api as(SessionCarrier user) {
        if (user == null) {
            throw new IllegalArgumentException("Api.as(null): pass a test user created by the app's test fixtures");
        }
        var cookie = user.cookie();
        if (cookie == null) {
            throw new IllegalArgumentException("SessionCarrier.cookie() returned null: " + user
                    + " has no session. Create the user through the app's test fixtures (the TestUsers of the app), which "
                    + "signs it in and keeps the SESSION cookie.");
        }
        return withCookie(cookie);
    }

    public Api withCookie(Cookie cookie) {
        return new Api(mvc, cookie, csrf, accept, headers);
    }

    public Api noCsrf() {
        return new Api(mvc, session, false, accept, headers);
    }

    /** Sends this {@code Accept} header with every request (none by default). */
    public Api accepting(String accept) {
        return new Api(mvc, session, csrf, accept, headers);
    }

    /** Sends this request header with every request. */
    public Api withHeader(String name, String value) {
        var all = new LinkedHashMap<>(headers);
        all.put(name, value);
        return new Api(mvc, session, csrf, accept, all);
    }

    /** @param uriVars values for {@code {name}} placeholders of the path, encoded by MockMvc (use for free text) */
    public Res get(String path, Object... uriVars) {
        return send(HttpMethod.GET, path, null, uriVars);
    }

    public Res post(String path) {
        return send(HttpMethod.POST, path, null);
    }

    public Res put(String path, String json) {
        return send(HttpMethod.PUT, path, json);
    }

    public Res patch(String path, String json) {
        return send(HttpMethod.PATCH, path, json);
    }

    public Res delete(String path) {
        return send(HttpMethod.DELETE, path, null);
    }

    public Res send(HttpMethod method, String path, String json, Object... uriVars) {
        try {
            var request = MockMvcRequestBuilders.request(method, path, uriVars);
            if (json != null) {
                request.contentType(MediaType.APPLICATION_JSON).content(json);
            }
            if (accept != null) {
                request.header("Accept", accept);
            }
            headers.forEach(request::header);
            if (session != null) {
                request.cookie(session);
            }
            if (csrf && method != HttpMethod.GET) {
                // spring-security-test's csrf() would permanently swap the shared app's token repository
                var token = mvc.perform(MockMvcRequestBuilders.get("/")).andReturn().getResponse()
                        .getCookie("XSRF-TOKEN").getValue();
                request.cookie(new Cookie("XSRF-TOKEN", token)).header("X-XSRF-TOKEN", token);
            }
            return new Res(mvc.perform(request).andReturn().getResponse());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public record Res(MockHttpServletResponse raw) {

        public Res expect(int status) {
            assertThat(raw.getStatus()).as(body()).isEqualTo(status);
            return this;
        }

        /** Status, problem+json content type and (if not null) the {@code code} field. */
        public Res expectProblem(int status, String code) {
            expect(status);
            assertThat(raw.getContentType()).startsWith(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            if (code != null) {
                assertThat(this.<String>json("$.code")).isEqualTo(code);
            }
            return this;
        }

        public Res expectNotFound() {
            return expectProblem(404, null);
        }

        public String body() {
            try {
                return raw.getContentAsString();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        }

        public <T> T json(String path) {
            return JsonPath.read(body(), path);
        }

        public String header(String name) {
            return raw.getHeader(name);
        }

        /** Raw Set-Cookie header (attributes included) for the cookie. */
        public String setCookie(String name) {
            return raw.getHeaders("Set-Cookie").stream().filter(h -> h.startsWith(name + "=")).findFirst().orElseThrow();
        }

        public Cookie cookie(String name) {
            return raw.getCookie(name);
        }
    }
}
