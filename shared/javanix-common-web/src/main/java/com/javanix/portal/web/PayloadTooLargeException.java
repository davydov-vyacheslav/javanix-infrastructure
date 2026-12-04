package com.javanix.portal.web;

/** A request body is larger than {@link PortalLimits#maxBodyBytes()}; maps to 413 {@code payload_too_large}. */
public class PayloadTooLargeException extends RuntimeException {

    public PayloadTooLargeException() {
        super(ProblemCodes.PAYLOAD_TOO_LARGE);
    }
}
