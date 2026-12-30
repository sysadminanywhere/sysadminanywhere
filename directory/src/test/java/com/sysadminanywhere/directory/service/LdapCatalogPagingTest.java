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
        return catalog("uid", "inetOrgPerson");
    }

    private LdapCatalogService catalog(String rdn, String objectClass) throws Exception {
        var profile = new OpenLdapProfile(DirectoryProvider.OPENLDAP, "ou=people,dc=test", "ou=groups,dc=test",
                rdn, objectClass, "", "", "", "", true, true);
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
    void hiddenRequiredMembershipIsNotAnEmptyGroup() throws Exception {
        var catalog = catalog();
        var dn = new org.apache.directory.api.ldap.model.name.Dn("cn=team,ou=groups,dc=test");
        when(connection.lookup(dn, "objectClass", "member", "uniqueMember", "memberUid"))
                .thenReturn(new DefaultEntry(dn, "objectClass: groupOfNames"),
                        new DefaultEntry(dn, "objectClass: groupOfUniqueNames"),
                        new DefaultEntry(dn, "objectClass: posixGroup"));
        for (int i = 0; i < 2; i++) {
            var denied = assertThrows(ResponseStatusException.class, () -> catalog.groupMembers("team"));
            assertEquals(403, denied.getStatusCode().value());
        }
        assertTrue(catalog.groupMembers("team").isEmpty());
    }

    @Test
    void posixSearchByUnixUidKeepsCnAsCardKey() throws Exception {
        var catalog = catalog("cn", "posixAccount");
        var cursor = page("unixuser", null, ResultCodeEnum.SUCCESS);
        var row = mock(SearchResultEntry.class);
        when(row.getEntry()).thenReturn(new DefaultEntry("cn=Lab User,ou=people,dc=test",
                "cn: Lab User", "uid: unixuser"));
        when(cursor.get()).thenReturn(row);
        when(connection.search(any(SearchRequest.class))).thenAnswer(call -> {
            SearchRequest request = call.getArgument(0);
            String filter = request.getFilter().toString();
            assertTrue(filter.contains("uid=*unixuser*"), filter);
            assertTrue(filter.contains("cn=*unixuser*"), filter);
            assertTrue(filter.contains("posixAccount"), filter);
            return cursor;
        });
        var result = catalog.users("unixuser", 100);
        assertEquals("Lab User", result.entries().getFirst().name());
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
    void hiddenIdentifiersDoNotExposeRowsOrStopPaging() throws Exception {
        var catalog = catalog();
        var hidden = page("hidden", new byte[]{7}, ResultCodeEnum.SUCCESS);
        var row = (SearchResultEntry) hidden.get();
        when(row.getEntry()).thenReturn(new DefaultEntry("uid=hidden,ou=people,dc=test", "cn: Twin"));
        var visible = page("visible", null, ResultCodeEnum.SUCCESS);
        when(connection.search(any(SearchRequest.class))).thenReturn(hidden, visible);
        var result = catalog.users("", 1000);
        assertTrue(result.omittedIdentifiers());
        assertFalse(result.limitReached());
        assertEquals(1, result.entries().size());
        assertEquals("visible", result.entries().getFirst().name());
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
