package com.sysadminanywhere.directory.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.FreeIpaSudoDto.Category;
import com.sysadminanywhere.common.directory.dto.FreeIpaSudoDto.Member;
import com.sysadminanywhere.common.directory.dto.FreeIpaGroupSettings;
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
    void embeddedMembershipDenialAppliesOnlyToTheRequestedMember() throws Exception {
        var result = new ObjectMapper().readTree("""
                {"completed":0,"failed":{"member":{"user":[
                  ["alice","Insufficient access: Insufficient 'write' privilege to the 'member' attribute"],
                  ["bob","This entry is already a member"]
                ]}}}
                """);
        var denied = assertThrows(ResponseStatusException.class,
                () -> FreeIpaAdminService.membershipCompleted(result, "member", "user", "Alice"));
        assertEquals(HttpStatus.FORBIDDEN, denied.getStatusCode());
        assertEquals(false, FreeIpaAdminService.membershipCompleted(result, "member", "user", "bob"));
        assertEquals(false, FreeIpaAdminService.membershipCompleted(result, "member", "group", "alice"));
        assertEquals(false, FreeIpaAdminService.membershipCompleted(result, "membermanager", "user", "alice"));
    }

    @Test
    void singleMemberChangeRequiresAValidCount() throws Exception {
        var json = new ObjectMapper();
        assertEquals(true, FreeIpaAdminService.membershipCompleted(json.readTree("{\"completed\":1}"),
                "member", "user", "alice"));
        for (String invalid : List.of("{}", "{\"completed\":2}", "{\"completed\":-1}")) {
            assertThrows(java.io.IOException.class, () -> FreeIpaAdminService.membershipCompleted(
                    json.readTree(invalid), "member", "user", "alice"));
        }
    }

    @Test
    void validatesPosixSettingsAndAcceptsDescriptionOnlyPayload() throws Exception {
        var mapper = new ObjectMapper();
        var legacy = mapper.readValue("""
                {"description": "Existing client"}
                """, FreeIpaGroupSettings.class);
        assertEquals(new FreeIpaGroupSettings("Existing client", null, null), legacy);

        var profile = new FreeIpaProfile(DirectoryProvider.FREEIPA, "dc=example,dc=test", true, true);
        var ldap = mock(LdapService.class);
        var service = new FreeIpaAdminService(profile, ldap, mapper, "", "ipa.example.test");
        var actor = new UsernamePasswordAuthenticationToken("operator", null);

        for (var settings : List.of(new FreeIpaGroupSettings("", false, 50L),
                new FreeIpaGroupSettings("", true, 0L), new FreeIpaGroupSettings("", true, 4294967295L))) {
            var failure = assertThrows(ResponseStatusException.class,
                    () -> service.saveGroup(actor, "group", settings, true));
            assertEquals(HttpStatus.BAD_REQUEST, failure.getStatusCode());
        }
        var demotion = assertThrows(ResponseStatusException.class,
                () -> service.saveGroup(actor, "group", new FreeIpaGroupSettings("", false, null), false));
        assertEquals(HttpStatus.BAD_REQUEST, demotion.getStatusCode());
        verifyNoInteractions(ldap);
    }

    @Test
    void rejectsUnsupportedProfileOptionsBeforeContactingFreeIpa() throws Exception {
        var profile = new FreeIpaProfile(DirectoryProvider.FREEIPA, "dc=example,dc=test", true, true);
        var ldap = mock(LdapService.class);
        var service = new FreeIpaAdminService(profile, ldap, new ObjectMapper(), "", "ipa.example.test");
        var actor = new UsernamePasswordAuthenticationToken("operator", null);

        for (var changes : List.of(Map.of("setattr", "uidNumber=0"), Map.of("sn", " "))) {
            var failure = assertThrows(ResponseStatusException.class,
                    () -> service.updateUserAttributes(actor, "reader", changes));
            assertEquals(HttpStatus.BAD_REQUEST, failure.getStatusCode());
        }
        verifyNoInteractions(ldap);
    }

    @Test
    void includesOnlyVisibleCardAttributesAndPreservesMultipleValues() throws Exception {
        var result = new ObjectMapper().readTree("""
                {
                    "uid": "reader",
                    "mail": ["first@example.test", "second@example.test"],
                    "userpassword": ["sensitive"],
                    "memberindirect_group": ["nested"]
                }
                """);

        assertEquals(Map.of(
                "uid", List.of("reader"),
                "mail", List.of("first@example.test", "second@example.test"),
                "memberindirect_group", List.of("nested")),
                FreeIpaAdminService.decodeEntryDetails(result,
                        List.of("uid", "mail", "memberindirect_group", "manager")));
    }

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
