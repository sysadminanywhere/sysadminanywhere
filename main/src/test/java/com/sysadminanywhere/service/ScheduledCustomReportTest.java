package com.sysadminanywhere.service;

import com.sysadminanywhere.config.JacksonConfiguration;
import com.sysadminanywhere.config.RestClientConfig;
import com.sysadminanywhere.common.directory.model.UserEntry;
import com.sysadminanywhere.model.ScheduledReportConfig;
import com.sysadminanywhere.service.ReportBuilderService.Category;
import com.sysadminanywhere.service.ReportBuilderService.Column;
import com.sysadminanywhere.service.ReportBuilderService.Condition;
import com.sysadminanywhere.service.ReportBuilderService.MatchMode;
import com.sysadminanywhere.service.ReportBuilderService.Operator;
import com.sysadminanywhere.service.ReportPresetService.Definition;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.queryParam;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ScheduledCustomReportTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void runsTheSavedCustomReportWithTheReadTokenAndWritesADownloadableCsv() throws Exception {
        UsersService users = mock(UsersService.class);
        UserEntry alex = user("Alex", "Engineering");
        UserEntry jamie = user("Jamie", "Sales");
        ReportDirectoryClient directory = mock(ReportDirectoryClient.class);
        doReturn(List.of(alex, jamie))
                .when(directory).entries("users", "test-read-token", "", new String[]{"cn", "department"});
        when(users.getAllOrThrow("", "cn", "department")).thenReturn(List.of(user("Sam", "Engineering")));

        var service = service(users, directory, "test-read-token");
        var config = service.save(config());
        Instant due = LocalDateTime.of(2026, 12, 1, 8, 0).atZone(ZoneId.systemDefault()).toInstant();
        service.runDueReportsAt(due.minusMillis(1));
        assertTrue(service.runs().isEmpty());
        service.runDueReportsAt(due.plusSeconds(15));
        service.runDueReportsAt(due.plusSeconds(30));
        service.runDueReportsAt(due.plusSeconds(45));

        var runs = service.runs();
        assertEquals(1, runs.size());
        var automatic = runs.getFirst();
        assertEquals("COMPLETED", automatic.getStatus(), automatic.getError());
        assertEquals("\"Name\"\n\"Alex\"\n", Files.readString(service.findRunFile(automatic).orElseThrow()));
        assertEquals(config.getDefinition(), service.list().getFirst().getDefinition());

        var manual = service.runNow(config.getId());
        assertEquals("COMPLETED", manual.getStatus(), manual.getError());
        assertEquals("\"Name\"\n\"Sam\"\n", Files.readString(service.findRunFile(manual).orElseThrow()));
    }

    @Test
    void reportsMissingAutomaticCredentialsAndRejectsAnUnsupportedFormat() {
        var service = service(mock(UsersService.class), "");
        var config = service.save(config());
        service.runDueReportsAt(LocalDateTime.of(2026, 12, 1, 8, 0).atZone(ZoneId.systemDefault()).toInstant());

        var run = service.runs().getFirst();
        assertEquals("FAILED", run.getStatus());
        assertTrue(run.getError().contains("REPORTS_DIRECTORY_API_TOKEN"));
        assertTrue(service.findRunFile(run).isEmpty());

        config.setFormat("PDF");
        assertThrows(IllegalArgumentException.class, () -> service.save(config));
    }

    @Test
    void sendsExplicitAuthorizationToTheUsersListWithoutAVaadinSession() {
        var config = new RestClientConfig();
        var builder = RestClient.builder().baseUrl("http://directory").requestInterceptor(config.jwtInterceptor());
        var server = MockRestServiceServer.bindTo(builder).build();
        var directory = new ReportDirectoryClient(builder.build());

        server.expect(requestTo(startsWith("http://directory/api/users/list?")))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-read-token"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertTrue(directory.users("test-read-token", "", new String[]{"cn"}).isEmpty());
        server.verify();
    }

    @Test
    void weeklyReportsUseTheScheduleDayAndZoneEvenWhenTheUtcDayDiffers() {
        var service = service(mock(UsersService.class), "");
        var config = config();
        config.setFrequency("WEEKLY");
        config.setDayOfWeek(DayOfWeek.FRIDAY);
        config.setTimeZone("Pacific/Kiritimati");
        service.save(config);

        service.runDueReportsAt(Instant.parse("2026-12-03T08:00:00Z"));
        assertTrue(service.runs().isEmpty());

        service.runDueReportsAt(Instant.parse("2026-12-03T18:00:00Z"));
        assertEquals(1, service.runs().size());

        config.setTimeZone("Not/AZone");
        assertThrows(IllegalArgumentException.class, () -> service.save(config));
    }

    @Test
    void oldWeeklySchedulesDefaultToMondayAndServerZone() {
        var service = service(mock(UsersService.class), "");
        var config = config();
        config.setFrequency("WEEKLY");
        service.save(config);
        var zone = ZoneId.systemDefault();

        service.runDueReportsAt(LocalDateTime.of(2026, 12, 1, 8, 0).atZone(zone).toInstant());
        assertTrue(service.runs().isEmpty());

        service.runDueReportsAt(LocalDateTime.of(2026, 11, 30, 8, 0).atZone(zone).toInstant());
        assertEquals(1, service.runs().size());
    }

    @Test
    void movesAClockGapForwardAndUsesOnlyTheEarlierOccurrenceOfAnOverlap() {
        var service = service(mock(UsersService.class), "");
        var gap = config();
        gap.setTimeZone("America/New_York");
        gap.setHour(2);
        gap.setMinute(30);
        service.save(gap);

        service.runDueReportsAt(Instant.parse("2026-03-08T07:00:00Z"));
        assertTrue(service.runs().isEmpty());
        service.runDueReportsAt(Instant.parse("2026-03-08T07:30:00Z"));
        assertEquals(1, service.runs().size());

        var overlap = config();
        overlap.setTimeZone("America/New_York");
        overlap.setHour(1);
        overlap.setMinute(30);
        service.save(overlap);
        service.runDueReportsAt(Instant.parse("2026-11-01T05:30:00Z"));
        service.runDueReportsAt(Instant.parse("2026-11-01T06:30:00Z"));
        assertEquals(2, service.runs().size());
    }

    @Test
    void standardPasswordExpirationReportReadsPolicyAndUsersWithTheSameToken() throws Exception {
        var builder = RestClient.builder().baseUrl("http://directory");
        var server = MockRestServiceServer.bindTo(builder).build();
        var directory = new ReportDirectoryClient(builder.build());
        var service = service(mock(UsersService.class), directory, "test-read-token");
        var config = config();
        config.setDefinition(null);
        config.setReportId("passwordexpiration");
        service.save(config);

        server.expect(requestTo("http://directory/api/ldap/rootdse"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-read-token"))
                .andRespond(withSuccess("""
                        {"attributes":{"rootDomainNamingContext":"DC=example,DC=com"}}
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo("http://directory/api/ldap/search"))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-read-token"))
                .andExpect(jsonPath("$.distinguishedName")
                        .value("DC=example,DC=com"))
                .andExpect(jsonPath("$.searchScope").value(0))
                .andExpect(jsonPath("$.attributes[0]").value("maxPwdAge"))
                .andRespond(withSuccess("""
                        [{"attributes":{"maxPwdAge":"-36288000000000"}}]
                        """, MediaType.APPLICATION_JSON));
        server.expect(requestTo(startsWith("http://directory/api/users/list?")))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-read-token"))
                .andExpect(queryParam("filters",
                        containsString("pwdLastSet%3C%3D")))
                .andRespond(withSuccess("""
                        [{"cn":"Alex","description":"Example","objectGUID":"33cfc80e-1d3d-41c1-8a48-7253ddb696d5"}]
                        """, MediaType.APPLICATION_JSON));

        service.runDueReportsAt(LocalDateTime.of(2026, 12, 1, 8, 0).atZone(ZoneId.systemDefault()).toInstant());

        var run = service.runs().getFirst();
        assertEquals("COMPLETED", run.getStatus(), run.getError());
        assertTrue(Files.readString(service.findRunFile(run).orElseThrow()).contains("\"Alex\",\"Example\""));
        assertTrue(service.hasSnapshot(run));
        server.verify();
    }

    @Test
    void schedulesAReportForGroupsAndWritesItsSelectedFields() throws Exception {
        var builder = RestClient.builder().baseUrl("http://directory");
        var server = MockRestServiceServer.bindTo(builder).build();
        var directory = new ReportDirectoryClient(builder.build());
        var service = service(mock(UsersService.class), directory, "test-read-token");
        var config = config();
        config.setEntry("groups");
        config.setDefinition(new Definition(Set.of(Column.CN, Column.MANAGED_BY), List.of(), MatchMode.ALL, null, Category.GROUPS));
        service.save(config);
        server.expect(requestTo(startsWith("http://directory/api/groups/list?")))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-read-token"))
                .andRespond(withSuccess("""
                        [{"cn":"Engineering","managedBy":"CN=Manager"}]
                        """, MediaType.APPLICATION_JSON));

        service.runDueReportsAt(LocalDateTime.of(2026, 12, 1, 8, 0).atZone(ZoneId.systemDefault()).toInstant());

        var run = service.runs().getFirst();
        assertEquals("COMPLETED", run.getStatus(), run.getError());
        assertTrue(Files.readString(service.findRunFile(run).orElseThrow()).contains("\"Engineering\",\"CN=Manager\""));
        server.verify();
    }

    @Test
    void usesReadTokenForEveryOtherDirectoryCategory() {
        var builder = RestClient.builder().baseUrl("http://directory");
        var server = MockRestServiceServer.bindTo(builder).build();
        var directory = new ReportDirectoryClient(builder.build());

        for (String category : List.of("computers", "groups", "printers", "contacts")) {
            server.expect(requestTo(startsWith("http://directory/api/" + category + "/list?")))
                    .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer test-read-token"))
                    .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));
        }

        for (String category : List.of("computers", "groups", "printers", "contacts")) {
            assertTrue(directory.entries(category, "test-read-token", "", new String[]{"cn"}).isEmpty());
        }
        server.verify();
    }

    @org.junit.jupiter.api.Test
    void adSchedulesCannotRunUnderAnotherDirectory() {
        for (var provider : List.of(com.sysadminanywhere.common.directory.DirectoryProvider.OPENLDAP,
                com.sysadminanywhere.common.directory.DirectoryProvider.FREEIPA)) {
            var service = service(mock(UsersService.class), "");
            org.springframework.test.util.ReflectionTestUtils.setField(service, "provider", provider);
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> service.runNow("existing"));
            org.junit.jupiter.api.Assertions.assertThrows(IllegalStateException.class, () -> service.save(null));
            service.runDueReportsAt(java.time.Instant.now());
            org.junit.jupiter.api.Assertions.assertTrue(service.runs().isEmpty());
        }
    }

    private ScheduledReportService service(UsersService users, String token) {
        return service(users, null, token);
    }

    private ScheduledReportService service(UsersService users, ReportDirectoryClient directory, String token) {
        var mapper = new JacksonConfiguration().objectMapper();
        var messages = new StaticMessageSource();
        messages.setUseCodeAsDefaultMessage(true);
        messages.addMessage("reports.columns.cn", Locale.ENGLISH, "Name");
        var reports = new ReportQueryService(mapper, users, null, null, null, null, messages);
        return new ScheduledReportService(mapper, reports, null, new ReportBuilderService(reports), messages, null,
                directory, token, temporaryDirectory.resolve("config.json").toString(),
                temporaryDirectory.resolve("runs.json").toString(), temporaryDirectory.resolve("output").toString());
    }

    private ScheduledReportConfig config() {
        var config = new ScheduledReportConfig(null, true, "users", ScheduledReportConfig.CUSTOM_REPORT_ID,
                "DAILY", 8, 0, "CSV", "");
        config.setDefinition(new Definition(Set.of(Column.CN),
                List.of(new Condition(Column.DEPARTMENT, Operator.EQUALS, "Engineering")), MatchMode.ALL, null, Category.USERS));
        return config;
    }

    private UserEntry user(String name, String department) {
        UserEntry user = new UserEntry();
        user.setCn(name);
        user.setDepartment(department);
        return user;
    }
}
