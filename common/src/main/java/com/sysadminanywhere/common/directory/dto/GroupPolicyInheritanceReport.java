package com.sysadminanywhere.common.directory.dto;

import java.util.List;
import java.util.UUID;

public record GroupPolicyInheritanceReport(String targetDn, String siteDn, List<Row> rows) {
    public record Row(GroupPolicyLinkDto link, String displayName, Boolean userEnabled, Boolean computerEnabled,
                      Integer userVersion, Integer computerVersion, WmiFilter wmiFilter, ApplyPermissions applyPermissions) {
    }

    public record WmiFilter(Status status, String domain, UUID id, String displayName) {
        public enum Status { NOT_REPORTED, INVALID_REFERENCE, UNRESOLVED, CONFIGURED }
    }

    public record ApplyPermissions(Status status, List<Rule> rules) {
        public enum Status { AVAILABLE, PARTIAL, NO_DACL, UNAVAILABLE, INVALID }

        public record Rule(String sid, boolean allowed, boolean inherited) {
        }
    }
}
