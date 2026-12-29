package com.sysadminanywhere.views.management;

import com.sysadminanywhere.service.DirectoryBrowseService.CatalogPage;

import java.net.URI;
import java.util.function.Supplier;

// Scoped to one list in one view. LDAP cookies never leave the Directory connection.
final class CatalogSnapshot {
    private static final int PAGE_SIZE = 100;
    private CatalogPage snapshot;

    CatalogPage exportable() {
        return snapshot == null || snapshot.entries().isEmpty() || snapshot.limitReached()
                || snapshot.omittedIdentifiers() ? null : snapshot;
    }

    int pageOf(String name, int fallback) {
        var entries = snapshot.entries();
        for (int i = 0; i < entries.size(); i++) {
            if (entries.get(i).name().equals(name)) return i / PAGE_SIZE;
        }
        return Math.min(fallback, Math.max(0, entries.size() - 1) / PAGE_SIZE);
    }

    void clear() {
        snapshot = null;
    }

    CatalogPage page(URI request, Supplier<CatalogPage> load) {
        // A null cursor also means Previous from page two. Only an explicit refresh invalidates the snapshot.
        if (snapshot == null) snapshot = load.get();
        int start = request == null ? 0 : Integer.parseInt(request.getSchemeSpecificPart());
        int end = Math.min(start + PAGE_SIZE, snapshot.entries().size());
        URI next = end < snapshot.entries().size() ? URI.create("offset:" + end) : null;
        return new CatalogPage(snapshot.entries().subList(start, end), next, snapshot.limitReached(), snapshot.omittedIdentifiers());
    }
}
