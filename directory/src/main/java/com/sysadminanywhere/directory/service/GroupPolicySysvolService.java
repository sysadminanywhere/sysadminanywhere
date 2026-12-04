package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicySysvolDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicySysvolDto.Status;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Service
public class GroupPolicySysvolService {
    private static final int MAX_INI_BYTES = 16384;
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
            Path file = root.resolve(folder).resolve("GPT.INI").toRealPath();
            if (!file.startsWith(root) || !Files.isRegularFile(file)) {
                return new GroupPolicySysvolDto(Status.INVALID, directoryVersion, null);
            }

            try (var input = Files.newInputStream(file)) {
                byte[] bytes = input.readNBytes(MAX_INI_BYTES + 1);
                Long templateVersion = bytes.length > MAX_INI_BYTES ? null : readVersion(bytes);
                Status status = templateVersion == null || directoryVersion == null ? Status.INVALID
                        : templateVersion.equals(directoryVersion) ? Status.MATCH : Status.MISMATCH;
                return new GroupPolicySysvolDto(status, directoryVersion, templateVersion);
            }
        } catch (NoSuchFileException exception) {
            return new GroupPolicySysvolDto(Status.MISSING, directoryVersion, null);
        } catch (IOException | SecurityException exception) {
            return new GroupPolicySysvolDto(Status.UNREADABLE, directoryVersion, null);
        }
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
