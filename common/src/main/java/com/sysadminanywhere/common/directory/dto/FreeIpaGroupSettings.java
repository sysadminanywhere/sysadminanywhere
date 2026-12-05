package com.sysadminanywhere.common.directory.dto;

import com.fasterxml.jackson.annotation.JsonProperty;

public record FreeIpaGroupSettings(
        @JsonProperty(required = true) String description,
        Boolean posix,
        Long gidNumber
) {}
