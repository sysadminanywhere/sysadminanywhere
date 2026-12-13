package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import org.apache.directory.api.ldap.model.cursor.SearchCursor;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.apache.directory.api.ldap.model.message.ResultCodeEnum;
import org.apache.directory.api.ldap.model.message.SearchRequest;
import org.apache.directory.api.ldap.model.message.SearchResultDoneImpl;
import org.apache.directory.api.ldap.model.message.SearchResultEntry;
import org.apache.directory.api.ldap.model.message.controls.PagedResults;
import org.apache.directory.api.ldap.model.message.controls.PagedResultsImpl;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LdapCatalogPagingTest {
    private final LdapConnection connection = mock(LdapConnection.class);

    private LdapCatalogService catalog() throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, "ou=people,dc=test", "ou=groups,dc=test",
                "uid", "inetOrgPerson", "", "", "", "", true, true);
        var ldap = mock(LdapService.class);
        when(ldap.executeAsCatalogUser(any())).thenAnswer(call ->
                call.<LdapService.LdapConnectionOperation<?>>getArgument(0).execute(connection));
        return new LdapCatalogService(mock(FreeIpaProfile.class), profile, ldap);
    }

    private SearchCursor page(String login, byte[] cookie, ResultCodeEnum code) throws Exception {
        var cursor = mock(SearchCursor.class);
        var done = new SearchResultDoneImpl();
        done.getLdapResult().setResultCode(code);
        if (cookie != null) {
            var control = new PagedResultsImpl();
            control.setCookie(cookie);
            done.addControl(control);
        }
        when(cursor.getSearchResultDone()).thenReturn(done);
        var row = mock(SearchResultEntry.class);
        var user = new DefaultEntry("uid=" + login + ",ou=people,dc=test", "uid: " + login, "cn: " + login);
        when(row.getEntry()).thenReturn(user);
        when(cursor.next()).thenReturn(true, false);
        when(cursor.get()).thenReturn(row);
        return cursor;
    }

    @Test
    void followsCookieWithinOneOperatorConnectionAndSortsCombinedRows() throws Exception {
        var catalog = catalog();
        var first = page("zoe", new byte[]{7}, ResultCodeEnum.SUCCESS);
        var last = page("alex", new byte[0], ResultCodeEnum.SUCCESS);
        when(connection.search(any(SearchRequest.class))).thenReturn(first).thenAnswer(call -> {
            SearchRequest request = call.getArgument(0);
            var paging = (PagedResults) request.getControl(PagedResults.OID);
            assertArrayEquals(new byte[]{7}, paging.getCookie());
            assertEquals(100, paging.getSize());
            return last;
        });
        var result = catalog.users("", 1000);
        assertFalse(result.limitReached());
        assertEquals(2, result.entries().size());
        assertEquals("alex", result.entries().getFirst().name());
        verify(connection, times(2)).search(any(SearchRequest.class));
    }

    @Test
    void detectsServerLimitWithoutPagingSupportAndRejectsInvalidLimits() throws Exception {
        var catalog = catalog();
        var only = page("sam", null, ResultCodeEnum.SIZE_LIMIT_EXCEEDED);
        when(connection.search(any(SearchRequest.class))).thenReturn(only);
        assertTrue(catalog.users("", 1000).limitReached());
        assertThrows(ResponseStatusException.class, () -> catalog.groups("", 1001));
        assertThrows(ResponseStatusException.class, () -> catalog.users("", 0));
        verify(connection).search(any(SearchRequest.class));
    }
}
