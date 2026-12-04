package com.javanix.portal.testkit;

import static org.assertj.core.api.Assertions.assertThat;

import com.nimbusds.jwt.SignedJWT;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Base64;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.web.util.UriComponentsBuilder;

/** The stub enforces what the real server does, so a completed login in a test proves the app sends it right. */
class OidcStubTests {

    private OidcStub idp;
    private final HttpClient http = HttpClient.newHttpClient();

    @BeforeEach
    void start() {
        idp = new OidcStub();
    }

    @AfterEach
    void stop() {
        idp.stop();
    }

    private static final String VERIFIER = "v".repeat(43);

    private static String challenge() throws Exception {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(VERIFIER.getBytes(StandardCharsets.US_ASCII)));
    }

    private HttpResponse<String> exchange(String grantType, String code, String redirectUri, String secret) throws Exception {
        var form = UriComponentsBuilder.newInstance().queryParam("grant_type", grantType).queryParam("code", code)
                .queryParam("redirect_uri", redirectUri).queryParam("code_verifier", VERIFIER).build().getQuery();
        var basic = Base64.getEncoder().encodeToString((OidcStub.CLIENT_ID + ":" + secret).getBytes(StandardCharsets.UTF_8));
        return http.send(HttpRequest.newBuilder(URI.create(idp.issuer() + "/oauth2/token"))
                .header("Authorization", "Basic " + basic).header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(form)).build(), HttpResponse.BodyHandlers.ofString());
    }

    private String issue() throws Exception {
        var code = UUID.randomUUID().toString();
        idp.issueCode(code, idp.issuer() + "/oauth2/authorize?nonce=n&redirect_uri=http://app/cb&code_challenge=" + challenge());
        return code;
    }

    @ParameterizedTest
    @CsvSource({"authorization_code, http://app/cb, 200", "authorization_code, http://other/cb, 400",
            "refresh_token, http://app/cb, 400"})
    void theProviderChecksGrantTypeAndRedirectUriOfTheCodeExchange(String grantType, String redirectUri, int status)
            throws Exception {
        assertThat(exchange(grantType, issue(), redirectUri, OidcStub.CLIENT_SECRET).statusCode()).isEqualTo(status);
    }

    @Test
    void aWrongClientSecretIsRejected() throws Exception {
        assertThat(exchange("authorization_code", issue(), "http://app/cb", "wrong").statusCode()).isEqualTo(400);
    }

    @Test
    void aCodeIsSingleUse() throws Exception {
        var code = issue();

        assertThat(exchange("authorization_code", code, "http://app/cb", OidcStub.CLIENT_SECRET).statusCode()).isEqualTo(200);
        assertThat(exchange("authorization_code", code, "http://app/cb", OidcStub.CLIENT_SECRET).statusCode()).isEqualTo(400);
    }

    @Test
    void theIdTokenCarriesTheDefaultProfileAndTheTweaks() throws Exception {
        var code = UUID.randomUUID().toString();
        idp.issueCode(code, idp.issuer() + "/oauth2/authorize?nonce=n1&redirect_uri=http://app/cb&code_challenge=" + challenge(),
                c -> c.subject("someone").claim("picture", null));

        var body = exchange("authorization_code", code, "http://app/cb", OidcStub.CLIENT_SECRET).body();
        var idToken = body.replaceAll(".*\"id_token\":\"([^\"]+)\".*", "$1");
        var claims = SignedJWT.parse(idToken).getJWTClaimsSet();

        assertThat(claims.getSubject()).isEqualTo("someone");
        assertThat(claims.getIssuer()).isEqualTo(idp.issuer());
        assertThat(claims.getClaim("nonce")).isEqualTo("n1");
        assertThat(claims.getClaim("preferred_username")).isEqualTo("octo");
        assertThat(claims.getClaim("picture")).isNull();
        assertThat(body).contains(OidcStub.ACCESS_TOKEN);
    }

    @Test
    void theTokenEndpointCanBeMadeToFail() throws Exception {
        idp.failTokenEndpoint = true;

        assertThat(exchange("authorization_code", issue(), "http://app/cb", OidcStub.CLIENT_SECRET).statusCode()).isEqualTo(502);
    }

    @Test
    void theKeysAreServed() throws Exception {
        var res = http.send(HttpRequest.newBuilder(URI.create(idp.issuer() + "/oauth2/jwks")).build(), HttpResponse.BodyHandlers.ofString());

        assertThat(res.statusCode()).isEqualTo(200);
        assertThat(res.body()).contains("\"kid\":\"test-key\"").doesNotContain("\"d\":");
    }
}
