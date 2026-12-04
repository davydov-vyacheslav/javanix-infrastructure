package com.javanix.portal.identity.testapp;

import com.javanix.portal.identity.UserPrincipal;
import jakarta.servlet.http.Cookie;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.UUID;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.session.MapSessionRepository;
import org.springframework.session.Session;

/** Test helpers for the in-memory session store of {@link TestApp}: a signed-in session, and the id inside a cookie. */
public final class Sessions {

    private Sessions() {
    }

    public static Cookie signedIn(MapSessionRepository sessions, UUID userId) {
        var session = sessions.createSession();
        var principal = new UserPrincipal(userId, null);
        var context = new SecurityContextImpl(
                UsernamePasswordAuthenticationToken.authenticated(principal, null, principal.getAuthorities()));
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        sessions.save(session);
        return new Cookie("SESSION", Base64.getEncoder().encodeToString(session.getId().getBytes(StandardCharsets.UTF_8)));
    }

    public static String sessionId(Cookie cookie) {
        return new String(Base64.getDecoder().decode(cookie.getValue()), StandardCharsets.UTF_8);
    }

    public static Session find(MapSessionRepository sessions, Cookie cookie) {
        return sessions.findById(sessionId(cookie));
    }
}
