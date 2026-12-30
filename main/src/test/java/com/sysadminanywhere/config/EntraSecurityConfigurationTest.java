package com.sysadminanywhere.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.user.DefaultOidcUser;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EntraSecurityConfigurationTest {
    private static final String TENANT = "11111111-1111-4111-8111-111111111111";
    private static final String PERSON = "22222222-2222-4222-8222-222222222222";

    @Test
    void editSwitchesOnlyRequestCorrespondingDelegatedScopes() {
        var configuration = new EntraSecurityConfiguration(TENANT, new LoginRestrictionConfiguration());
        for (boolean users : List.of(false, true)) {
            for (boolean groups : List.of(false, true)) {
                var client = configuration.entraClientRegistrationRepository(PERSON, "test", "", users, groups)
                        .findByRegistrationId(EntraSecurityConfiguration.REGISTRATION);
                assertEquals(java.util.Set.of("openid", "profile", "offline_access",
                        "https://graph.microsoft.com/" + (users ? "User.ReadWrite.All" : "User.ReadBasic.All"),
                        "https://graph.microsoft.com/" + (groups ? "Group.ReadWrite.All" : "GroupMember.Read.All")),
                        client.getScopes());
            }
        }
    }

    @Test
    void usesTenantObjectIdAndOnlyMapsRecognizedApplicationRoles() {
        var configuration = new EntraSecurityConfiguration(TENANT, new LoginRestrictionConfiguration());
        var authorized = configuration.authorize(identity(TENANT, List.of("SysadminAnywhere.Admin", "ignored")));
        assertEquals(PERSON, authorized.getName());
        assertEquals(List.of("ROLE_ADMIN", "ROLE_READER"),
                authorized.getAuthorities().stream().map(GrantedAuthority::getAuthority).sorted().toList());
        assertThrows(OAuth2AuthenticationException.class,
                () -> configuration.authorize(identity(TENANT, List.of("ROLE_ADMIN"))));
        assertThrows(OAuth2AuthenticationException.class,
                () -> configuration.authorize(identity(PERSON, List.of("SysadminAnywhere.Reader"))));
    }

    @Test
    void keepsInstallationLoginRestrictionsForEntra() {
        var restrictions = new LoginRestrictionConfiguration();
        restrictions.setAllowedGroups(List.of("ROLE_ADMIN"));
        var configuration = new EntraSecurityConfiguration(TENANT, restrictions);
        assertThrows(OAuth2AuthenticationException.class,
                () -> configuration.authorize(identity(TENANT, List.of("SysadminAnywhere.Reader"))));
        assertEquals(PERSON, configuration.authorize(identity(TENANT, List.of("SysadminAnywhere.Admin"))).getName());
    }

    private static DefaultOidcUser identity(String tenant, List<String> roles) {
        Instant now = Instant.now();
        var token = new OidcIdToken("test-token", now, now.plusSeconds(60),
                Map.of("sub", "app-local-subject", "tid", tenant, "oid", PERSON, "roles", roles));
        return new DefaultOidcUser(List.of(), token);
    }
}
