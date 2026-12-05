package com.sysadminanywhere.common.directory.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AdOrganizationalUnitRequest(@NotBlank String parentDn,
                                          @NotBlank @Size(max = 64) String name,
                                          @Size(max = 1024) String description) {
}
