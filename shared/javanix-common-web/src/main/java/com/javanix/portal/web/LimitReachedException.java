package com.javanix.portal.web;

/** A per-user limit of the app is reached; maps to 422 {@code limit_reached}. */
public class LimitReachedException extends RuntimeException {

    public LimitReachedException() {
        super(ProblemCodes.LIMIT_REACHED);
    }
}
