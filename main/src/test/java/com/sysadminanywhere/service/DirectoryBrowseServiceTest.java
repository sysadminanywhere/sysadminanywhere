package com.sysadminanywhere.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult.Entry;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DirectoryBrowseServiceTest {
    @Test
    void distinguishesConflictsFromTemporaryFailures() {
        for (var code : List.of(HttpStatus.CONFLICT, HttpStatus.PRECONDITION_FAILED)) {
            assertEquals("catalog.changed", DirectoryBrowseService.directoryErrorKey(new HttpClientErrorException(code), "fallback"));
        }
        var outage = new org.springframework.web.client.HttpServerErrorException(HttpStatus.SERVICE_UNAVAILABLE);
        assertEquals("directory.unavailable", DirectoryBrowseService.directoryErrorKey(outage, "fallback"));
        assertEquals("catalog.write_unconfirmed", DirectoryBrowseService.writeErrorKey(outage, "fallback"));
    }

    @Test
    void distinguishesInterruptedReadsFromUnconfirmedWrites() {
        var failure = new org.springframework.web.client.ResourceAccessException("internal endpoint");
        assertEquals("catalog.connection_lost", DirectoryBrowseService.directoryErrorKey(failure, "fallback"));
        assertEquals("catalog.write_unconfirmed", DirectoryBrowseService.writeErrorKey(failure, "fallback"));
        assertEquals("catalog.session_expired", DirectoryBrowseService.writeErrorKey(
                new HttpClientErrorException(HttpStatus.UNAUTHORIZED), "fallback"));
        assertEquals("fallback", DirectoryBrowseService.writeErrorKey(new IllegalStateException(), "fallback"));
    }

    @Test
    void entraAdapterKeepsObjectIdentityAndPageTokensForTheSharedViews() {
        var graph = mock(EntraGraphService.class);
        var adapter = entraAdapter(graph);
        var group = "00000000-0000-4000-8000-000000000001";
        var next = URI.create("https://graph.microsoft.com/v1.0/groups?$skiptoken=first");
        var memberNext = URI.create("https://graph.microsoft.com/v1.0/groups/" + group + "/members?$skiptoken=first");
        when(graph.search(true, "team", null)).thenReturn(new EntraGraphService.Page(
                List.of(new EntraGraphService.Row(group, "Team", "Support")), next));
        when(graph.search(true, "team", next)).thenReturn(new EntraGraphService.Page(List.of(), null));
        when(graph.members(group, memberNext)).thenReturn(new EntraGraphService.Page(
                List.of(new EntraGraphService.Row("member-id", "Team member", "user")), null));

        var first = adapter.search(true, "team", null);
        assertEquals(List.of(new Entry(group, "Team", "Support", null)), first.entries());
        assertEquals(next, first.next());
        assertNull(adapter.search(true, "team", first.next()).next());
        assertEquals(List.of(new Entry("member-id", "Team member", "user", null)),
                adapter.members(first.entries().getFirst().name(), memberNext).entries());
    }

    @Test
    void entraAdapterKeepsSpecificErrorMessagesForTheSharedViews() {
        var adapter = entraAdapter(mock(EntraGraphService.class));

        assertEquals("entra.session_expired", adapter.errorKey(graphError(HttpStatus.UNAUTHORIZED)));
        assertEquals("entra.access_denied", adapter.errorKey(graphError(HttpStatus.FORBIDDEN)));
        assertEquals("entra.throttled", adapter.errorKey(graphError(HttpStatus.TOO_MANY_REQUESTS)));
        assertEquals("entra.read_error", adapter.errorKey(graphError(HttpStatus.BAD_REQUEST)));
    }

    private static DirectoryBrowseService.CatalogAdapter entraAdapter(EntraGraphService graph) {
        @SuppressWarnings("unchecked")
        ObjectProvider<EntraGraphService> services = mock(ObjectProvider.class);
        when(services.getObject()).thenReturn(graph);
        return new DirectoryBrowseService(DirectoryProvider.ENTRA_ID, null, null, null, services).catalog();
    }

    private static HttpClientErrorException graphError(HttpStatus status) {
        return HttpClientErrorException.create(status, status.getReasonPhrase(), HttpHeaders.EMPTY, null, null);
    }
}
