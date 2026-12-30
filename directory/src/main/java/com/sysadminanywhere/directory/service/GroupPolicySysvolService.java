package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicySecuritySettingsDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicySecuritySettingsDto.Setting;
import com.sysadminanywhere.common.directory.dto.GroupPolicySysvolDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicySysvolDto.Status;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class GroupPolicySysvolService {
    private static final int MAX_INI_BYTES = 16384;
    private static final int MAX_SECURITY_TEMPLATE_BYTES = 256 * 1024;
    private static final Pattern INTEGER = Pattern.compile("-?[0-9]{1,10}");
    private static final Map<String, List<String>> SECURITY_KEYS = Map.of(
            "System Access", List.of("MinimumPasswordAge", "MaximumPasswordAge", "MinimumPasswordLength",
                    "PasswordComplexity", "PasswordHistorySize", "ClearTextPassword", "LockoutBadCount",
                    "ResetLockoutCount", "LockoutDuration"),
            "Kerberos Policy", List.of("MaxTicketAge", "MaxRenewAge", "MaxServiceAge", "MaxClockSkew",
                    "TicketValidateClient"),
            "Event Audit", List.of("AuditSystemEvents", "AuditLogonEvents", "AuditObjectAccess",
                    "AuditPrivilegeUse", "AuditPolicyChange", "AuditAccountManage", "AuditProcessTracking",
                    "AuditDSAccess", "AuditAccountLogon"));
    private static final Pattern VERSION = Pattern.compile("(?i)^Version\\s*=\\s*([0-9]{1,10})$");
    private final Path policyRoot;

    public GroupPolicySysvolService(@Value("${directory.gpo.sysvol-policies-path:}") String directory) {
        policyRoot = directory.isBlank() ? null : Path.of(directory).toAbsolutePath().normalize();
    }

    public GroupPolicySysvolDto inspect(UUID policyId, Long directoryVersion) {
        if (policyRoot == null) return new GroupPolicySysvolDto(Status.NOT_CONFIGURED, directoryVersion, null);

        Path root;
        try {
            root = policyRoot.toRealPath();
        } catch (IOException | SecurityException exception) {
            return new GroupPolicySysvolDto(Status.UNREADABLE, directoryVersion, null);
        }

        try {
            String folder = "{" + policyId.toString().toUpperCase(Locale.ROOT) + "}";
            Path policy = root.resolve(folder);
            if (!policy.equals(policy.toRealPath())) {
                return new GroupPolicySysvolDto(Status.INVALID, directoryVersion, null);
            }
            Path file = policy.resolve("GPT.INI").toRealPath();
            if (!file.startsWith(policy) || !Files.isRegularFile(file)) {
                return new GroupPolicySysvolDto(Status.INVALID, directoryVersion, null);
            }

            try (var input = Files.newInputStream(file)) {
                byte[] bytes = input.readNBytes(MAX_INI_BYTES + 1);
                Long templateVersion = bytes.length > MAX_INI_BYTES ? null : readVersion(bytes);
                Status status = templateVersion == null || directoryVersion == null ? Status.INVALID
                        : templateVersion.equals(directoryVersion) ? Status.MATCH : Status.MISMATCH;
                return new GroupPolicySysvolDto(status, directoryVersion, templateVersion, inspectSecuritySettings(policy));
            }
        } catch (NoSuchFileException exception) {
            return new GroupPolicySysvolDto(Status.MISSING, directoryVersion, null);
        } catch (IOException | SecurityException exception) {
            return new GroupPolicySysvolDto(Status.UNREADABLE, directoryVersion, null);
        }
    }

    private GroupPolicySecuritySettingsDto inspectSecuritySettings(Path policy) {
        try {
            Path file = policy.resolve("Machine").resolve("Microsoft").resolve("Windows NT")
                    .resolve("SecEdit").resolve("GptTmpl.inf").toRealPath();
            if (!file.startsWith(policy) || !Files.isRegularFile(file)) {
                return new GroupPolicySecuritySettingsDto(GroupPolicySecuritySettingsDto.Status.INVALID);
            }
            try (var input = Files.newInputStream(file)) {
                return readSecuritySettings(input.readNBytes(MAX_SECURITY_TEMPLATE_BYTES + 1));
            }
        } catch (NoSuchFileException exception) {
            return new GroupPolicySecuritySettingsDto(GroupPolicySecuritySettingsDto.Status.MISSING);
        } catch (IOException | SecurityException exception) {
            return new GroupPolicySecuritySettingsDto(GroupPolicySecuritySettingsDto.Status.UNREADABLE);
        }
    }

    static GroupPolicySecuritySettingsDto readSecuritySettings(byte[] bytes) {
        var invalid = new GroupPolicySecuritySettingsDto(GroupPolicySecuritySettingsDto.Status.INVALID);
        if (bytes.length < 2 || bytes.length > MAX_SECURITY_TEMPLATE_BYTES
                || bytes[0] != (byte) 0xff || bytes[1] != (byte) 0xfe) return invalid;

        String text;
        try {
            text = StandardCharsets.UTF_16LE.newDecoder()
                    .decode(ByteBuffer.wrap(bytes, 2, bytes.length - 2)).toString();
        } catch (CharacterCodingException exception) {
            return invalid;
        }
        Map<String, Setting> settings = new LinkedHashMap<>();
        String section = "";
        for (String line : text.lines().toList()) {
            String trimmed = line.strip();
            if (trimmed.startsWith("[") && trimmed.endsWith("]")) {
                String header = trimmed.substring(1, trimmed.length() - 1).strip();
                section = SECURITY_KEYS.keySet().stream().filter(key -> key.equalsIgnoreCase(header)).findFirst().orElse("");
                continue;
            }
            int equals = trimmed.indexOf('=');
            if (section.isEmpty() || equals < 0 || trimmed.startsWith(";")) continue;
            String rawKey = trimmed.substring(0, equals).strip();
            String key = SECURITY_KEYS.get(section).stream().filter(candidate -> candidate.equalsIgnoreCase(rawKey))
                    .findFirst().orElse(null);
            if (key == null) continue;
            String value = trimmed.substring(equals + 1).split(";", 2)[0].strip();
            if (!INTEGER.matcher(value).matches()) return invalid;
            try {
                var setting = new Setting(section, key, Integer.parseInt(value));
                if (settings.putIfAbsent(section + "/" + key, setting) != null) return invalid;
            } catch (NumberFormatException exception) {
                return invalid;
            }
        }
        return new GroupPolicySecuritySettingsDto(settings.isEmpty() ? GroupPolicySecuritySettingsDto.Status.EMPTY
                : GroupPolicySecuritySettingsDto.Status.AVAILABLE, List.copyOf(settings.values()));
    }

    static Long readVersion(byte[] bytes) {
        var charset = StandardCharsets.UTF_8;
        if (bytes.length >= 2 && ((bytes[0] == (byte) 0xff && bytes[1] == (byte) 0xfe)
                || (bytes[0] == (byte) 0xfe && bytes[1] == (byte) 0xff))) {
            charset = StandardCharsets.UTF_16;
        }
        String text = new String(bytes, charset);
        if (text.startsWith("\uFEFF")) text = text.substring(1);
        boolean general = false;
        Long version = null;
        for (String line : text.lines().toList()) {
            String trimmed = line.strip();
            if (trimmed.startsWith("[")) general = "[General]".equalsIgnoreCase(trimmed);
            var match = VERSION.matcher(trimmed);
            if (general && match.matches()) {
                long value = Long.parseLong(match.group(1));
                if (version != null || value > 0xffffffffL) return null;
                version = value;
            }
        }
        return version;
    }
}
