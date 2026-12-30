package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public record OpenLdapMembershipDto(List<Member> members, boolean partial) {
    public record Member(String value, Type type) {}
    public enum Type { DN, UID }
}
