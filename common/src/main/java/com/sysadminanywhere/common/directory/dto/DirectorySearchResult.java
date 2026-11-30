package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public record DirectorySearchResult(List<Entry> entries, boolean limitReached) {
    public record Entry(String name, String displayName, String detail, Boolean disabled) {}
}
