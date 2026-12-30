package com.sysadminanywhere.common.directory.dto;

public record OpenLdapCapabilities(String organizationalUnitBaseDn, boolean manageOrganizationalUnits,
                                   boolean managePasswordPolicies, boolean moveUsers, boolean moveGroups) {
}
