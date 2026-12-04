package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.apache.directory.api.ldap.model.name.Dn;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;

import javax.naming.ldap.LdapName;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class OpenLdapProfileTest {
    private static final String PEOPLE = "ou=people,dc=example,dc=test";
    private static final String GROUPS = "ou=groups,dc=example,dc=test";
    private static final String READERS = "cn=readers," + GROUPS;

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
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "cn", "inetOrgPerson", "", "", true, true);
        var dn = profile.userDn("Doe, Jane");
        var parsed = new LdapName(dn.getName());
        assertEquals("Doe, Jane", parsed.getRdn(parsed.size() - 1).getValue());
        assertEquals(new LdapName(PEOPLE), parsed.getPrefix(parsed.size() - 1));
        assertEquals("Doe, Jane", profile.accountName(new DefaultEntry(dn, "objectClass: inetOrgPerson")));
    }

    @Test
    void acceptsAccountsOnlyFromTheConfiguredUserClass() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "posixAccount", "", "", true, true);
        var dn = profile.userDn("alice");
        assertEquals("posixAccount", profile.userObjectClass());
        assertEquals("alice", profile.accountName(new DefaultEntry(dn, "objectClass: posixAccount")));
        assertThrows(BadCredentialsException.class,
                () -> profile.accountName(new DefaultEntry(dn, "objectClass: inetOrgPerson")));
        assertThrows(IllegalArgumentException.class,
                () -> new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "*", "", "", true, true));
    }

    @Test
    void validatesNewDnMembersAndAllowsRemovingLegacyValues() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "inetOrgPerson", "", "", true, true);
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
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "inetOrgPerson", "", "", true, true);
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
        var person = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "inetOrgPerson", "", "", true, true);
        var catalog = new LdapCatalogService(mock(FreeIpaProfile.class), person, mock(LdapService.class));
        var entry = catalog.newOpenLdapUserEntry(new OpenLdapUserDto("alice", "Alice Example", "Example", null, null, null));
        assertEquals("alice", person.accountName(entry));
        assertEquals("Example", entry.get("sn").getString());
        org.junit.jupiter.api.Assertions.assertNull(entry.get("userPassword"));

        var posix = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "posixAccount", "", "", true, true);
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
    void authorizesOnlyWhenTheDirectoryConfirmsDirectMembership() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "inetOrgPerson", "", READERS, true, true);
        var connection = mock(LdapConnection.class);
        var user = profile.userDn("alice");
        var group = new Dn(READERS);
        when(connection.lookup(group, "objectClass")).thenReturn(new DefaultEntry(group, "objectClass: groupOfNames"));
        assertThrows(BadCredentialsException.class, () -> profile.roles(connection, user));

        when(connection.compare(group, "member", user.getName())).thenReturn(true);
        assertEquals(List.of("ROLE_READER"), profile.roles(connection, user));
    }
}
