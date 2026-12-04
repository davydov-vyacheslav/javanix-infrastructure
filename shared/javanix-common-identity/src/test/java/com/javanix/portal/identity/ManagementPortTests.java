package com.javanix.portal.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.javanix.portal.identity.testapp.TestApp;
import com.javanix.portal.testkit.PortalTestInfra;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;

/**
 * The production setup: the actuator on a management port of its own, which is never routed to the internet. With a real
 * server and a real management port the probes and Prometheus answer on that port, and the app port answers none.
 */
@SpringBootTest(classes = TestApp.class, webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "management.server.port=0")
@AutoConfigureMockMvc
@Import(PortalTestInfra.class)
class ManagementPortTests {

    private static final HttpClient HTTP = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NEVER).build();

    @Value("${local.server.port}") int appPort;
    @Value("${local.management.port}") int managementPort;

    private static HttpResponse<String> get(int port, String path) throws Exception {
        return HTTP.send(HttpRequest.newBuilder(URI.create("http://localhost:" + port + path)).build(),
                HttpResponse.BodyHandlers.ofString());
    }

    @Test
    void theManagementPortIsNotTheAppPort() {
        assertThat(managementPort).isNotEqualTo(appPort).isPositive();
    }

    @Test
    void theProbesAnswerOnTheManagementPort() throws Exception {
        for (var probe : new String[] {"/actuator/health", "/actuator/health/liveness", "/actuator/health/readiness"}) {
            var res = get(managementPort, probe);
            assertThat(res.statusCode()).as(probe).isEqualTo(200);
            assertThat(res.body()).contains("\"UP\"");
        }
    }

    @Test
    void prometheusAnswersOnTheManagementPortWithoutASession() throws Exception {
        var res = get(managementPort, "/actuator/prometheus");

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).contains("jvm_memory_used_bytes");
    }

    @Test
    void theAppPortAnswersNoActuatorPath() throws Exception {
        for (var path : new String[] {"/actuator", "/actuator/health", "/actuator/health/readiness", "/actuator/prometheus"}) {
            var res = get(appPort, path);
            assertThat(res.statusCode()).as(path).isIn(401, 404); // never 200: nothing of the actuator is behind the Ingress
            assertThat(res.body()).as(path).doesNotContain("\"UP\"").doesNotContain("jvm_memory");
        }
    }
}
