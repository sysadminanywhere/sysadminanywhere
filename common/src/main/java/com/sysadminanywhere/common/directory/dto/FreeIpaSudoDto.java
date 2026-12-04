package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public record FreeIpaSudoDto(String name, String description, Boolean enabled, Integer order) {
    public record Settings(String description, Integer order) {}
    public record Assignments(java.util.Map<Member, List<String>> members, java.util.Set<Category> allCategories, List<String> options,
                              java.util.Map<Member, List<String>> externalMembers) {}

    public enum Category {
        USER("usercategory"), HOST("hostcategory"), COMMAND("cmdcategory"),
        RUN_AS_USER("ipasudorunasusercategory"), RUN_AS_GROUP("ipasudorunasgroupcategory");

        private final String attribute;

        Category(String attribute) {
            this.attribute = attribute;
        }

        public String attribute() { return attribute; }
    }

    public enum Member {
        USER("user", "user", "memberuser"), GROUP("user", "group", "memberuser"),
        HOST("host", "host", "memberhost"), HOSTGROUP("host", "hostgroup", "memberhost"),
        HOST_MASK("host", "hostmask", "hostmask"),
        ALLOW_COMMAND("allow_command", "sudocmd", "memberallowcmd"),
        ALLOW_COMMAND_GROUP("allow_command", "sudocmdgroup", "memberallowcmd"),
        DENY_COMMAND("deny_command", "sudocmd", "memberdenycmd"),
        DENY_COMMAND_GROUP("deny_command", "sudocmdgroup", "memberdenycmd"),
        RUN_AS_USER("runasuser", "user", "ipasudorunas"),
        RUN_AS_USER_GROUP("runasuser", "group", "ipasudorunas"),
        RUN_AS_GROUP("runasgroup", "group", "ipasudorunasgroup");

        private final String operation;
        private final String option;
        private final String attribute;

        Member(String operation, String option, String attribute) {
            this.operation = operation;
            this.option = option;
            this.attribute = option.equals("hostmask") ? attribute : attribute + "_" + option;
        }

        public String operation() { return operation; }
        public String option() { return option; }
        public String attribute() { return attribute; }

        public String externalAttribute() {
            return switch (this) {
                case USER, GROUP -> "externaluser";
                case HOST -> "externalhost";
                case RUN_AS_USER -> "ipasudorunasextuser";
                case RUN_AS_USER_GROUP -> "ipasudorunasextusergroup";
                case RUN_AS_GROUP -> "ipasudorunasextgroup";
                default -> null;
            };
        }
    }

    public enum Catalog {
        COMMAND("sudocmd", "sudocmd"), GROUP("sudocmdgroup", "cn");

        private final String operation;
        private final String key;

        Catalog(String operation, String key) {
            this.operation = operation;
            this.key = key;
        }

        public String operation() { return operation; }
        public String key() { return key; }
    }

    public record CatalogEntry(String name, String description) {}
    public record CatalogListing(List<CatalogEntry> entries, boolean truncated) {}
    public record Description(String description) {}

    public record Listing(List<FreeIpaSudoDto> rules, boolean truncated) {}
}
