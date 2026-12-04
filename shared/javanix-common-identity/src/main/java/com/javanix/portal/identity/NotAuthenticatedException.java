package com.javanix.portal.identity;

/** The request has no authenticated, existing, enabled user; mapped to 401 {@code unauthorized}. */
public class NotAuthenticatedException extends RuntimeException {

    public NotAuthenticatedException() {
        super("Authentication is required.");
    }
}
