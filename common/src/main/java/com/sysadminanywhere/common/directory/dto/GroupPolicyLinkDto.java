package com.sysadminanywhere.common.directory.dto;

public record GroupPolicyLinkDto(String policyDn, String targetDn, int order, boolean enabled, boolean enforced) {}
