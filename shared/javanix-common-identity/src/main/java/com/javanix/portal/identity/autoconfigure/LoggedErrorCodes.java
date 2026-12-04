package com.javanix.portal.identity.autoconfigure;

import java.util.Set;

/** What of an OAuth failure may reach the log: only a standard error code, never a value that came from the request. */
final class LoggedErrorCodes {

    /** Standard OAuth 2.0 and OpenID Connect error codes plus the ones Spring Security raises itself. */
    private static final Set<String> KNOWN = Set.of("invalid_request",
            "unauthorized_client", "access_denied", "unsupported_response_type", "invalid_scope", "server_error",
            "temporarily_unavailable", "invalid_client", "invalid_grant", "unsupported_grant_type", "invalid_token",
            "login_required", "consent_required", "interaction_required", "account_selection_required",
            "invalid_id_token", "invalid_nonce", "invalid_state_parameter", "authorization_request_not_found",
            "invalid_redirect_uri_parameter", "invalid_user_info_response", "invalid_token_response");

    private LoggedErrorCodes() {
    }

    static String of(String code) {
        return code != null && KNOWN.contains(code) ? code : "other";
    }
}
