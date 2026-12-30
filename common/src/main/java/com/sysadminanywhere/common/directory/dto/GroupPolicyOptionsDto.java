package com.sysadminanywhere.common.directory.dto;

public final class GroupPolicyOptionsDto {
    private GroupPolicyOptionsDto() {}

    public record Sections(Integer flags, Boolean userEnabled, Boolean computerEnabled) {}
    public record Inheritance(Integer options, Boolean blocked) {}
}
