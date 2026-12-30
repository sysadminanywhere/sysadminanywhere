package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.OpenLdapCapabilities;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapOuDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.apache.directory.api.ldap.model.name.Dn;
import org.apache.directory.api.ldap.model.message.ModifyRequest;
import org.apache.directory.api.ldap.model.message.ModifyResponseImpl;
import org.apache.directory.api.ldap.model.message.ResultCodeEnum;
import org.apache.directory.api.ldap.model.entry.ModificationOperation;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;

import javax.naming.ldap.LdapName;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;

class OpenLdapProfileTest {
    @Test
    void staleProfileCannotOverwriteAnotherEditorsSurnameOrHome() throws Exception {
        var entry = new DefaultEntry("uid=test,dc=example", "cn: Test", "sn: Updated", "homeDirectory: /srv/test");
        LdapCatalogService.checkExpectedUser(entry, false, new OpenLdapUserDto.Attributes("Test", "Updated", null));
        for (boolean posix : List.of(false, true)) {
            var stale = posix ? new OpenLdapUserDto.Attributes("Test", null, "/home/test")
                    : new OpenLdapUserDto.Attributes("Test", "Original", null);
            var error = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> LdapCatalogService.checkExpectedUser(entry, posix, stale));
            assertEquals(409, error.getStatusCode().value());
        }
    }

    @Test
    void cardsReadOnlyVisibleProfileAttributesAndCheckEntryType() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid",
                "inetOrgPerson", "", "", "", "", true, true);
        var connection = mock(LdapConnection.class);
        var ldap = mock(LdapService.class);
        when(ldap.executeAsCatalogUser(any())).thenAnswer(call ->
                call.<LdapService.LdapConnectionOperation<?>>getArgument(0).execute(connection));
        var catalog = new LdapCatalogService(mock(FreeIpaProfile.class), profile, ldap);
        var user = profile.userDn("sam");
        var group = profile.groupDn("team");
        when(connection.lookup(org.mockito.ArgumentMatchers.eq(user), any(String[].class)))
                .thenReturn(new DefaultEntry(user, "objectClass: inetOrgPerson", "uid: sam",
                        "mail: z@example.test", "mail: a@example.test", "userPassword: excluded"),
                        new DefaultEntry(user, "objectClass: device"));
        when(connection.lookup(org.mockito.ArgumentMatchers.eq(group), any(String[].class)))
                .thenReturn(new DefaultEntry(group, "objectClass: posixGroup", "gidNumber: 52",
                        "memberUid: sam")).thenReturn(null);
        var attributes = catalog.openLdapCard("sam", false);
        assertEquals(List.of("a@example.test", "z@example.test"), attributes.get("mail"));
        assertEquals(java.util.Set.of("dn", "objectClass", "uid", "mail"), attributes.keySet());
        var fields = catalog.openLdapCard("team", true);
        assertEquals(List.of("52"), fields.get("gidNumber"));
        assertEquals(java.util.Set.of("dn", "objectClass", "gidNumber"), fields.keySet());
        for (boolean isGroup : List.of(true, false)) {
            var error = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                    () -> catalog.openLdapCard(isGroup ? "team" : "sam", isGroup));
            assertEquals(404, error.getStatusCode().value());
        }
    }

    @Test
    void removesOnlyDirectLinkAndReportsLastMemberConflict() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid",
                "inetOrgPerson", "", "", "", "", true, true);
        var connection = mock(LdapConnection.class);
        var group = profile.groupDn("staff");
        var user = profile.userDn("sam");
        when(connection.lookup(group, "objectClass")).thenReturn(new DefaultEntry(group,
                "objectClass: groupOfUniqueNames"));
        when(connection.lookup(user, "objectClass", "uid")).thenReturn(new DefaultEntry(user,
                "objectClass: inetOrgPerson", "uid: sam"));
        var result = new ModifyResponseImpl();
        result.getLdapResult().setResultCode(ResultCodeEnum.OBJECT_CLASS_VIOLATION);
        when(connection.modify(any(ModifyRequest.class))).thenReturn(result);
        var ldap = mock(LdapService.class);
        when(ldap.executeAsCatalogUser(any())).thenAnswer(call ->
                call.<LdapService.LdapConnectionOperation<?>>getArgument(0).execute(connection));
        var catalog = new LdapCatalogService(mock(FreeIpaProfile.class), profile, ldap);
        var failure = assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> catalog.changeOpenLdapUserMember("staff", "sam", false));
        assertEquals(409, failure.getStatusCode().value());
        var request = org.mockito.ArgumentCaptor.forClass(ModifyRequest.class);
        org.mockito.Mockito.verify(connection).modify(request.capture());
        assertEquals(group, request.getValue().getName());
        var modifications = request.getValue().getModifications();
        assertEquals(1, modifications.size());
        var modification = modifications.iterator().next();
        assertEquals(ModificationOperation.REMOVE_ATTRIBUTE, modification.getOperation());
        assertEquals("uniqueMember", modification.getAttribute().getUpId());
        assertEquals(user, new Dn(modification.getAttribute().getString()));
    }

    @Test
    void membershipUsesActualUidForPosixAndEntryDnForOtherSchemas() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "cn",
                "inetOrgPerson", "", "", "", "", true, true);
        var user = new DefaultEntry(profile.userDn("Smith, Sam"), "objectClass: inetOrgPerson", "uid: sam");
        assertEquals("sam", profile.userMembershipValue("memberUid", user));
        for (String attribute : List.of("member", "uniqueMember")) {
            assertEquals(new LdapName(user.getDn().getName()),
                    new LdapName(profile.userMembershipValue(attribute, user)));
        }
        user.add("uid", "other");
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> profile.userMembershipValue("memberUid", user));
        user.removeAttributes("uid");
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> profile.userMembershipValue("memberUid", user));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> profile.userMembershipValue("member", null));
    }

    private static final String PEOPLE = "ou=people,dc=example,dc=test";
    private static final String GROUPS = "ou=groups,dc=example,dc=test";
    private static final String READERS = "cn=readers," + GROUPS;

    @Test
    void moveDestinationsStayInTheCorrectTreeAndAcceptOnlyOuPaths() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid",
                "inetOrgPerson", "dc=example,dc=test", "", "", READERS, true, true);
        String parent = "ou=West,ou=Sites," + PEOPLE;
        assertEquals(new Dn(parent), profile.destination(parent, false));
        assertEquals(new Dn(GROUPS), profile.destination(GROUPS, true));
        for (String invalid : List.of("", GROUPS, "cn=other," + PEOPLE, "ou=Outside,dc=test", "ou=a+cn=b," + PEOPLE)) {
            assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> profile.destination(invalid, false));
        }
        String user = "uid=alice," + parent;
        assertEquals(user, profile.validateGroupMember("uniqueMember", user, true));
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> profile.requireUnprotectedGroup(new Dn(READERS)));
    }

    @Test
    void unrelatedOuBranchDoesNotEnableEntryMoves() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid",
                "inetOrgPerson", "ou=other,dc=example,dc=test", "", "", "", true, true);
        org.junit.jupiter.api.Assertions.assertFalse(profile.nested(false));
        org.junit.jupiter.api.Assertions.assertFalse(profile.nested(true));
    }

    @Test
    void reportsOptionalOperationsFromConfigurationAndOperatorRole() throws Exception {
        String base = "dc=example,dc=test";
        var configured = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid",
                "inetOrgPerson", base, "ou=policies," + base, "", "", true, true);
        var ldap = mock(LdapService.class);
        when(ldap.executeAsCatalogUser(any())).thenAnswer(call ->
                call.<LdapService.LdapConnectionOperation<?>>getArgument(0).execute(mock(LdapConnection.class)));
        var catalog = new LdapCatalogService(mock(FreeIpaProfile.class), configured, ldap);
        assertEquals(new OpenLdapCapabilities(base, false, false, false, false), catalog.openLdapCapabilities(false));
        assertEquals(new OpenLdapCapabilities(base, true, true, true, true), catalog.openLdapCapabilities(true));

        var defaults = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid",
                "inetOrgPerson", "", "", "", "", true, true);
        var defaultCatalog = new LdapCatalogService(mock(FreeIpaProfile.class), defaults, ldap);
        assertEquals(new OpenLdapCapabilities(null, false, false, false, false), defaultCatalog.openLdapCapabilities(true));
    }

    @Test
    void selectsTheMembershipAttributeFromTheGroupSchema() throws Exception {
        var group = new Dn(READERS);
        assertEquals("member", OpenLdapProfile.catalogMemberAttribute(
                new DefaultEntry(group, "objectClass: groupOfNames")));
        assertEquals("uniqueMember", OpenLdapProfile.catalogMemberAttribute(
                new DefaultEntry(group, "objectClass: groupOfUniqueNames")));
        assertEquals("memberUid", OpenLdapProfile.catalogMemberAttribute(
                new DefaultEntry(group, "objectClass: posixGroup")));
        assertEquals(null, OpenLdapProfile.catalogMemberAttribute(
                new DefaultEntry(group, "objectClass: organizationalUnit")));
    }

    @Test
    void treatsTheLoginAsOneRdnValueAndKeepsTheCanonicalAccountName() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "cn", "inetOrgPerson", "", "", "", "", true, true);
        var dn = profile.userDn("Doe, Jane");
        var parsed = new LdapName(dn.getName());
        assertEquals("Doe, Jane", parsed.getRdn(parsed.size() - 1).getValue());
        assertEquals(new LdapName(PEOPLE), parsed.getPrefix(parsed.size() - 1));
        assertEquals("Doe, Jane", profile.accountName(new DefaultEntry(dn, "objectClass: inetOrgPerson")));
    }

    @Test
    void acceptsAccountsOnlyFromTheConfiguredUserClass() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "posixAccount", "", "", "", "", true, true);
        var dn = profile.userDn("alice");
        assertEquals("posixAccount", profile.userObjectClass());
        assertEquals("alice", profile.accountName(new DefaultEntry(dn, "objectClass: posixAccount")));
        assertThrows(BadCredentialsException.class,
                () -> profile.accountName(new DefaultEntry(dn, "objectClass: inetOrgPerson")));
        assertThrows(IllegalArgumentException.class,
                () -> new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "*", "", "", "", "", true, true));
    }

    @Test
    void validatesNewDnMembersAndAllowsRemovingLegacyValues() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "inetOrgPerson", "", "", "", "", true, true);
        String user = "uid=alice," + PEOPLE;
        String foreign = "uid=legacy,dc=other,dc=test";
        assertEquals(user, profile.validateGroupMember("member", user, true));
        assertEquals("alice", profile.validateGroupMember("memberUid", "alice", true));
        assertEquals(foreign, profile.validateGroupMember("uniqueMember", foreign, false));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> profile.validateGroupMember("member", foreign, true));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> profile.validateGroupMember("memberUid", user, true));
    }

    @Test
    void createsPosixGroupsEmptyAndRequiresAnInitialDnForDnGroups() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "inetOrgPerson", "", "", "", "", true, true);
        var catalog = new LdapCatalogService(mock(FreeIpaProfile.class), profile, mock(LdapService.class));
        var posix = catalog.newOpenLdapGroupEntry(new OpenLdapGroupDto(
                "posix, test", OpenLdapGroupDto.Type.POSIX, 5100, null));
        assertEquals("5100", posix.get("gidNumber").getString());
        org.junit.jupiter.api.Assertions.assertNull(posix.get("memberUid"));
        assertEquals("posix, test", new LdapName(posix.getDn().getName()).getRdn(3).getValue());

        String member = "uid=alice," + PEOPLE;
        var dnGroup = catalog.newOpenLdapGroupEntry(new OpenLdapGroupDto(
                "dn", OpenLdapGroupDto.Type.UNIQUE_NAMES, null, member));
        assertEquals(member, dnGroup.get("uniqueMember").getString());
        assertThrows(org.springframework.web.server.ResponseStatusException.class, () -> catalog.newOpenLdapGroupEntry(
                new OpenLdapGroupDto("dn", OpenLdapGroupDto.Type.NAMES, null, null)));
    }

    @Test
    void createsUsersWithTheAttributesRequiredByTheirConfiguredProfile() throws Exception {
        var person = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "inetOrgPerson", "", "", "", "", true, true);
        var catalog = new LdapCatalogService(mock(FreeIpaProfile.class), person, mock(LdapService.class));
        var entry = catalog.newOpenLdapUserEntry(new OpenLdapUserDto("alice", "Alice Example", "Example", null, null, null));
        assertEquals("alice", person.accountName(entry));
        assertEquals("Example", entry.get("sn").getString());
        org.junit.jupiter.api.Assertions.assertNull(entry.get("userPassword"));

        var posix = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "posixAccount", "", "", "", "", true, true);
        var posixCatalog = new LdapCatalogService(mock(FreeIpaProfile.class), posix, mock(LdapService.class));
        var posixEntry = posixCatalog.newOpenLdapUserEntry(new OpenLdapUserDto(
                "alice", "Alice Example", null, 5010, 5011, "/home/alice"));
        assertEquals("alice", posix.accountName(posixEntry));
        assertEquals("5010", posixEntry.get("uidNumber").getString());
        assertEquals("/home/alice", posixEntry.get("homeDirectory").getString());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> posixCatalog.newOpenLdapUserEntry(new OpenLdapUserDto("alice", "Alice Example", null, null, 5011, "/home/alice")));
    }

    @Test
    void createsOrganizationalUnitsWithinTheConfiguredBranch() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "inetOrgPerson",
                "ou=lab,dc=example,dc=test", "", "", "", true, true);
        var catalog = new LdapCatalogService(mock(FreeIpaProfile.class), profile, mock(LdapService.class));
        var entry = catalog.newOpenLdapOuEntry(new OpenLdapOuDto("North, West", "ou=teams,ou=lab,dc=example,dc=test", "Teams"));
        assertEquals(new LdapName("ou=North\\, West,ou=teams,ou=lab,dc=example,dc=test"),
                new LdapName(entry.getDn().getName()));
        assertEquals("Teams", entry.get("description").getString());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> catalog.newOpenLdapOuEntry(new OpenLdapOuDto("Elsewhere", PEOPLE, null)));
    }

    @Test
    void editsOnlyReadableSingleValuedAttributes() throws Exception {
        var dn = new Dn("uid=alice," + PEOPLE);
        var request = new org.apache.directory.api.ldap.model.message.ModifyRequestImpl();
        var entry = new DefaultEntry(dn, "cn: Alice Example");
        LdapCatalogService.replaceSingleUserValue(request, entry, "cn", "Alice Example");
        assertEquals(0, request.getModifications().size());
        LdapCatalogService.replaceSingleUserValue(request, entry, "cn", "Alice Updated");
        var changes = List.copyOf(request.getModifications());
        assertEquals("Alice Example", changes.get(0).getAttribute().getString());
        assertEquals("Alice Updated", changes.get(1).getAttribute().getString());

        entry.add("cn", "Alternate name");
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> LdapCatalogService.replaceSingleUserValue(request, entry, "cn", "Replacement"));
    }

    @Test
    void protectsConfiguredRoleGroupNamesRegardlessOfCase() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "inetOrgPerson",
                "", "", "cn=operators," + GROUPS, READERS, true, true);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> profile.requireUnprotectedGroup(profile.groupDn("OPERATORS")));
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> profile.requireUnprotectedGroup(profile.groupDn("READERS")));
        profile.requireUnprotectedGroup(profile.groupDn("regular"));
    }

    @Test
    void authorizesOnlyWhenTheDirectoryConfirmsDirectMembership() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "inetOrgPerson", "", "", "", READERS, true, true);
        var connection = mock(LdapConnection.class);
        var user = profile.userDn("alice");
        var group = new Dn(READERS);
        when(connection.lookup(group, "objectClass")).thenReturn(new DefaultEntry(group, "objectClass: groupOfNames"));
        assertThrows(BadCredentialsException.class, () -> profile.roles(connection, user));

        when(connection.compare(group, "member", user.getName())).thenReturn(true);
        assertEquals(List.of("ROLE_READER"), profile.roles(connection, user));
    }
}
