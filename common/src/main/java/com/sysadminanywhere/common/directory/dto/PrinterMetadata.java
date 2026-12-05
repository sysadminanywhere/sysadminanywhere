package com.sysadminanywhere.common.directory.dto;

import jakarta.validation.constraints.Size;

public record PrinterMetadata(@Size(max = 1024) String description, @Size(max = 1024) String location) {
}
