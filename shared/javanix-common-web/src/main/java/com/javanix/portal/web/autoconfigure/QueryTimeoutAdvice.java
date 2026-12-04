package com.javanix.portal.web.autoconfigure;

import com.javanix.portal.web.ProblemCodes;
import com.javanix.portal.web.Problems;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/** A public query that ran longer than its statement timeout gave its connection back; the client may retry later. */
@RestControllerAdvice
@Order(Ordered.HIGHEST_PRECEDENCE + 10)
class QueryTimeoutAdvice {

    @ExceptionHandler({org.springframework.dao.QueryTimeoutException.class, jakarta.persistence.QueryTimeoutException.class})
    ProblemDetail timeout(Exception ex) {
        return Problems.of(HttpStatus.SERVICE_UNAVAILABLE, ProblemCodes.TIMEOUT, "The request took too long.");
    }
}
