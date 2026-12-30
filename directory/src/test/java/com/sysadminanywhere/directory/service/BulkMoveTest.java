package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import java.util.List;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.apache.directory.api.ldap.model.message.ModifyDnRequest;
import org.apache.directory.api.ldap.model.message.ModifyDnResponseImpl;
import org.apache.directory.api.ldap.model.message.ResultCodeEnum;
import org.apache.directory.api.ldap.model.message.SearchScope;
import org.apache.directory.api.ldap.model.name.Dn;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class BulkMoveTest {
    @Test
    void countsAndJournalsOnlyConfirmedMoves() throws Exception {
        String denied = "CN=Denied,OU=Source,DC=example,DC=com";
        String allowed = "CN=Allowed,OU=Source,DC=example,DC=com";
        String target = "OU=Target,DC=example,DC=com";
        String moved = "CN=Allowed," + target;
        var vault = mock(VaultService.class);
        var connections = mock(UserConnectionManager.class);
        var journal = mock(ChangeJournalService.class);
        var ldap = mock(LdapConnection.class);
        var directory = spy(new LdapService(null, vault, connections, journal, null,
                mock(FreeIpaProfile.class), mock(OpenLdapProfile.class), DirectoryProvider.OPENLDAP));
        for (String dn : List.of(denied, allowed, target, moved)) {
            var entry = new DefaultEntry(dn);
            entry.add("objectClass", dn.equals(target) ? "organizationalUnit" : "computer");
            doReturn(List.of(entry)).when(directory).search(new Dn(dn), "(objectClass=*)", SearchScope.OBJECT);
        }
        when(vault.getPassword("main", "operator")).thenReturn("test-password");
        when(connections.getConnection("main", "operator", "test-password")).thenReturn(ldap);
        var rejection = new ModifyDnResponseImpl();
        rejection.getLdapResult().setResultCode(ResultCodeEnum.INSUFFICIENT_ACCESS_RIGHTS);
        var success = new ModifyDnResponseImpl();
        success.getLdapResult().setResultCode(ResultCodeEnum.SUCCESS);
        when(ldap.modifyDn(any(ModifyDnRequest.class))).thenReturn(rejection, success);

        var actor = new UsernamePasswordAuthenticationToken("operator", null, List.of());
        actor.setDetails("main");
        var original = SecurityContextHolder.getContext();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(actor);
        SecurityContextHolder.setContext(context);
        try {
            var result = directory.bulkMove(List.of(denied, allowed), target);
            assertEquals(1, result.getUpdated());
            assertEquals(List.of(denied), result.getFailures());
            verify(journal).record(eq("Changed"), any(), any(), eq(moved));
            verifyNoMoreInteractions(journal);
        } finally {
            SecurityContextHolder.setContext(original);
        }
    }
}
