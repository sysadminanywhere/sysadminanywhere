package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public record GroupPolicyTargetDto(String targetDn, String revision, List<GroupPolicyLinkDto> links,
                                   boolean supportsInheritance, Integer inheritanceOptions) {}
