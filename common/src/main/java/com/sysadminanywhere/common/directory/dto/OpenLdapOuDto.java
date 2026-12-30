package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public record OpenLdapOuDto(String name, String parentDn, String description) {
    public record Move(String sourceDn, String parentDn) {}
    public record Scope(String baseDn) {}
    public record Relocation(String name, String parentDn) {}
    public record Entry(String dn, String name, String description) {}
    public record Listing(String parentDn, List<Entry> entries, boolean limitReached) {}
}
