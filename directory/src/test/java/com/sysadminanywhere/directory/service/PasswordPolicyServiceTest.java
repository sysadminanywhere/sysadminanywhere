package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.PasswordPolicySettingsDto;
import java.util.List;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.apache.directory.api.ldap.model.message.ModifyRequest;
import org.apache.directory.api.ldap.model.message.SearchScope;
import org.apache.directory.api.ldap.model.name.Dn;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class PasswordPolicyServiceTest {
    @Test
    void returnsCreatedPolicyWithoutRequiringReadPermission() throws Exception {
        var domain = new Dn("DC=example,DC=com");
        var ldap = mock(LdapService.class);
        when(ldap.getDomainEntry()).thenReturn(new DefaultEntry());
        when(ldap.getBaseDn()).thenReturn(domain);
        var requested = new PasswordPolicySettingsDto(10, 14, 24, true, false,
                86400L, null, 5, 1800L, 1800L);

        var created = new PasswordPolicyService(ldap).create("Example", requested);

        assertEquals("CN=Example,CN=Password Settings Container,CN=System," + domain, created.dn());
        assertEquals(requested, PasswordPolicySettingsDto.from(created));
        assertTrue(created.subjects().isEmpty());
        verify(ldap).addPasswordPolicy(any());
        verify(ldap, never()).searchWithAttributes(any(Dn.class), anyString(), any(SearchScope.class), any(String[].class));
    }

    @Test
    void rejectsStaleSettingsAndLeavesAssignmentsOutOfTheUpdate() throws Exception {
        var domain = new Dn("DC=example,DC=com");
        var dn = new Dn("CN=Example,CN=Password Settings Container,CN=System," + domain);
        var current = new PasswordPolicySettingsDto(10, 14, 24, true, false,
                86400L, null, 5, 1800L, 1800L);
        var changed = new PasswordPolicySettingsDto(10, 16, 24, true, false,
                86400L, null, 5, 1800L, 1800L);
        var entry = new DefaultEntry(dn);
        for (var field : PasswordPolicyService.encoded(current).entrySet()) {
            entry.add(field.getKey(), field.getValue());
        }
        entry.add("msDS-PSOAppliesTo", "CN=Alice," + domain);
        var ldap = mock(LdapService.class);
        when(ldap.getDomainEntry()).thenReturn(new DefaultEntry());
        when(ldap.getBaseDn()).thenReturn(domain);
        when(ldap.searchWithAttributes(eq(dn), eq("(objectClass=msDS-PasswordSettings)"),
                eq(SearchScope.OBJECT), any(String[].class))).thenReturn(List.of(entry));
        var service = new PasswordPolicyService(ldap);

        var failure = assertThrows(ResponseStatusException.class,
                () -> service.update(dn.getName(), changed, current));
        assertEquals(HttpStatus.CONFLICT, failure.getStatusCode());
        verify(ldap, never()).updatePasswordPolicy(any());

        service.update(dn.getName(), current, changed);
        var request = ArgumentCaptor.forClass(ModifyRequest.class);
        verify(ldap).updatePasswordPolicy(request.capture());
        var modifications = List.copyOf(request.getValue().getModifications());
        assertEquals(2, modifications.size());
        assertEquals(List.of("14", "16"),
                modifications.stream().map(modification -> modification.getAttribute().get().getString()).toList());
        assertTrue(modifications.stream().allMatch(modification ->
                "msDS-MinimumPasswordLength".equalsIgnoreCase(modification.getAttribute().getId())));
    }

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
