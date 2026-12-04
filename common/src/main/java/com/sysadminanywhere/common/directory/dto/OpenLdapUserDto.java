package com.sysadminanywhere.common.directory.dto;

public record OpenLdapUserDto(String login, String commonName, String surname,
                              Integer uidNumber, Integer gidNumber, String homeDirectory) {
    public record Profile(String loginAttribute, String objectClass) {}
}
