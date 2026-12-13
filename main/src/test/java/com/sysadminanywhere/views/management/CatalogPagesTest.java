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
    void unknownIsNotEnabled() {
        assertEquals("catalog.unknown", CatalogListController.stateKey(null));
        assertEquals("freeipa.disabled", CatalogListController.stateKey(true));
        assertEquals("freeipa.enabled", CatalogListController.stateKey(false));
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
        var results = FreeIpaBulkAccounts.apply(client, List.of("denied", "ok", "ok", "unknown", "later"), true);
        assertEquals(List.of("freeipa.write_denied", "freeipa.write_done", "freeipa.write_error",
                "catalog.not_attempted"), List.copyOf(results.values()));
        verify(client).setDisabled("ok", true);
        verify(client).setDisabled("unknown", true);
        verify(client, never()).setDisabled("later", true);
    }

    private static HttpClientErrorException error(HttpStatus status) {
        return HttpClientErrorException.create(status, "", HttpHeaders.EMPTY, null, null);
    }
}
