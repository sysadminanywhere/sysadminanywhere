package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public record OpenLdapDescriptionDto(String description, List<String> expected) {
    public OpenLdapDescriptionDto(String description) {
        this(description, null);
    }
}
