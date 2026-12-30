package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public final class FreeIpaHbacDto {
    private FreeIpaHbacDto() {}

    public record Rule(String name, String description, Boolean enabled) {}
    public enum Member {
        USER("user", "user"), GROUP("user", "group"), HOST("host", "host"), HOSTGROUP("host", "hostgroup"),
        SERVICE("service", "hbacsvc"), SERVICEGROUP("service", "hbacsvcgroup");

        private final String axis;
        private final String option;

        Member(String axis, String option) {
            this.axis = axis;
            this.option = option;
        }

        public String axis() { return axis; }
        public String option() { return option; }
        public String attribute() { return "member" + axis + "_" + option; }
    }

    public enum Category {
        USER, HOST, SERVICE;

        public String attribute() {
            return name().toLowerCase(java.util.Locale.ROOT) + "category";
        }
    }

    public record Assignments(java.util.Map<Member, List<String>> members, java.util.Set<Category> allCategories) {}
    public record Settings(String description) {}
    public record Listing(List<Rule> rules, boolean truncated) {}
    public record Simulation(String username, String targetHost, String service) {}
    public record Result(boolean allowed, List<String> matched, List<String> unmatched,
                         List<String> warnings, List<String> errors) {}
}
