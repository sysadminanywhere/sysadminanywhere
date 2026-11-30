package com.sysadminanywhere.directory.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.common.directory.DirectoryProvider;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class FreeIpaAdminServiceTest {
    @Test
    void refusesToSendPasswordsToNonHttpsOrCredentialBearingOrigins() throws Exception {
        var profile = new FreeIpaProfile(DirectoryProvider.FREEIPA, "dc=example,dc=test", true, true);
        var ldap = mock(LdapService.class);

        assertThrows(IllegalArgumentException.class,
                () -> new FreeIpaAdminService(profile, ldap, new ObjectMapper(), "http://ipa.example.test", "ipa.example.test"));
        assertThrows(IllegalArgumentException.class,
                () -> new FreeIpaAdminService(profile, ldap, new ObjectMapper(), "https://user@ipa.example.test", "ipa.example.test"));
        verifyNoInteractions(ldap);
    }

    @Test
    void refusesToInterpretExternalOrCompositeMemberDnsAsLocalUserNames() throws Exception {
        var profile = new FreeIpaProfile(DirectoryProvider.FREEIPA, "dc=example,dc=test", true, true);
        var ldap = mock(LdapService.class);
        var service = new FreeIpaAdminService(profile, ldap, new ObjectMapper(), "", "ipa.example.test");
        var actor = new UsernamePasswordAuthenticationToken("operator", null);

        for (String dn : new String[]{
                "uid=reader,cn=users,cn=accounts,dc=elsewhere,dc=test",
                "uid=reader+cn=reader,cn=users,cn=accounts,dc=example,dc=test"
        }) {
            var failure = assertThrows(ResponseStatusException.class, () -> service.removeMember(actor, "example", dn));
            assertEquals(HttpStatus.BAD_REQUEST, failure.getStatusCode());
        }
        verifyNoInteractions(ldap);
    }
}
