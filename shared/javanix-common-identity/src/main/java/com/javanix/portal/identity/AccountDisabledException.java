package com.javanix.portal.identity;

/** Login of an account that is disabled. */
public class AccountDisabledException extends RuntimeException {

    public AccountDisabledException() {
        super("Account is disabled.");
    }
}
