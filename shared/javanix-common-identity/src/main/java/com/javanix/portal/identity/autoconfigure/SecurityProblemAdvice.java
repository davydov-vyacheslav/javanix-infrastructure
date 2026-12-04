package com.javanix.portal.identity.autoconfigure;

import com.javanix.portal.identity.NotAuthenticatedException;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * The security problems (authentication, CSRF, access) with a stable {@code code}; ahead of Boot's generic handler,
 * which has none. Also serves the security filters (via {@link ProblemSecurityHandlers}). Details are static: nothing
 * user-controlled is echoed.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE)
class SecurityProblemAdvice {

    @ExceptionHandler({NotAuthenticatedException.class, AuthenticationException.class})
    ProblemDetail unauthorized(Exception ex) {
        return problem(HttpStatus.UNAUTHORIZED, "unauthorized", "Authentication is required.");
    }

    @ExceptionHandler(CsrfException.class)
    ProblemDetail csrf(CsrfException ex) {
        return problem(HttpStatus.FORBIDDEN, "csrf", "Missing or invalid X-XSRF-TOKEN header.");
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail forbidden(AccessDeniedException ex) {
        return problem(HttpStatus.FORBIDDEN, "forbidden", "Access denied.");
    }

    private static ProblemDetail problem(HttpStatus status, String code, String detail) {
        var problem = ProblemDetail.forStatusAndDetail(status, detail);
        problem.setTitle(status.getReasonPhrase());
        problem.setProperty("code", code);
        return problem;
    }
}
