package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public record DirectorySearchResult(List<Entry> entries, boolean limitReached, boolean omittedIdentifiers) {
    public DirectorySearchResult(List<Entry> entries, boolean limitReached) {
        this(entries, limitReached, false);
    }

    public record Entry(String name, String displayName, String detail, Boolean disabled) {}
}
