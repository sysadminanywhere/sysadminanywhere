package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.service.DirectoryBrowseService.LdapCatalog;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CatalogPagesTest {
    @Test
    void supportsBackRetryAndNewSearchWithoutReusingOldTokens() {
        var pages = new CatalogPages();
        var second = URI.create("https://example.com/?page=2");
        var third = URI.create("https://example.com/?page=3");
        pages.loaded(null, second);
        pages.loaded(pages.next(), third);
        assertTrue(pages.hasPrevious());
        assertNull(pages.previous());
        assertEquals(third, pages.next());
        pages.loaded(third, null);
        assertEquals(second, pages.previous());
        assertEquals(second, pages.previous());
        pages.loaded(pages.previous(), third);
        assertNull(pages.previous());
        assertEquals(third, pages.next());
        pages.loaded(null, null);
        assertFalse(pages.hasPrevious());
        assertNull(pages.next());
    }

    @Test
    void stopsCyclicContinuation() {
        var pages = new CatalogPages();
        var token = URI.create("https://example.com/?page=2");
        pages.loaded(null, token);
        pages.loaded(token, token);
        assertNull(pages.next());
    }

    @Test
    void skipsUnaddressableRowsWithoutChangingValidNames() {
        var rows = java.util.Arrays.asList(null, " ", "Valid Name", "hidden");
        assertEquals(List.of("Valid Name"), DirectoryList.identified(rows, s -> s.equals("hidden") ? null : s));
    }

    @Test
    void incompleteResultsTakePrecedenceOverEmptyMessages() {
        assertEquals("catalog.limit catalog.omitted_identifiers",
                DirectoryList.resultMessage(true, false, true, true, key -> key));
        assertEquals("catalog.omitted_identifiers", DirectoryList.resultMessage(true, true, false, true, key -> key));
        assertEquals("catalog.no_members", DirectoryList.resultMessage(true, true, false, false, key -> key));
        assertEquals("catalog.no_results", DirectoryList.resultMessage(true, false, false, false, key -> key));
        assertEquals("", DirectoryList.resultMessage(false, false, false, false, key -> key));
        assertEquals("unknown", DirectoryList.valueOrUnknown(" ", "unknown"));
        assertEquals("unknown", DirectoryList.valueOrUnknown(null, "unknown"));
        var status = new com.vaadin.flow.component.html.Span();
        DirectoryList.feedback(status, "error", true);
        assertEquals("alert", status.getElement().getAttribute("role"));
        DirectoryList.feedback(status, "", false);
        assertEquals("status", status.getElement().getAttribute("role"));
        assertEquals(false, status.isVisible());
    }

    @Test
    void exportRequiresCompleteSnapshotAndIncludesAllPages() {
        var snapshot = new CatalogSnapshot();
        var rows = java.util.stream.IntStream.range(0, 101).mapToObj(i ->
                new com.sysadminanywhere.common.directory.dto.DirectorySearchResult.Entry("user" + i, "", "", null)).toList();
        for (boolean limited : List.of(true, false)) {
            snapshot.page(null, () -> new com.sysadminanywhere.service.DirectoryBrowseService.CatalogPage(
                    rows, null, limited, !limited));
            assertNull(snapshot.exportable());
            snapshot.clear();
        }
        snapshot.page(null, () -> new com.sysadminanywhere.service.DirectoryBrowseService.CatalogPage(rows, null, false));
        assertEquals(101, snapshot.exportable().entries().size());
        snapshot.clear();
        assertNull(snapshot.exportable());
    }

    @Test
    void unknownIsNotEnabled() {
        assertEquals("catalog.unknown", CatalogListController.stateKey(null));
        assertEquals("catalog.disabled", CatalogListController.stateKey(true));
        assertEquals("catalog.enabled", CatalogListController.stateKey(false));
    }

    @Test
    void ldapReadErrorsKeepAuthorizationAndRateLimitDistinct() {
        for (String provider : List.of("freeipa", "openldap")) {
            var adapter = new LdapCatalog(null, provider);
            assertEquals("catalog.access_denied", adapter.errorKey(error(HttpStatus.FORBIDDEN)));
            assertEquals("catalog.session_expired", adapter.errorKey(error(HttpStatus.UNAUTHORIZED)));
            assertEquals("catalog.throttled", adapter.errorKey(error(HttpStatus.TOO_MANY_REQUESTS)));
            assertEquals(provider + ".read_error", adapter.errorKey(error(HttpStatus.BAD_REQUEST)));
        }
    }

    @Test
    void bulkPreservesSuccessAndStopsAfterUncertainWrite() {
        var client = mock(LdapCatalogClient.class);
        doThrow(error(HttpStatus.FORBIDDEN)).when(client).setDisabled("denied", true);
        doThrow(new org.springframework.web.client.RestClientException("timeout"))
                .when(client).setDisabled("unknown", true);
        var results = LdapBulkAccounts.apply("freeipa", List.of("denied", "ok", "ok", "unknown", "later"),
                name -> client.setDisabled(name, true));
        assertEquals(List.of("freeipa.write_denied", "freeipa.write_done", "freeipa.write_error",
                "catalog.not_attempted"), List.copyOf(results.values()));
        assertEquals(List.of("denied"), LdapBulkAccounts.rejectedNames("freeipa", results));
        verify(client).setDisabled("ok", true);
        verify(client).setDisabled("unknown", true);
        verify(client, never()).setDisabled("later", true);
    }

    @Test
    void membershipRetryExcludesSuccessThrottledAndUnattemptedRows() {
        var client = mock(LdapCatalogClient.class);
        doThrow(error(HttpStatus.CONFLICT)).when(client).changeUserMember("openldap", "staff", "last", false);
        doThrow(error(HttpStatus.TOO_MANY_REQUESTS)).when(client).changeUserMember("openldap", "staff", "busy", false);
        var results = LdapBulkAccounts.apply("openldap", List.of("first", "last", "busy", "later"),
                name -> client.changeUserMember("openldap", "staff", name, false));
        assertEquals(List.of("openldap.write_done", "openldap.write_rejected", "catalog.throttled",
                "catalog.not_attempted"), List.copyOf(results.values()));
        assertEquals(List.of("last"), LdapBulkAccounts.rejectedNames("openldap", results));
        verify(client, never()).changeUserMember("openldap", "staff", "later", false);
    }

    private static HttpClientErrorException error(HttpStatus status) {
        return HttpClientErrorException.create(status, "", HttpHeaders.EMPTY, null, null);
    }
}
