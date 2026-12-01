package com.sysadminanywhere.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.common.directory.model.UserEntry;
import com.sysadminanywhere.model.ScheduledReportConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.support.StaticMessageSource;

import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScheduledReportComparisonTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void comparesTwoRunsByGuidAndRejectsAnIncompatibleTemplate() {
        var mapper = new ObjectMapper().findAndRegisterModules();
        UsersService users = mock(UsersService.class);
        var messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        var queries = new ReportQueryService(mapper, users, null, null, null, null, messages);
        var service = new ScheduledReportService(mapper, queries, null, null, messages, null, null, "",
                temporaryDirectory.resolve("config.json").toString(),
                temporaryDirectory.resolve("runs.json").toString(),
                temporaryDirectory.resolve("output").toString());
        var config = service.save(new ScheduledReportConfig(null, true, "users", "users", "DAILY", 8, 0, "CSV", ""));
        UUID renamed = UUID.randomUUID();
        UUID added = UUID.randomUUID();
        UUID removed = UUID.randomUUID();
        when(users.getAllOrThrow("", "cn", "description", "objectGUID")).thenReturn(
                List.of(user(renamed, "Before"), user(removed, "Removed")),
                List.of(user(renamed, "After"), user(added, "Added")));

        var first = service.runNow(config.getId());
        var second = service.runNow(config.getId());

        assertEquals("COMPLETED", first.getStatus());
        assertEquals("COMPLETED", second.getStatus());
        assertTrue(service.hasSnapshot(first));
        assertTrue(service.compareWithPrevious(first).isEmpty());
        var comparison = service.compareWithPrevious(second).orElseThrow();
        assertEquals(first.getStartedAt(), comparison.previousStart());
        assertEquals(List.of("cn", "description"), comparison.columns());
        assertEquals(List.of(
                new UserReportSnapshot.Change("changed", renamed, List.of("Before", ""), List.of("After", "")),
                new UserReportSnapshot.Change("added", added, List.of(), List.of("Added", "")),
                new UserReportSnapshot.Change("removed", removed, List.of("Removed", ""), List.of())),
                comparison.changes());

        config.setReportId("created");
        service.save(config);
        when(users.getAllOrThrow("", "cn", "description", "whencreated", "objectGUID"))
                .thenReturn(List.of(user(renamed, "After")));
        var differentTemplate = service.runNow(config.getId());
        assertTrue(service.hasSnapshot(differentTemplate));
        assertTrue(service.compareWithPrevious(differentTemplate).isEmpty());

        when(users.getAllOrThrow("", "cn", "description", "whencreated", "objectGUID"))
                .thenReturn(List.of(user(null, "Missing GUID")));
        var missingGuid = service.runNow(config.getId());
        assertEquals("COMPLETED", missingGuid.getStatus());
        assertFalse(service.hasSnapshot(missingGuid));
    }

    private UserEntry user(UUID id, String name) {
        UserEntry user = new UserEntry();
        user.setObjectGUID(id);
        user.setCn(name);
        return user;
    }
}
