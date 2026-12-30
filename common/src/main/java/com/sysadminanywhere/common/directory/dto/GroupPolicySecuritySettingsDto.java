package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public record GroupPolicySecuritySettingsDto(Status status, List<Setting> settings) {
    public enum Status { AVAILABLE, MISSING, EMPTY, INVALID, UNREADABLE }

    public record Setting(String section, String name, int value) {
    }

    public GroupPolicySecuritySettingsDto(Status status) {
        this(status, List.of());
    }
}
