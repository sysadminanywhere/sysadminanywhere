package com.sysadminanywhere.common.directory.dto;

public record GroupPolicySysvolDto(Status status, Long directoryVersion, Long templateVersion) {
    public enum Status { NOT_CONFIGURED, MISSING, UNREADABLE, INVALID, MATCH, MISMATCH }
}
