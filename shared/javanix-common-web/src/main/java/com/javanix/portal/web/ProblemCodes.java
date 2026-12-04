package com.javanix.portal.web;

/** The stable problem codes this library produces; an app adds its own next to them. */
public final class ProblemCodes {

    public static final String VALIDATION = "validation";
    public static final String NOT_FOUND = "not_found";
    public static final String PAYLOAD_TOO_LARGE = "payload_too_large";
    public static final String LIMIT_REACHED = "limit_reached";
    public static final String TIMEOUT = "timeout";

    private ProblemCodes() {
    }
}
