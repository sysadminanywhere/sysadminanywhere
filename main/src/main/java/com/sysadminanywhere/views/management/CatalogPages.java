package com.sysadminanywhere.views.management;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;

// A null request identifies the first page. Commit navigation only after a successful read.
final class CatalogPages {
    private final List<URI> requests = new ArrayList<>();
    private URI next;

    void loaded(URI request, URI continuation) {
        if (request == null) requests.clear();
        int existing = requests.indexOf(request);
        if (existing >= 0) requests.subList(existing, requests.size()).clear();
        requests.add(request);
        next = requests.contains(continuation) ? null : continuation;
    }

    int index() { return Math.max(0, requests.size() - 1); }

    boolean hasPrevious() { return requests.size() > 1; }

    URI previous() { return hasPrevious() ? requests.get(requests.size() - 2) : null; }

    URI next() { return next; }
}
