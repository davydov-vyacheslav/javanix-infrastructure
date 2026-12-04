package com.javanix.portal.identity;

import java.util.UUID;

/**
 * The one thing an app provides for sign-in: turn the IdP profile into the app's user. The library validates the ID
 * token and builds the session; the user table, the credential and the sign-up event stay in the app (step 2 of the
 * shared code moves the generic part).
 */
public interface PortalAccounts {

    /**
     * Logs the user in or creates it.
     *
     * @param signUpLocale one of {@code portal.security.sign-up-locales}, from the callback's Accept-Language
     * @return the user id that becomes {@link UserPrincipal#id()}
     * @throws AccountDisabledException when the account is disabled: the login fails and no session is created
     */
    UUID loginOrCreate(ExternalProfile profile, String signUpLocale);
}
