package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public record CatalogMembershipReport(List<Row> rows, boolean partial) {
    public record Row(String group, String groupDn, String scope, String type, String member) {}
}
