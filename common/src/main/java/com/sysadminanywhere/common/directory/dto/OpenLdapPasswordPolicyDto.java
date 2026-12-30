package com.sysadminanywhere.common.directory.dto;

import java.util.List;
import java.util.Map;

public record OpenLdapPasswordPolicyDto(Status status, String dn, Map<String, String> settings, String accountLockedTime) {
    public record Choice(String dn, String name) {}
    public record Listing(List<Choice> policies, boolean limitReached) {}
    public record Assignment(String policyDn, boolean clear) {}
    public enum AccountAction { LOCK, UNLOCK }

    public enum Status { VISIBLE, NO_VISIBLE_ASSIGNMENT, UNAVAILABLE }
}
