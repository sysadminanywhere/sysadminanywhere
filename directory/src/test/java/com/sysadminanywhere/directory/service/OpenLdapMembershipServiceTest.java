package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.OpenLdapMembershipDto.Member;
import com.sysadminanywhere.common.directory.dto.OpenLdapMembershipDto.Type;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.apache.directory.api.ldap.model.name.Dn;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class OpenLdapMembershipServiceTest {
    @Test
    void stopsAfterTheLookupBudgetAndMarksTheResultPartial() throws Exception {
        String users = "ou=people,dc=example,dc=test";
        String groups = "ou=groups,dc=example,dc=test";
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, users, groups, "uid", "inetOrgPerson",
                "", "", "", "", true, true);
        var membership = new OpenLdapMembershipService(profile, mock(LdapService.class));
        var connection = mock(LdapConnection.class);
        var root = profile.groupDn("root");
        var entry = new DefaultEntry(root, "objectClass: groupOfNames");
        for (int i = 0; i < 101; i++) {
            entry.add("member", "uid=user" + i + "," + users);
        }
        when(connection.lookup(root, "objectClass", "member", "uniqueMember", "memberUid")).thenReturn(entry);

        assertTrue(membership.readEffectiveMembers(connection, root).partial());
        verify(connection, times(100)).lookup(org.mockito.ArgumentMatchers.any(Dn.class),
                org.mockito.ArgumentMatchers.eq("objectClass"), org.mockito.ArgumentMatchers.eq("member"),
                org.mockito.ArgumentMatchers.eq("uniqueMember"), org.mockito.ArgumentMatchers.eq("memberUid"));
    }

    @Test
    void resolvesSharedAndCyclicGroupsAndReportsUnreadableMembers() throws Exception {
        String users = "ou=people,dc=example,dc=test";
        String groups = "ou=groups,dc=example,dc=test";
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, users, groups, "uid", "inetOrgPerson",
                "", "", "", "", true, true);
        var membership = new OpenLdapMembershipService(profile, mock(LdapService.class));
        var connection = mock(LdapConnection.class);
        var root = profile.groupDn("root");
        var nested = profile.groupDn("nested");
        var posix = profile.groupDn("posix");
        var alice = new Dn("uid=alice," + users);
        var hidden = new Dn("uid=hidden," + users);
        String[] attributes = {"objectClass", "member", "uniqueMember", "memberUid"};
        when(connection.lookup(root, attributes)).thenReturn(new DefaultEntry(root, "objectClass: groupOfNames",
                "member: " + nested, "member: " + posix, "member: " + alice, "member: " + hidden));
        when(connection.lookup(nested, attributes)).thenReturn(new DefaultEntry(nested, "objectClass: groupOfUniqueNames",
                "uniqueMember: " + root, "uniqueMember: " + alice, "uniqueMember: " + posix));
        when(connection.lookup(posix, attributes)).thenReturn(new DefaultEntry(posix, "objectClass: posixGroup",
                "memberUid: bob"));
        when(connection.lookup(alice, attributes)).thenReturn(new DefaultEntry(alice, "objectClass: inetOrgPerson"));

        var result = membership.readEffectiveMembers(connection, root);
        assertEquals(List.of(new Member("bob", Type.UID), new Member(alice.getName(), Type.DN)), result.members());
        assertTrue(result.partial());
        verify(connection, times(1)).lookup(root, attributes);
        verify(connection, times(1)).lookup(posix, attributes);
        verify(connection, times(1)).lookup(alice, attributes);
    }
}
