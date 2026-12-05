package com.sysadminanywhere.common.directory.dto;

public record GroupPolicySysvolDto(Status status, Long directoryVersion, Long templateVersion,
                                  GroupPolicySecuritySettingsDto securitySettings) {
    public GroupPolicySysvolDto(Status status, Long directoryVersion, Long templateVersion) {
        this(status, directoryVersion, templateVersion, null);
    }

    public enum Status { NOT_CONFIGURED, MISSING, UNREADABLE, INVALID, MATCH, MISMATCH }
}
