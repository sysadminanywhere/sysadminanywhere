package com.sysadminanywhere.config;

import com.sysadminanywhere.views.management.users.UsersView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientProviderBuilder;
import org.springframework.security.oauth2.client.oidc.userinfo.OidcUserService;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.registration.InMemoryClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.client.web.HttpSessionOAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizedClientRepository;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import java.net.URI;
import java.util.List;
import java.util.UUID;

@Configuration
@ConditionalOnProperty(name = "app.directory.provider", havingValue = "ENTRA_ID")
public class EntraSecurityConfiguration {
    public static final String LOGIN_PAGE = "/entra-login";
    public static final String REGISTRATION = "entra";
    public static final String AUTHORIZATION_PATH = "/oauth2/authorization/" + REGISTRATION;

    private final String tenant;
    private final LoginRestrictionConfiguration restrictions;

    public EntraSecurityConfiguration(@Value("${app.directory.entra.tenant-id}") String tenant,
                                      LoginRestrictionConfiguration restrictions) {
        this.tenant = identifier(tenant, "ENTRA_TENANT_ID");
        this.restrictions = restrictions;
    }

    @Bean
    ClientRegistrationRepository entraClientRegistrationRepository(
            @Value("${app.directory.entra.client-id}") String clientId,
            @Value("${app.directory.entra.client-secret}") String secret,
            @Value("${app.directory.entra.redirect-uri}") String redirectUri,
            @Value("${app.directory.entra.edit-users:false}") boolean editUsers,
            @Value("${app.directory.entra.edit-groups:false}") boolean editGroups) {
        if (secret.isBlank()) throw new IllegalArgumentException("ENTRA_CLIENT_SECRET is required");
        String endpoint = "https://login.microsoftonline.com/" + tenant;
        return new InMemoryClientRegistrationRepository(ClientRegistration.withRegistrationId(REGISTRATION)
                .clientId(identifier(clientId, "ENTRA_CLIENT_ID"))
                .clientSecret(secret)
                .clientName("Microsoft Entra ID")
                .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
                .clientSettings(ClientRegistration.ClientSettings.builder().requireProofKey(true).build())
                .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
                .redirectUri(callback(redirectUri))
                .issuerUri(endpoint + "/v2.0")
                .authorizationUri(endpoint + "/oauth2/v2.0/authorize")
                .tokenUri(endpoint + "/oauth2/v2.0/token")
                .jwkSetUri(endpoint + "/discovery/v2.0/keys")
                .scope("openid", "profile", "offline_access",
                        "https://graph.microsoft.com/" + (editUsers ? "User.ReadWrite.All" : "User.ReadBasic.All"),
                        "https://graph.microsoft.com/" + (editGroups ? "Group.ReadWrite.All" : "GroupMember.Read.All"))
                .build());
    }

    @Bean
    OAuth2AuthorizedClientRepository entraAuthorizedClients() {
        return new HttpSessionOAuth2AuthorizedClientRepository();
    }

    @Bean
    DefaultOAuth2AuthorizedClientManager entraAuthorizedClientManager(ClientRegistrationRepository registrations,
                                                                      OAuth2AuthorizedClientRepository clients) {
        var manager = new DefaultOAuth2AuthorizedClientManager(registrations, clients);
        manager.setAuthorizedClientProvider(OAuth2AuthorizedClientProviderBuilder.builder().refreshToken().build());
        return manager;
    }

    void configure(HttpSecurity http) throws Exception {
        OidcUserService oidc = new OidcUserService();
        http.authorizeHttpRequests(auth -> auth.requestMatchers(LOGIN_PAGE, AUTHORIZATION_PATH).permitAll());
        http.oauth2Login(login -> login.loginPage(LOGIN_PAGE)
                .defaultSuccessUrl("/" + UsersView.ROUTE, true)
                .failureUrl(LOGIN_PAGE + "?error")
                .userInfoEndpoint(userInfo -> userInfo.oidcUserService(request -> authorize(oidc.loadUser(request)))));
    }

    OidcUser authorize(OidcUser user) {
        if (!tenant.equalsIgnoreCase(user.getIdToken().getClaimAsString("tid"))) {
            throw new OAuth2AuthenticationException("invalid_entra_tenant");
        }
        String objectId;
        try {
            objectId = identifier(user.getIdToken().getClaimAsString("oid"), "Entra object ID");
        } catch (IllegalArgumentException exception) {
            throw new OAuth2AuthenticationException("invalid_entra_user");
        }
        List<String> assigned = user.getIdToken().getClaimAsStringList("roles");
        List<String> roles;
        if (assigned != null && assigned.contains("SysadminAnywhere.Admin")) {
            roles = List.of("ROLE_READER", "ROLE_ADMIN");
        } else if (assigned != null && assigned.contains("SysadminAnywhere.Reader")) {
            roles = List.of("ROLE_READER");
        } else {
            throw new OAuth2AuthenticationException("entra_role_required");
        }
        if (!restrictions.isUserAllowed(objectId, roles)) {
            throw new OAuth2AuthenticationException("entra_access_restricted");
        }
        return new DefaultOidcUser(roles.stream().map(SimpleGrantedAuthority::new).toList(), user.getIdToken(), "oid");
    }

    private static String identifier(String input, String label) {
        if (input != null && input.matches("[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")) {
            return UUID.fromString(input).toString();
        }
        throw new IllegalArgumentException(label + " must be a UUID");
    }

    private static String callback(String value) {
        if (value.isBlank()) return "{baseUrl}/login/oauth2/code/{registrationId}";
        URI uri = URI.create(value);
        boolean https = "https".equalsIgnoreCase(uri.getScheme());
        boolean localhost = "http".equalsIgnoreCase(uri.getScheme()) && "localhost".equalsIgnoreCase(uri.getHost());
        if ((!https && !localhost) || uri.getHost() == null || uri.getUserInfo() != null || uri.getQuery() != null
                || uri.getFragment() != null || !uri.getPath().endsWith("/login/oauth2/code/" + REGISTRATION)) {
            throw new IllegalArgumentException("ENTRA_REDIRECT_URI must be the public Entra callback URL");
        }
        return uri.toString();
    }
}
