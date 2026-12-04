package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.PasswordPolicySettingsDto;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.springframework.web.server.ResponseStatusException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordPolicyServiceTest {
    @Test
    void encodesSecondsAsNegativeAdIntervalsAndRepresentsUnlimitedMaximumAge() {
        var settings = new PasswordPolicySettingsDto(10, 14, 24, true, false,
                86400L, null, 5, 1800L, 1800L);
        var attributes = PasswordPolicyService.encoded(settings);

        assertEquals("-864000000000", attributes.get("msDS-MinimumPasswordAge"));
        assertEquals(Long.toString(Long.MIN_VALUE), attributes.get("msDS-MaximumPasswordAge"));
        assertEquals("-18000000000", attributes.get("msDS-LockoutDuration"));
        assertEquals("FALSE", attributes.get("msDS-PasswordReversibleEncryptionEnabled"));
    }

    @Test
    void rejectsMaximumAgeShorterThanMinimumBeforeWriting() {
        var settings = new PasswordPolicySettingsDto(10, 14, 24, true, false,
                86400L, 3600L, 5, 1800L, 1800L);
        assertThrows(ResponseStatusException.class, () -> PasswordPolicyService.encoded(settings));
    }

    @Test
    void decodesFineGrainedSettingsAndDirectSubjects() throws Exception {
        var entry = new DefaultEntry("CN=Example,CN=Password Settings Container,CN=System,DC=example,DC=com");
        entry.add("cn", "Example");
        entry.add("msDS-PasswordSettingsPrecedence", "12");
        entry.add("msDS-PasswordComplexityEnabled", "TRUE");
        entry.add("msDS-PasswordReversibleEncryptionEnabled", "FALSE");
        entry.add("msDS-MinimumPasswordAge", "-864000000000");
        entry.add("msDS-MaximumPasswordAge", Long.toString(Long.MIN_VALUE));
        entry.add("msDS-LockoutDuration", "0");
        entry.add("msDS-PSOAppliesTo", "CN=Alice,DC=example,DC=com", "CN=Staff,DC=example,DC=com");

        var policy = PasswordPolicyService.settings(entry);
        assertAll(
                () -> assertEquals(12, policy.precedence()),
                () -> assertTrue(policy.complexity()),
                () -> assertFalse(policy.reversibleEncryption()),
                () -> assertEquals(86400L, policy.minimumAgeSeconds()),
                () -> assertNull(policy.maximumAgeSeconds()),
                () -> assertEquals(0L, policy.lockoutDurationSeconds()),
                () -> assertEquals(2, policy.subjects().size())
        );
    }
}
