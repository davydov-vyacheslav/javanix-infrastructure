package com.javanix.portal.web.autoconfigure;

import com.javanix.portal.web.InvalidRequestException;
import com.javanix.portal.web.LimitReachedException;
import com.javanix.portal.web.NotFoundException;
import com.javanix.portal.web.PayloadTooLargeException;
import com.javanix.portal.web.ProblemCodes;
import com.javanix.portal.web.Problems;
import com.javanix.portal.web.RuleViolationException;
import com.javanix.portal.web.Violation;
import jakarta.validation.ConstraintViolationException;
import java.util.ArrayList;
import java.util.List;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

/**
 * Maps the generic exceptions, and the generated Bean Validation of request bodies, to problem+json. Both kinds of
 * validation failure give the same {@code validation} problem with {@code errors[]}. Ahead of Boot's default
 * handler, which has no {@code code}, and just behind the security problems; an app advice with its own exceptions
 * needs no order, one that overrides a mapping of this class uses {@code @Order(Ordered.HIGHEST_PRECEDENCE)}.
 * Details are static: nothing user-controlled is echoed.
 */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
class ProblemAdvice {

    @ExceptionHandler(InvalidRequestException.class)
    ProblemDetail invalid(InvalidRequestException ex) {
        return validation(ex.errors());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalidBody(MethodArgumentNotValidException ex) {
        var binding = ex.getBindingResult();
        var errors = new ArrayList<Violation>();
        binding.getFieldErrors().forEach(e -> errors.add(new Violation(e.getField(), e.getDefaultMessage())));
        binding.getGlobalErrors().forEach(e -> errors.add(new Violation("body", e.getDefaultMessage())));
        return validation(errors);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ProblemDetail unreadable(HttpMessageNotReadableException ex) {
        return Problems.of(HttpStatus.BAD_REQUEST, ProblemCodes.VALIDATION, "Invalid request.");
    }

    // a path or query value that is not what the contract allows (e.g. a value outside an enum); the value is not echoed
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    ProblemDetail badParameter(MethodArgumentTypeMismatchException ex) {
        return Problems.of(HttpStatus.BAD_REQUEST, ProblemCodes.VALIDATION, "Invalid request.");
    }

    // constraints on path and query parameters of the generated interface (ranges, lengths); details are not echoed
    @ExceptionHandler({ConstraintViolationException.class, HandlerMethodValidationException.class})
    ProblemDetail invalidParameter(Exception ex) {
        return Problems.of(HttpStatus.BAD_REQUEST, ProblemCodes.VALIDATION, "Invalid request.");
    }

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail notFound(NotFoundException ex) {
        return Problems.of(HttpStatus.NOT_FOUND, ProblemCodes.NOT_FOUND, "Not found.");
    }

    @ExceptionHandler(PayloadTooLargeException.class)
    ProblemDetail tooLarge(PayloadTooLargeException ex) {
        return Problems.of(HttpStatus.CONTENT_TOO_LARGE, ProblemCodes.PAYLOAD_TOO_LARGE,
                "The request body is too large.");
    }

    @ExceptionHandler(LimitReachedException.class)
    ProblemDetail limitReached(LimitReachedException ex) {
        return Problems.of(HttpStatus.UNPROCESSABLE_CONTENT, ProblemCodes.LIMIT_REACHED,
                "A limit of the account is reached.");
    }

    @ExceptionHandler(RuleViolationException.class)
    ProblemDetail ruleViolation(RuleViolationException ex) {
        return Problems.of(ex.status(), ex.code(), "The request breaks a rule.");
    }

    private static ProblemDetail validation(List<Violation> errors) {
        var p = Problems.of(HttpStatus.BAD_REQUEST, ProblemCodes.VALIDATION, "Invalid request.");
        p.setProperty("errors", errors);
        return p;
    }
}
