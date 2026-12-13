package com.sysadminanywhere.directory.service;

import java.util.List;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.apache.directory.api.ldap.model.message.SearchScope;
import org.apache.directory.api.ldap.model.name.Dn;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UsersBulkAccountStatusTest {
    @Test
    void encodesAdPasswordAsQuotedUtf16LittleEndian() {
        assertArrayEquals(new byte[]{34, 0, 65, 0, 0x16, 0x04, 34, 0},
                UsersService.encodeAdPassword("AЖ"));
    }

    @Test
    void continuesAfterLdapDeniesAnAccountUpdate() throws Exception {
        String denied = "CN=Denied User,DC=example,DC=com";
        String allowed = "CN=Allowed User,DC=example,DC=com";
        String filter = "(&(objectClass=user)(objectCategory=person))";
        var ldap = mock(LdapService.class);
        for (String dn : List.of(denied, allowed)) {
            var entry = new DefaultEntry(dn);
            entry.add("userAccountControl", "512");
            when(ldap.search(new Dn(dn), filter, SearchScope.OBJECT)).thenReturn(List.of(entry));
            when(ldap.updateAccountControl(entry, 512, 514)).thenReturn(dn.equals(allowed));
        }

        var result = new UsersService(ldap).bulkChangeAccountStatus(List.of(denied, allowed), true);

        assertEquals(1, result.getUpdated());
        assertEquals(List.of(denied), result.getFailures());
    }

    @Test
    void updatesUserAndReportsComputerAsFailure() throws Exception {
        String user = "CN=Test User,DC=example,DC=com";
        String computer = "CN=Test Computer,DC=example,DC=com";
        String filter = "(&(objectClass=user)(objectCategory=person))";
        var ldap = mock(LdapService.class);
        var entry = new DefaultEntry(user);
        entry.add("userAccountControl", "512");
        when(ldap.search(new Dn(user), filter, SearchScope.OBJECT)).thenReturn(List.of(entry));
        when(ldap.search(new Dn(computer), filter, SearchScope.OBJECT)).thenReturn(List.of());
        when(ldap.updateAccountControl(entry, 512, 514)).thenReturn(true);

        var result = new UsersService(ldap).bulkChangeAccountStatus(List.of(computer, user), true);

        assertEquals(List.of(computer), result.getFailures());
        assertEquals(1, result.getUpdated());
        verify(ldap, times(1)).updateAccountControl(entry, 512, 514);
    }
}
