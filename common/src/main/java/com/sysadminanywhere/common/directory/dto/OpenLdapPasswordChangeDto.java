package com.sysadminanywhere.common.directory.dto;

public final class OpenLdapPasswordChangeDto {
    private OpenLdapPasswordChangeDto() {}

    public record Change(String currentPassword, String newPassword) {
        @Override public String toString() { return "OpenLDAP password change"; }
    }

    public record Reset(String newPassword) {
        @Override public String toString() { return "OpenLDAP password reset"; }
    }
}
