package com.javanix.portal.web;

import org.springframework.http.HttpStatus;

/** A domain rule was broken; maps to the given status (409 or 422) with a stable {@code code}. Nothing was changed. */
public class RuleViolationException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public RuleViolationException(HttpStatus status, String code) {
        super(code);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
