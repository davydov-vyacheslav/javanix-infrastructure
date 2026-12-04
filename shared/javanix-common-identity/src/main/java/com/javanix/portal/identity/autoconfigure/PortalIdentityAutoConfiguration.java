package com.javanix.portal.identity.autoconfigure;

import com.javanix.portal.identity.IdpProperties;
import com.javanix.portal.identity.PortalAccounts;
import com.javanix.portal.identity.PortalPaths;
import com.javanix.portal.identity.PortalProperties;
import com.javanix.portal.identity.PortalSecurityCustomizer;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.actuate.autoconfigure.web.server.ConditionalOnManagementPort;
import org.springframework.boot.actuate.autoconfigure.web.server.ManagementPortType;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.security.autoconfigure.actuate.web.servlet.EndpointRequest;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.core.Authentication;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClient;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserRequest;
import org.springframework.security.oauth2.client.oidc.web.logout.OidcClientInitiatedLogoutSuccessHandler;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;
import org.springframework.security.web.authentication.logout.LogoutSuccessHandler;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;
import org.springframework.security.web.savedrequest.NullRequestCache;
import org.springframework.session.web.http.CookieSerializer;
import org.springframework.session.web.http.DefaultCookieSerializer;
import org.springframework.web.servlet.HandlerExceptionResolver;
import tools.jackson.databind.json.JsonMapper;

/**
 * The OIDC client login and the session security of a portal app, switched on by the classes on the classpath and
 * {@code portal.security.enabled} (default true). The app provides a {@link PortalAccounts} bean and the properties
 * {@code portal.auth.idp.*}; what differs per app goes through {@code portal.security.*} and
 * {@link PortalSecurityCustomizer} beans. The beans back off when the app defines its own of the same type.
 */
@AutoConfiguration(beforeName = {
        "org.springframework.boot.security.autoconfigure.web.servlet.ServletWebSecurityAutoConfiguration",
        "org.springframework.boot.security.autoconfigure.SecurityAutoConfiguration",
        "org.springframework.boot.security.oauth2.client.autoconfigure.servlet.OAuth2ClientWebSecurityAutoConfiguration"})
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass({HttpSecurity.class, ClientRegistration.class, CookieSerializer.class})
@ConditionalOnProperty(prefix = "portal.security", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties({IdpProperties.class, PortalProperties.class})
public class PortalIdentityAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(PortalIdentityAutoConfiguration.class);

    // Explicit rather than server.servlet.session.cookie.*: Boot applies those only through an embedded web
    // server, so the SESSION cookie in the MockMvc tests lost HttpOnly. Secure is derived from the request scheme, so it
    // is set behind a proxy (X-Forwarded-Proto) and off on plain http://localhost. The cookie is written once, when the
    // session is created, so its Max-Age is the session timeout: 30 days from sign-in. (A cookie that rolled with the
    // server-side window would have to be rewritten on every response; after the 30 days the user signs in again, which
    // the IdP session usually makes silent.)
    @Bean
    CookieSerializer cookieSerializer(@Value("${spring.session.timeout:30d}") Duration sessionTimeout) {
        var serializer = new DefaultCookieSerializer();
        serializer.setCookieName("SESSION");
        serializer.setUseHttpOnlyCookie(true);
        serializer.setSameSite("Lax");
        serializer.setCookiePath("/");
        serializer.setCookieMaxAge((int) sessionTimeout.toSeconds());
        return serializer;
    }

    @Bean
    ClientRegistrationRepository clientRegistrations(IdpProperties idp) {
        return new InMemoryClientRegistrationRepository(idp.registration());
    }

    @Bean
    ManagementPortGuard managementPortGuard(@Value("${management.server.port:#{null}}") Integer managementPort,
            @Value("${server.port:8080}") int serverPort, @Value("${spring.aot.enabled:false}") boolean aot) {
        return new ManagementPortGuard(managementPort, serverPort, aot);
    }

    @Bean
    SecurityProblemAdvice securityProblemAdvice() {
        return new SecurityProblemAdvice();
    }

    @Bean
    ProblemSecurityHandlers problemSecurityHandlers(
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        return new ProblemSecurityHandlers(resolver);
    }

    @Bean
    OAuth2UserService<OidcUserRequest, OidcUser> idpUserService(PortalAccounts accounts, PortalProperties portal) {
        return new IdpUserService(accounts, portal.security().signUpLocales());
    }

    @Bean
    AuthenticationSuccessHandler loginSuccessHandler(@Value("${spring.session.timeout:30d}") Duration sessionTtl) {
        return new LoginSuccessHandler(sessionTtl);
    }

    // The platform handler builds the end-session URL (hint, post-logout return) and falls back to "/" without an OIDC
    // login; only the response differs, since a 302 would be followed cross-origin by the SPA's fetch.
    @Bean
    LogoutSuccessHandler logoutSuccessHandler(ClientRegistrationRepository registrations, JsonMapper json) {
        var handler = new OidcClientInitiatedLogoutSuccessHandler(registrations) {
            @Override
            public void onLogoutSuccess(HttpServletRequest request, HttpServletResponse response,
                    Authentication authentication) throws IOException {
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
                json.writeValue(response.getOutputStream(),
                        Map.of("redirectUrl", determineTargetUrl(request, response, authentication)));
            }
        };
        handler.setPostLogoutRedirectUri("{baseUrl}/");
        return handler;
    }

    // On a separate management port the actuator is open there (the port is never routed to the internet) and
    // EndpointRequest matches nothing on the app port, where /actuator/** is then plain not-found.
    @Bean
    @Order(1)
    @ConditionalOnManagementPort(ManagementPortType.DIFFERENT)
    SecurityFilterChain managementSecurityFilterChain(HttpSecurity http) throws Exception {
        return http.securityMatcher(EndpointRequest.toAnyEndpoint())
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .csrf(AbstractHttpConfigurer::disable)
                .build();
    }

    @Bean
    SecurityFilterChain portalSecurityFilterChain(HttpSecurity http, ProblemSecurityHandlers problems,
            OAuth2UserService<OidcUserRequest, OidcUser> userService, AuthenticationSuccessHandler loginSuccess,
            LogoutSuccessHandler logoutSuccess, PortalProperties portal,
            ObjectProvider<PortalSecurityCustomizer> customizerBeans) throws Exception {
        var customizers = customizerBeans.orderedStream().toList();
        var publicGet = new ArrayList<>(portal.security().publicGet());
        customizers.forEach(c -> c.publicGet(publicGet));
        var csp = PortalContentSecurityPolicy.of(portal, customizers).build();

        // The SPA sends the raw cookie value, so no BREACH masking; a null attribute name makes the
        // token eager, otherwise the XSRF-TOKEN cookie would not be issued on a plain GET.
        var csrfHandler = new CsrfTokenRequestAttributeHandler();
        csrfHandler.setCsrfRequestAttributeName(null);

        var csrfRepository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrfRepository.setCookieCustomizer(c -> c.sameSite("Lax"));

        http
                .csrf(csrf -> csrf
                        .csrfTokenRepository(csrfRepository)
                        .csrfTokenRequestHandler(csrfHandler)
                        // Logout must be callable to reach a clean state; with no session there is nothing a
                        // forged request could end, so CSRF applies only once a session exists.
                        .ignoringRequestMatchers(request -> "POST".equals(request.getMethod())
                                && PortalPaths.LOGOUT.equals(request.getRequestURI())
                                && hasNoClientSession(request)))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers("/oauth2/authorization/**", "/api/v1/auth/oidc/**").permitAll();
                    auth.requestMatchers(HttpMethod.POST, PortalPaths.LOGOUT).permitAll();
                    if (!publicGet.isEmpty()) {
                        auth.requestMatchers(HttpMethod.GET, publicGet.toArray(String[]::new)).permitAll();
                    }
                    // the actuator matchers match only on the app port when no separate management port is set
                    auth.requestMatchers(EndpointRequest.to("health")).permitAll();
                    auth.requestMatchers(EndpointRequest.toAnyEndpoint()).authenticated();
                    auth.requestMatchers("/api/**").authenticated();
                    // SPA shell and assets (the SPA decides what to render when /me is 401)
                    auth.requestMatchers(HttpMethod.GET, "/**").permitAll();
                    auth.anyRequest().authenticated();
                })
                .exceptionHandling(eh -> eh
                        .authenticationEntryPoint(problems)
                        .accessDeniedHandler(problems))
                .oauth2Login(login -> login
                        // a custom login page also stops Spring from serving its own page at /login (the SPA's route)
                        .loginPage(PortalPaths.LOGIN_PAGE)
                        .authorizationEndpoint(ae -> ae
                                .authorizationRequestRepository(new ShortLivedAuthorizationRequestRepository()))
                        .redirectionEndpoint(re -> re.baseUri(PortalPaths.OIDC_CALLBACK))
                        .userInfoEndpoint(ui -> ui.oidcUserService(userService))
                        // the access token is discarded after login: nothing may land in the session store
                        .authorizedClientRepository(new DiscardingAuthorizedClientRepository())
                        .successHandler(loginSuccess)
                        .failureHandler(loginFailure()))
                .headers(h -> h
                        .contentSecurityPolicy(c -> c.policyDirectives(csp))
                        .referrerPolicy(r -> r.policy(ReferrerPolicy.NO_REFERRER)))
                .requestCache(rc -> rc.requestCache(new NullRequestCache()))
                .formLogin(AbstractHttpConfigurer::disable)
                .httpBasic(AbstractHttpConfigurer::disable)
                .logout(l -> l
                        .logoutUrl(PortalPaths.LOGOUT)
                        .invalidateHttpSession(true)
                        .deleteCookies("SESSION")
                        .logoutSuccessHandler(logoutSuccess))
                .cors(Customizer.withDefaults());
        for (var customizer : customizers) {
            customizer.customize(http);
        }
        return http.build();
    }

    // One generic failure, no reasons. Spring's SimpleUrlAuthenticationFailureHandler is not used: it stores the
    // exception in an existing session, and the JDBC session store cannot serialize it. Never touches the session
    // otherwise: a forged callback (a top-level GET) must not end a signed-in user's session, and a pre-auth session
    // simply expires after its 10 minutes.
    private static AuthenticationFailureHandler loginFailure() {
        var redirect = new DefaultRedirectStrategy();
        return (request, response, ex) -> {
            // exception class and a known OAuth error code only: messages, provider bodies and anything the request
            // carried stay out of the log
            var code = ex instanceof OAuth2AuthenticationException oauth ? LoggedErrorCodes.of(oauth.getError().getErrorCode()) : "-";
            log.warn("Login failed: {} (error code {})", ex.getClass().getSimpleName(), code);
            response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
            redirect.sendRedirect(request, response, PortalPaths.LOGIN_PAGE + "?error");
        };
    }

    private static final class DiscardingAuthorizedClientRepository implements OAuth2AuthorizedClientRepository {

        @Override
        @SuppressWarnings("unchecked")
        public <T extends OAuth2AuthorizedClient> T loadAuthorizedClient(String registrationId,
                Authentication principal, HttpServletRequest request) {
            return null;
        }

        @Override
        public void saveAuthorizedClient(OAuth2AuthorizedClient client, Authentication principal,
                HttpServletRequest request, HttpServletResponse response) {
        }

        @Override
        public void removeAuthorizedClient(String registrationId, Authentication principal,
                HttpServletRequest request, HttpServletResponse response) {
        }
    }

    // A session created earlier in this same request (by some filter) is not one the client holds.
    private static boolean hasNoClientSession(HttpServletRequest request) {
        var session = request.getSession(false);
        return session == null || session.isNew();
    }
}
