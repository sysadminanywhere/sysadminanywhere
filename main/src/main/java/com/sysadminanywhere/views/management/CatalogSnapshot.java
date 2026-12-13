package com.sysadminanywhere.views.management;

import com.sysadminanywhere.service.DirectoryBrowseService.CatalogPage;

import java.net.URI;
import java.util.function.Supplier;

// Scoped to one list in one view. LDAP cookies never leave the Directory connection.
final class CatalogSnapshot {
    private static final int PAGE_SIZE = 100;
    private CatalogPage snapshot;

    void clear() {
        snapshot = null;
    }

    CatalogPage page(URI request, Supplier<CatalogPage> load) {
        if (request == null) {
            clear();
            snapshot = load.get();
        }
        int start = request == null ? 0 : Integer.parseInt(request.getSchemeSpecificPart());
        int end = Math.min(start + PAGE_SIZE, snapshot.entries().size());
        URI next = end < snapshot.entries().size() ? URI.create("offset:" + end) : null;
        return new CatalogPage(snapshot.entries().subList(start, end), next, snapshot.limitReached());
    }
}
