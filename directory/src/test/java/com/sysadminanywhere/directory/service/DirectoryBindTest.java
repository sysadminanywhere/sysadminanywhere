package com.sysadminanywhere.directory.service;

import org.apache.directory.api.ldap.model.message.BindRequestImpl;
import org.apache.directory.api.ldap.model.message.BindResponseImpl;
import org.apache.directory.api.ldap.model.message.ResultCodeEnum;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DirectoryBindTest {
    @Test
    void rejectsFailedAndAnonymousBindsBeforeAccountLookup() throws Exception {
        var connection = mock(LdapConnection.class);
        var request = new BindRequestImpl();
        var response = new BindResponseImpl();
        when(connection.bind(request)).thenReturn(response);
        response.getLdapResult().setResultCode(ResultCodeEnum.INVALID_CREDENTIALS);
        assertThrows(BadCredentialsException.class, () -> LdapService.bindAccount(connection, request));
        response.getLdapResult().setResultCode(ResultCodeEnum.UNAVAILABLE);
        assertThrows(AuthenticationServiceException.class, () -> LdapService.bindAccount(connection, request));
        response.getLdapResult().setResultCode(ResultCodeEnum.SUCCESS);
        assertThrows(AuthenticationServiceException.class, () -> LdapService.bindAccount(connection, request));
        when(connection.isAuthenticated()).thenReturn(true);
        LdapService.bindAccount(connection, request);
    }
}
