package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicySysvolDto.Status;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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
    }

    @Test
    void refusesAmbiguousOrOutOfRangeVersions() {
        assertNull(GroupPolicySysvolService.readVersion(
                "[General]\nVersion=1\nVersion=2\n".getBytes(StandardCharsets.UTF_8)));
        assertNull(GroupPolicySysvolService.readVersion(
                "[General]\nVersion=4294967296\n".getBytes(StandardCharsets.UTF_8)));
    }
}
