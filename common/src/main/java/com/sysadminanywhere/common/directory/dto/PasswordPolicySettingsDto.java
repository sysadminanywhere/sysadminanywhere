package com.sysadminanywhere.common.directory.dto;

public record PasswordPolicySettingsDto(Integer precedence, Integer minimumLength, Integer historyLength,
                                        Boolean complexity, Boolean reversibleEncryption, Long minimumAgeSeconds,
                                        Long maximumAgeSeconds, Integer lockoutThreshold, Long lockoutDurationSeconds,
                                        Long lockoutWindowSeconds) {
    public record Update(PasswordPolicySettingsDto expected, PasswordPolicySettingsDto settings) {}

    public static PasswordPolicySettingsDto from(PasswordPolicyDto policy) {
        return new PasswordPolicySettingsDto(policy.precedence(), policy.minimumLength(), policy.historyLength(),
                policy.complexity(), policy.reversibleEncryption(), policy.minimumAgeSeconds(), policy.maximumAgeSeconds(),
                policy.lockoutThreshold(), policy.lockoutDurationSeconds(), policy.lockoutWindowSeconds());
    }
}
