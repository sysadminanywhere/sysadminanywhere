package com.sysadminanywhere.common.directory.dto;

public record OpenLdapUserDto(String login, String commonName, String surname,
                              Integer uidNumber, Integer gidNumber, String homeDirectory) {
    public record Rename(String login) {}
    public record Profile(String loginAttribute, String objectClass) {}
    public record Details(String login, Profile profile, Attributes attributes) {}
    public record Attributes(String commonName, String surname, String homeDirectory) {}
}
