package com.javanix.portal.identity.testapp;

import com.javanix.portal.identity.AccountDisabledException;
import com.javanix.portal.identity.ExternalProfile;
import com.javanix.portal.identity.PortalAccounts;
import com.javanix.portal.identity.UserPrincipal;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.session.MapSessionRepository;
import org.springframework.session.config.annotation.web.http.EnableSpringHttpSession;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/** A minimal portal app for the tests: an in-memory session store, an in-memory account SPI and four endpoints. */
@SpringBootApplication
public class TestApp {

    @Configuration(proxyBeanMethods = false)
    @EnableSpringHttpSession
    static class Sessions {

        @Bean
        MapSessionRepository sessionRepository() {
            return new MapSessionRepository(new ConcurrentHashMap<>());
        }
    }

    @Bean
    TestAccounts accounts() {
        return new TestAccounts();
    }

    /** The app's part of sign-in: one user per IdP {@code sub}, with a record of what the library passed in. */
    public static class TestAccounts implements PortalAccounts {

        public record Login(ExternalProfile profile, String locale) {
        }

        private final Map<String, UUID> users = new ConcurrentHashMap<>();
        public final Set<String> disabled = ConcurrentHashMap.newKeySet();
        public final List<Login> logins = new CopyOnWriteArrayList<>();

        @Override
        public UUID loginOrCreate(ExternalProfile profile, String signUpLocale) {
            logins.add(new Login(profile, signUpLocale));
            if (disabled.contains(profile.externalId())) {
                throw new AccountDisabledException();
            }
            return users.computeIfAbsent(profile.externalId(), sub -> UUID.randomUUID());
        }

        public UUID idOf(String sub) {
            return users.get(sub);
        }

        public Login last() {
            return logins.getLast();
        }
    }

    @RestController
    @RequestMapping("/api/v1")
    static class Endpoints {

        @GetMapping("/me")
        Map<String, Object> me(@AuthenticationPrincipal UserPrincipal principal) {
            return Map.of("id", principal.id().toString());
        }

        @GetMapping("/info")
        Map<String, String> info() {
            return Map.of("version", "test");
        }

        @PatchMapping("/settings")
        ResponseEntity<Void> settings() {
            return ResponseEntity.noContent().build();
        }

        @DeleteMapping("/me")
        ResponseEntity<Void> deleteMe() {
            return ResponseEntity.noContent().build();
        }
    }
}
