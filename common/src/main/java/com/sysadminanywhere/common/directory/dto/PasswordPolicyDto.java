package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public record PasswordPolicyDto(String dn, String name, boolean fineGrained, Integer precedence,
                                Integer minimumLength, Integer historyLength, Boolean complexity,
                                Boolean reversibleEncryption, Long minimumAgeSeconds, Long maximumAgeSeconds,
                                Integer lockoutThreshold, Long lockoutDurationSeconds, Long lockoutWindowSeconds,
                                List<String> subjects) {}
