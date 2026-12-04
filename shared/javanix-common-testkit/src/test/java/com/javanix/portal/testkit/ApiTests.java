package com.javanix.portal.testkit;

import static org.assertj.core.api.Assertions.assertThat;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.ProblemDetail;
import org.springframework.http.HttpStatus;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

class ApiTests {

    @RestController
    static class Echo {

        @GetMapping("/")
        String home(HttpServletResponse response) {
            response.addCookie(new Cookie("XSRF-TOKEN", "tok123"));
            return "home";
        }

        @GetMapping("/headers")
        Map<String, String> headers(@RequestHeader(value = "X-Custom", required = false) String custom,
                @RequestHeader(value = "Accept", required = false) String accept) {
            return Map.of("custom", String.valueOf(custom), "accept", String.valueOf(accept));
        }

        @PutMapping("/thing")
        Map<String, String> put(@RequestBody String body, @RequestHeader(value = "X-XSRF-TOKEN", required = false) String csrf,
                jakarta.servlet.http.HttpServletRequest request) {
            var session = request.getCookies() == null ? "-" : java.util.Arrays.stream(request.getCookies())
                    .filter(c -> c.getName().equals("SESSION")).map(Cookie::getValue).findFirst().orElse("-");
            return Map.of("body", body, "csrf", String.valueOf(csrf), "session", session);
        }

        @GetMapping("/problem")
        ProblemDetail problem() {
            var p = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, "gone");
            p.setProperty("code", "not_found");
            return p;
        }
    }

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new Echo()).build();
    private final Api api = new Api(mvc);

    @Test
    void aNonGetCallCarriesTheCsrfTokenTheServerIssuedAndTheSessionOfTheUser() {
        Api.SessionCarrier user = () -> new Cookie("SESSION", "abc");

        var res = api.as(user).put("/thing", "{\"a\":1}").expect(200);

        assertThat(res.<String>json("$.csrf")).isEqualTo("tok123");
        assertThat(res.<String>json("$.session")).isEqualTo("abc");
        assertThat(res.<String>json("$.body")).isEqualTo("{\"a\":1}");
    }

    @Test
    void aUserWithoutASessionFailsWithAnExplanation() {
        Api.SessionCarrier nobody = () -> null;

        org.assertj.core.api.Assertions.assertThatThrownBy(() -> api.as(nobody))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cookie() returned null").hasMessageContaining("test fixtures");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> api.as(null))
                .isInstanceOf(IllegalArgumentException.class).hasMessageContaining("Api.as(null)");
    }

    @Test
    void noCsrfSendsNoTokenAndGetNeverDoes() {
        assertThat(api.noCsrf().put("/thing", "{}").expect(200).<String>json("$.csrf")).isEqualTo("null");
    }

    @Test
    void headersAndAcceptArePassedOnEveryRequest() {
        var res = api.withHeader("X-Custom", "yes").accepting("application/json").get("/headers").expect(200);

        assertThat(res.<String>json("$.custom")).isEqualTo("yes");
        assertThat(res.<String>json("$.accept")).isEqualTo("application/json");
    }

    @Test
    void expectProblemChecksStatusContentTypeAndCode() {
        api.get("/problem").expectProblem(404, "not_found").expectNotFound();
    }

    @Test
    void sendTakesAnyMethodAndTheApiIsImmutable() {
        var withHeader = api.withHeader("X-Custom", "a");

        assertThat(api.get("/headers").<String>json("$.custom")).isEqualTo("null");
        assertThat(withHeader.get("/headers").<String>json("$.custom")).isEqualTo("a");
        api.send(HttpMethod.PUT, "/thing", "{}").expect(200);
    }

    @Test
    void parallelRunsCallsAtTheSameTimeAndKeepsTheOrderOfTheResults() {
        var results = Parallel.run(java.util.List.of(() -> 1, () -> 2, () -> 3));

        assertThat(results).containsExactly(1, 2, 3);
    }
}
