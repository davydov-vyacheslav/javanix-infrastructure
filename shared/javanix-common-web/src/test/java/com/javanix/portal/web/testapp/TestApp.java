package com.javanix.portal.web.testapp;

import com.javanix.portal.web.LimitReachedException;
import com.javanix.portal.web.NotFoundException;
import com.javanix.portal.web.RuleViolationException;
import jakarta.validation.constraints.Min;
import java.util.Map;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** A minimal portal app for the tests: a few endpoints that throw what the shared advice maps. */
@SpringBootApplication
public class TestApp {

    @RestController
    @Validated
    static class Endpoints {

        @GetMapping("/api/range")
        String range(@RequestParam @Min(1) int limit) {
            return "ok " + limit;
        }

        @GetMapping("/api/missing")
        String missing() {
            throw new NotFoundException();
        }

        @GetMapping("/api/limit")
        String limit() {
            throw new LimitReachedException();
        }

        @GetMapping("/api/rule")
        String rule() {
            throw new RuleViolationException(HttpStatus.CONFLICT, "connection_exists");
        }

        @GetMapping("/api/timeout")
        String timeout() {
            throw new org.springframework.dao.QueryTimeoutException("slow");
        }

        @PostMapping("/api/echo")
        Map<String, Object> echo(@RequestBody Map<String, Object> body) {
            return body;
        }
    }
}
