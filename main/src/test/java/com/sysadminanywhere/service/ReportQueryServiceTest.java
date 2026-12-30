package com.sysadminanywhere.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.common.directory.model.UserEntry;
import com.sysadminanywhere.model.ReportParameters;
import com.sysadminanywhere.model.ScheduledReportConfig;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.StaticMessageSource;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportQueryServiceTest {
    private final ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
    private final UsersService users = mock(UsersService.class);
    private final StaticMessageSource messages = new StaticMessageSource();
    private final ReportQueryService reports = new ReportQueryService(mapper, users, null, null, null, null, messages);

    ReportQueryServiceTest() {
        messages.setUseCodeAsDefaultMessage(true);
    }

    @Test
    void includesBothCreationDatesAndUsesTemplateColumnOrderForCsv() {
        LocalDate day = LocalDate.of(2026, 11, 30);
        UserEntry before = created("Before", day.minusDays(1).atTime(23, 59));
        UserEntry match = created("=1+1", day.atTime(23, 59, 59));
        UserEntry after = created("After", day.plusDays(1).atStartOfDay());
        when(users.getAllOrThrow(eq(""), any(String[].class))).thenReturn(List.of(before, match, after, new UserEntry()));

        var data = reports.query("users", reports.template("users", "created"),
                new ReportParameters(null, day, day), Locale.ENGLISH);

        assertEquals(List.of(match), data.objects());
        assertArrayEquals(new String[]{"cn", "description", "whencreated"}, data.attributes());
        assertTrue(data.incomplete());
        assertEquals("2026-11-30 23:59:59", data.rows().getFirst().get("whencreated"));
        assertTrue(reports.csv(data).contains("\"'=1+1\",\"\",\"2026-11-30 23:59:59\""));
    }

    @Test
    void inactivityThresholdUsesRecordedLogonsAndLeavesLegacySchedulesUnfiltered() throws Exception {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        UserEntry old = new UserEntry();
        old.setLastLogon(now.minusDays(100));
        UserEntry recent = new UserEntry();
        recent.setLastLogon(now.minusDays(10));
        List<UserEntry> entries = List.of(old, recent, new UserEntry());
        when(users.getAllOrThrow(eq(""), any(String[].class))).thenReturn(entries);
        var config = mapper.readValue("""
                {"entry":"users","reportId":"lastlogon","format":"CSV"}
                """, ScheduledReportConfig.class);
        var template = reports.template(config.getEntry(), config.getReportId());

        assertEquals(3, reports.query(config.getEntry(), template, config.getParameters(), Locale.ENGLISH).objects().size());

        config.setParameters(new ReportParameters(90, null, null));
        var reloaded = mapper.readValue(mapper.writeValueAsBytes(config), ScheduledReportConfig.class);
        assertEquals(List.of(old),
                reports.query(config.getEntry(), template, reloaded.getParameters(), Locale.ENGLISH).objects());
    }

    @Test
    void rejectsReversedDateRange() {
        LocalDate day = LocalDate.of(2026, 11, 30);
        assertThrows(IllegalArgumentException.class, () -> reports.query("users", reports.template("users", "created"),
                new ReportParameters(null, day, day.minusDays(1)), Locale.ENGLISH));
    }

    private UserEntry created(String name, LocalDateTime at) {
        UserEntry entry = new UserEntry();
        entry.setCn(name);
        entry.setCreated(at);
        return entry;
    }
}
