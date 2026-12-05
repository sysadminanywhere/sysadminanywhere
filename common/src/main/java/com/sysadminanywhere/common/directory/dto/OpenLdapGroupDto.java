package com.sysadminanywhere.common.directory.dto;

public record OpenLdapGroupDto(String name, Type type, Integer gidNumber, String initialMember) {
    public record Rename(String name) {}

    public enum Type {
        NAMES("groupOfNames", "member"),
        UNIQUE_NAMES("groupOfUniqueNames", "uniqueMember"),
        POSIX("posixGroup", "memberUid");

        private final String objectClass;
        private final String memberAttribute;

        Type(String objectClass, String memberAttribute) {
            this.objectClass = objectClass;
            this.memberAttribute = memberAttribute;
        }

        public String objectClass() { return objectClass; }
        public String memberAttribute() { return memberAttribute; }
    }
}
