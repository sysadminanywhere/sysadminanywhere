package com.sysadminanywhere.common.directory.dto;

import java.util.List;
import java.util.UUID;

public record GroupPolicyInheritanceReport(String targetDn, String siteDn, String userDn, String computerHost,
                                           LoopbackMode loopbackMode, List<Row> rows) {
    public record Row(GroupPolicyLinkDto link, String displayName, Boolean userEnabled, Boolean computerEnabled,
                      Integer userVersion, Integer computerVersion, WmiFilter wmiFilter, ApplyPermissions applyPermissions,
                      EffectiveApply effectiveApply, Applicability applicability,
                      EffectiveApply computerEffectiveApply, Applicability computerApplicability,
                      PolicySource source, Integer localUserApplications) {
    }

    public enum LoopbackMode { NORMAL, MERGE, REPLACE, UNAVAILABLE }

    public enum PolicySource { USER, COMPUTER, LOCAL }

    public enum Applicability { APPLIES, DOES_NOT_APPLY, UNDETERMINED }

    public enum EffectiveApply { ALLOWED, DENIED, UNAVAILABLE }

    public record WmiFilter(Status status, String domain, UUID id, String displayName) {
        public enum Status { NOT_REPORTED, INVALID_REFERENCE, UNRESOLVED, CONFIGURED, MATCH, NO_MATCH, EVALUATION_FAILED }
    }

    public record ApplyPermissions(Status status, List<Rule> rules) {
        public enum Status { AVAILABLE, PARTIAL, NO_DACL, UNAVAILABLE, INVALID }

        public record Rule(String sid, boolean allowed, boolean inherited) {
        }
    }
}
