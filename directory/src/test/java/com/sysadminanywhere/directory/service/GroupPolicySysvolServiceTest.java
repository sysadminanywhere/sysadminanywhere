package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicySysvolDto.Status;
import com.sysadminanywhere.common.directory.dto.GroupPolicySecuritySettingsDto;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

class GroupPolicySysvolServiceTest {
    @TempDir Path root;

    @Test
    void checksMissingAndMismatchedTemplates() throws Exception {
        UUID id = UUID.fromString("E199500F-7ACC-4EFD-B3E7-CD5E4BEF28D2");
        var service = new GroupPolicySysvolService(root.toString());
        assertEquals(Status.MISSING, service.inspect(id, 17L).status());
        Path policy = Files.createDirectory(root.resolve("{E199500F-7ACC-4EFD-B3E7-CD5E4BEF28D2}"));
        Files.writeString(policy.resolve("GPT.INI"), "[General]\r\nVersion = 17\r\n", StandardCharsets.UTF_16);
        assertEquals(Status.MISMATCH, service.inspect(id, 16L).status());
        assertEquals(Status.MATCH, service.inspect(id, 17L).status());
        assertEquals(GroupPolicySecuritySettingsDto.Status.MISSING, service.inspect(id, 17L).securitySettings().status());
        var template = Files.createDirectories(policy.resolve("Machine/Microsoft/Windows NT/SecEdit")).resolve("GptTmpl.inf");
        Files.write(template, templateBytes("[System Access]\r\nMinimumPasswordLength=14\r\n"
                + "[Kerberos Policy]\r\nMaxTicketAge=10\r\n[Registry Values]\r\nIgnored=secret\r\n"
                + "[Event Audit]\r\nAuditLogonEvents=3\r\n"));
        var result = service.inspect(id, 17L).securitySettings();
        assertEquals(GroupPolicySecuritySettingsDto.Status.AVAILABLE, result.status());
        assertEquals(List.of(
                new GroupPolicySecuritySettingsDto.Setting("System Access", "MinimumPasswordLength", 14),
                new GroupPolicySecuritySettingsDto.Setting("Kerberos Policy", "MaxTicketAge", 10),
                new GroupPolicySecuritySettingsDto.Setting("Event Audit", "AuditLogonEvents", 3)), result.settings());
    }

    @Test
    void refusesVersionRedirectedToAnotherPolicy() throws Exception {
        UUID id = UUID.fromString("E199500F-7ACC-4EFD-B3E7-CD5E4BEF28D2");
        Path policy = Files.createDirectory(root.resolve("{E199500F-7ACC-4EFD-B3E7-CD5E4BEF28D2}"));
        Path other = Files.createDirectory(root.resolve("{00000000-0000-0000-0000-000000000001}"));
        Path otherVersion = Files.writeString(other.resolve("GPT.INI"), "[General]\nVersion=17\n");
        try {
            Files.createSymbolicLink(policy.resolve("GPT.INI"), otherVersion);
        } catch (IOException | UnsupportedOperationException exception) {
            assumeTrue(false, "Symbolic links are unavailable: " + exception.getMessage());
        }
        assertEquals(Status.INVALID, new GroupPolicySysvolService(root.toString()).inspect(id, 17L).status());
    }

    @Test
    void refusesAmbiguousOrOutOfRangeVersions() {
        assertNull(GroupPolicySysvolService.readVersion(
                "[General]\nVersion=1\nVersion=2\n".getBytes(StandardCharsets.UTF_8)));
        assertNull(GroupPolicySysvolService.readVersion(
                "[General]\nVersion=4294967296\n".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void refusesInvalidOrAmbiguousSecuritySettings() {
        var invalid = GroupPolicySecuritySettingsDto.Status.INVALID;
        assertEquals(invalid, GroupPolicySysvolService.readSecuritySettings(
                templateBytes("[System Access]\nLockoutBadCount=9\nlockoutbadcount=10\n")).status());
        assertEquals(invalid, GroupPolicySysvolService.readSecuritySettings(
                templateBytes("[System Access]\nLockoutBadCount=2147483648\n")).status());
        assertEquals(invalid, GroupPolicySysvolService.readSecuritySettings(new byte[256 * 1024 + 1]).status());
        assertEquals(invalid, GroupPolicySysvolService.readSecuritySettings(new byte[]{(byte) 0xff, (byte) 0xfe, 0x01}).status());
    }

    private static byte[] templateBytes(String body) {
        return ("\uFEFF" + body).getBytes(StandardCharsets.UTF_16LE);
    }
}
