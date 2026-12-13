package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.GroupPolicyTargetDto;
import java.util.List;
import org.apache.directory.api.ldap.model.message.ModifyRequest;
import org.apache.directory.api.ldap.model.message.ModifyResponseImpl;
import org.apache.directory.api.ldap.model.message.ResultCodeEnum;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GroupPolicyLinkAuthorizationTest {
    @Test
    void mapsTheCurrentOperatorsLdapDenialToForbidden() throws Exception {
        String target = "OU=Lab,DC=example,DC=com";
        String policy = "CN={E199500F-7ACC-4EFD-B3E7-CD5E4BEF28D2},CN=Policies,CN=System,DC=example,DC=com";
        String revision = "[LDAP://" + policy + ";1]";
        var vault = mock(VaultService.class);
        var connections = mock(UserConnectionManager.class);
        var ldap = mock(LdapConnection.class);
        var directory = spy(new LdapService(null, vault, connections, null, null,
                mock(FreeIpaProfile.class), mock(OpenLdapProfile.class), DirectoryProvider.OPENLDAP));
        doReturn(new GroupPolicyTargetDto(target, revision, List.of(), true, 0))
                .when(directory).getGroupPolicyTarget(target);
        when(vault.getPassword("main", "operator")).thenReturn("test-password");
        when(connections.getConnection("main", "operator", "test-password")).thenReturn(ldap);
        var denial = new ModifyResponseImpl();
        denial.getLdapResult().setResultCode(ResultCodeEnum.INSUFFICIENT_ACCESS_RIGHTS);
        when(ldap.modify(any(ModifyRequest.class))).thenReturn(denial);

        var actor = new UsernamePasswordAuthenticationToken("operator", null, List.of());
        actor.setDetails("main");
        var original = SecurityContextHolder.getContext();
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(actor);
        SecurityContextHolder.setContext(context);
        try {
            var failure = assertThrows(ResponseStatusException.class,
                    () -> directory.changeGroupPolicyLink(target, revision, policy, true, 1, false, false));
            assertEquals(HttpStatus.FORBIDDEN, failure.getStatusCode());
            verify(connections).getConnection("main", "operator", "test-password");
        } finally {
            SecurityContextHolder.setContext(original);
        }
    }
}
