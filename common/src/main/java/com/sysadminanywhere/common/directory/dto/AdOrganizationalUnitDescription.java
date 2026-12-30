package com.sysadminanywhere.common.directory.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record AdOrganizationalUnitDescription(@NotNull @Size(max = 1024) String description) {
}
