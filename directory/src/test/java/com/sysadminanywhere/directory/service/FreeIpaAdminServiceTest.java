package com.sysadminanywhere.directory.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.FreeIpaSudoDto.Category;
import com.sysadminanywhere.common.directory.dto.FreeIpaSudoDto.Member;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class FreeIpaAdminServiceTest {
    @Test
    void keepsExternalSudoSubjectsDistinctFromDirectoryMembersAndHostNetworks() throws Exception {
        var result = new ObjectMapper().readTree("""
                {
                    "memberuser_user": ["local"],
                    "externaluser": ["remote", "%remote-team"],
                    "externalhost": ["host.example.test"],
                    "hostmask": ["192.0.2.0/24"],
                    "ipasudorunasextgroup": ["external-group"],
                    "cmdcategory": ["all"],
                    "ipasudoopt": ["authenticate"]
                }
                """);

        var assignments = FreeIpaAdminService.decodeSudoAssignments(result);
        assertEquals(List.of("local"), assignments.members().get(Member.USER));
        assertEquals(List.of("192.0.2.0/24"), assignments.members().get(Member.HOST_MASK));
        assertEquals(List.of(), assignments.members().get(Member.HOST));
        assertEquals(Map.of(
                Member.USER, List.of("remote", "%remote-team"),
                Member.HOST, List.of("host.example.test"),
                Member.RUN_AS_USER, List.of(),
                Member.RUN_AS_USER_GROUP, List.of(),
                Member.RUN_AS_GROUP, List.of("external-group")), assignments.externalMembers());
        assertEquals(Set.of(Category.COMMAND), assignments.allCategories());
        assertEquals(List.of("authenticate"), assignments.options());
    }

    @Test
    void decodesFreeIpaPolicyValuesFromArraysAndScalars() throws Exception {
        var policy = FreeIpaAdminService.decodePasswordPolicy(new com.fasterxml.jackson.databind.ObjectMapper().readTree(
                "{\"cn\":[\"staff\"],\"cospriority\":[\"10\"],\"krbpwdminlength\":14,\"unrelated\":1}"));
        org.junit.jupiter.api.Assertions.assertEquals("staff", policy.name());
        org.junit.jupiter.api.Assertions.assertEquals(java.util.Map.of("cospriority", 10, "krbpwdminlength", 14),
                policy.settings());
    }

    @Test
    void onlyAllowsSupportedOptionsAndRequiresPriorityForNewGroupPolicies() {
        var invalid = org.springframework.web.server.ResponseStatusException.class;
        org.junit.jupiter.api.Assertions.assertThrows(invalid, () ->
                FreeIpaAdminService.validatePasswordPolicy(java.util.Map.of("addattr", 1), false, false));
        org.junit.jupiter.api.Assertions.assertThrows(invalid, () ->
                FreeIpaAdminService.validatePasswordPolicy(java.util.Map.of("krbpwdminlength", 12), false, true));
        org.junit.jupiter.api.Assertions.assertThrows(invalid, () ->
                FreeIpaAdminService.validatePasswordPolicy(java.util.Map.of("cospriority", 0), true, false));
        org.junit.jupiter.api.Assertions.assertDoesNotThrow(() ->
                FreeIpaAdminService.validatePasswordPolicy(java.util.Map.of("cospriority", 0), false, true));
    }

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
