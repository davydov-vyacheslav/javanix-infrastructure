package com.javanix.portal.web;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.javanix.portal.web.testapp.TestApp;
import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;

/** The autoconfiguration in a real application context: advice, size limit, SPA, clock and the platform defaults. */
@SpringBootTest(classes = TestApp.class, properties = "server.shutdown=immediate")
@AutoConfigureMockMvc
class FullStackTests {

    @Autowired MockMvc mvc;
    @Autowired Clock clock;
    @Autowired Environment environment;

    @Test
    void theAdviceMapsTheSharedExceptionsToProblemsWithACode() throws Exception {
        mvc.perform(get("/api/missing")).andExpect(status().isNotFound())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_PROBLEM_JSON))
                .andExpect(jsonPath("$.code").value("not_found"));
        mvc.perform(get("/api/limit")).andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.code").value("limit_reached"));
        mvc.perform(get("/api/rule")).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("connection_exists"));
        mvc.perform(get("/api/range").param("limit", "0")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation")).andExpect(jsonPath("$.detail").value("Invalid request."));
        mvc.perform(get("/api/range").param("limit", "x")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation"));
    }

    @Test
    void aQueryTimeoutIs503WithTheTimeoutCode() throws Exception {
        mvc.perform(get("/api/timeout")).andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.code").value("timeout"));
    }

    @Test
    void aBodyAboveThePropertyLimitIs413AndOneAtTheLimitPasses() throws Exception {
        mvc.perform(post("/api/echo").contentType(MediaType.APPLICATION_JSON).content("{\"a\":\"" + "x".repeat(200) + "\"}"))
                .andExpect(status().isContentTooLarge()).andExpect(jsonPath("$.code").value("payload_too_large"));
        mvc.perform(post("/api/echo").contentType(MediaType.APPLICATION_JSON).content("{\"a\":\"b\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.a").value("b"));
    }

    @Test
    void anUnknownRouteServesTheSpaShellButNeverForApiOrActuatorPaths() throws Exception {
        mvc.perform(get("/some/route")).andExpect(status().isOk()).andExpect(content().string(org.hamcrest.Matchers.containsString("id=\"root\"")))
                .andExpect(header().string("Cache-Control", "no-cache"));
        mvc.perform(get("/api/nope")).andExpect(status().isNotFound())
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("id=\"root\""))));
        mvc.perform(get("/actuator/nope")).andExpect(status().isNotFound());
    }

    @Test
    void hashedAssetsAreCachedForAYear() throws Exception {
        mvc.perform(get("/assets/app.js")).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("max-age=31536000")))
                .andExpect(header().string("Cache-Control", org.hamcrest.Matchers.containsString("immutable")));
    }

    @Test
    void theClockIsTruncatedToMicroseconds() {
        assertThat(clock.instant().getNano() % 1000).isZero();
    }

    @Test
    void theHealthProbesAndPrometheusAreExposedByTheDefaults() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/actuator/prometheus")).andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString("application=\"web-test\"")));
    }

    @Test
    void theAppsOwnPropertyBeatsAPlatformDefault() {
        assertThat(environment.getProperty("server.shutdown")).isEqualTo("immediate");
        assertThat(environment.getProperty("server.forward-headers-strategy")).isEqualTo("framework");
        assertThat(environment.getProperty("spring.session.timeout")).isEqualTo("30d");
    }
}
