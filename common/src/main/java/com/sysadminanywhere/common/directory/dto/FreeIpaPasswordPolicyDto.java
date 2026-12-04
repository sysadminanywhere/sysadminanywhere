package com.sysadminanywhere.common.directory.dto;

import java.util.List;
import java.util.Map;

public record FreeIpaPasswordPolicyDto(String name, Map<String, Integer> settings) {
    public static final String GLOBAL = "global_policy";
    public static final List<String> FIELDS = List.of("cospriority", "krbpwdminlength", "krbpwdhistorylength",
            "krbpwdmindiffchars", "krbminpwdlife", "krbmaxpwdlife", "krbpwdmaxfailure",
            "krbpwdfailurecountinterval", "krbpwdlockoutduration");

    public record Listing(List<FreeIpaPasswordPolicyDto> policies, boolean truncated) {}
}
