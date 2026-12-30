package com.sysadminanywhere.directory.service;

import org.apache.directory.api.ldap.model.message.BindRequest;
import org.apache.directory.api.ldap.model.message.BindResponseImpl;
import org.apache.directory.api.ldap.model.message.ResultCodeEnum;
import org.apache.directory.ldap.client.api.LdapNetworkConnection;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserConnectionManagerTest {
    @Test
    void retirementRebindsOnlyTheMatchingServiceAndDefersClosingTheOldConnection() throws Exception {
        var manager = new UserConnectionManager();
        ReflectionTestUtils.setField(manager, "poolTtlMs", 600_000L);
        var success = new BindResponseImpl();
        success.getLdapResult().setResultCode(ResultCodeEnum.SUCCESS);
        try (var connections = mockConstruction(LdapNetworkConnection.class, (connection, context) -> {
            when(connection.bind(any(BindRequest.class))).thenReturn(success);
            when(connection.isAuthenticated()).thenReturn(true);
        })) {
            var old = manager.getConnection("main", "operator", "first");
            var other = manager.getConnection("inventory", "operator", "first");
            manager.retireConnection(" main ", "operator");
            var replacement = manager.getConnection("main", "operator", "second");

            assertNotSame(old, replacement);
            assertSame(other, manager.getConnection("inventory", "operator", "first"));
            manager.cleanupIdlePools();
            verify(old, never()).close();

            ReflectionTestUtils.setField(manager, "poolTtlMs", -1L);
            manager.cleanupIdlePools();
            verify(old).close();
        }
    }

    @Test
    void failedBindIsClosedAndNeverPooled() throws Exception {
        var manager = new UserConnectionManager();
        var failure = new BindResponseImpl();
        failure.getLdapResult().setResultCode(ResultCodeEnum.INVALID_CREDENTIALS);
        try (var connections = mockConstruction(LdapNetworkConnection.class, (connection, context) ->
                when(connection.bind(any(BindRequest.class))).thenReturn(failure))) {
            assertThrows(RuntimeException.class, () -> manager.getConnection("main", "operator", "wrong"));
            assertThrows(RuntimeException.class, () -> manager.getConnection("main", "operator", "wrong"));
            assertEquals(2, connections.constructed().size());
            for (var connection : connections.constructed()) {
                verify(connection).close();
            }
        }
    }
}
