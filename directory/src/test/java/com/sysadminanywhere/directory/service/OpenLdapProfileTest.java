package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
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
    void treatsTheLoginAsOneRdnValueAndKeepsTheCanonicalAccountName() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "cn", "", "", true, true);
        var dn = profile.userDn("Doe, Jane");
        var parsed = new LdapName(dn.getName());
        assertEquals("Doe, Jane", parsed.getRdn(parsed.size() - 1).getValue());
        assertEquals(new LdapName(PEOPLE), parsed.getPrefix(parsed.size() - 1));
        assertEquals("Doe, Jane", profile.accountName(new DefaultEntry(dn, "objectClass: inetOrgPerson")));
    }

    @Test
    void authorizesOnlyWhenTheDirectoryConfirmsDirectMembership() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, PEOPLE, GROUPS, "uid", "", READERS, true, true);
        var connection = mock(LdapConnection.class);
        var user = profile.userDn("alice");
        var group = new Dn(READERS);
        when(connection.lookup(group, "objectClass")).thenReturn(new DefaultEntry(group, "objectClass: groupOfNames"));
        assertThrows(BadCredentialsException.class, () -> profile.roles(connection, user));

        when(connection.compare(group, "member", user.getName())).thenReturn(true);
        assertEquals(List.of("ROLE_READER"), profile.roles(connection, user));
    }
}
