package com.sysadminanywhere.service;

import com.sysadminanywhere.common.directory.model.ComputerEntry;
import com.sysadminanywhere.common.directory.model.UserEntry;
import com.sysadminanywhere.service.ReportBuilderService.Category;
import com.sysadminanywhere.service.ReportBuilderService.Column;
import com.sysadminanywhere.service.ReportBuilderService.Condition;
import com.sysadminanywhere.service.ReportBuilderService.MatchMode;
import com.sysadminanywhere.service.ReportBuilderService.Operator;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ReportBuilderServiceTest {
    private final UsersService users = mock(UsersService.class);
    private final ReportBuilderService builder = new ReportBuilderService(new ReportQueryService(null, users, null, null, null, null, null));

    @Test
    void filtersOnAnUnselectedFieldAndPreservesDuplicateRows() {
        when(users.getAllOrThrow("", "cn", "department")).thenReturn(List.of(
                user("Alex", " Engineering "), user("Alex", "engineering"), user("Jamie", "Sales")));

        var result = builder.build(Category.USERS, Set.of(Column.CN), List.of(new Condition(Column.DEPARTMENT, Operator.EQUALS, "ENGINEERING")), MatchMode.ALL, null);

        assertEquals(List.of("reports.columns.cn"), result.headerKeys());
        assertEquals(List.of(List.of("Alex"), List.of("Alex")), result.rows());
        assertEquals(2, result.matchedObjects());
    }

    @Test
    void groupsMatchingUsersAndKeepsAnUnspecifiedGroup() {
        when(users.getAllOrThrow("", "cn", "department")).thenReturn(List.of(
                user("Alex", "Sales"), user("Avery", "sales"), user("Aria", null), user("Jamie", "Engineering")));

        var result = builder.build(Category.USERS, Set.of(), List.of(new Condition(Column.CN, Operator.CONTAINS, "a")), MatchMode.ALL, Column.DEPARTMENT);

        assertEquals(List.of("organization.department", "report_builder.users_count"), result.headerKeys());
        assertEquals(List.of(List.of("", "1"), List.of("Engineering", "1"), List.of("Sales", "2")), result.rows());
        assertEquals(4, result.matchedObjects());
    }

    @Test
    void requiresAnOutputColumnOrAGroupAndRejectsAnEmptySearchTerm() {
        assertThrows(IllegalArgumentException.class, () -> builder.build(Category.USERS, Set.of(), List.of(), MatchMode.ALL, null));
        assertThrows(IllegalArgumentException.class,
                () -> new Condition(Column.CN, Operator.CONTAINS, " "));
    }

    @Test
    void combinesConditionsBeforeGroupingAndMatchesUsersOnlyOnce() {
        UserEntry engineeringWithoutEmail = user("Alex", "Engineering");
        UserEntry engineeringWithEmail = user("Jamie", "Engineering");
        engineeringWithEmail.setEmailAddress("jamie@example.com");
        UserEntry salesWithoutEmail = user("Morgan", "Sales");

        when(users.getAllOrThrow("", "mail", "department")).thenReturn(List.of(
                engineeringWithoutEmail, engineeringWithEmail, salesWithoutEmail));
        List<Condition> conditions = List.of(
                new Condition(Column.DEPARTMENT, Operator.EQUALS, "Engineering"),
                new Condition(Column.EMAIL, Operator.EMPTY, null));

        var all = builder.build(Category.USERS, Set.of(), conditions, MatchMode.ALL, Column.DEPARTMENT);
        var any = builder.build(Category.USERS, Set.of(), conditions, MatchMode.ANY, Column.DEPARTMENT);

        assertEquals(List.of(List.of("Engineering", "1")), all.rows());
        assertEquals(1, all.matchedObjects());
        assertEquals(List.of(List.of("Engineering", "2"), List.of("Sales", "1")), any.rows());
        assertEquals(3, any.matchedObjects());
    }

    @Test
    void matchesEveryUserWhenThereAreNoConditionsEvenInAnyMode() {
        when(users.getAllOrThrow("", "cn")).thenReturn(List.of(user("Alex", "Engineering")));

        assertEquals(List.of(List.of("Alex")), builder.build(Category.USERS, Set.of(Column.CN), List.of(), MatchMode.ANY, null).rows());
    }

    @Test
    void comparesWholeCalendarDaysAndIgnoresMissingDatesForDateComparisons() {
        LocalDate day = LocalDate.of(2026, 11, 30);
        UserEntry before = user("Before", "Engineering");
        before.setLastLogon(day.minusDays(1).atTime(LocalTime.MAX));
        UserEntry start = user("Start", "Engineering");
        start.setLastLogon(day.atStartOfDay());
        UserEntry end = user("End", "Sales");
        end.setLastLogon(day.atTime(LocalTime.MAX));
        UserEntry after = user("After", "Sales");
        after.setLastLogon(day.plusDays(1).atStartOfDay());
        UserEntry unknown = user("Unknown", "Engineering");
        when(users.getAllOrThrow("", "cn", "lastlogon")).thenReturn(List.of(before, start, end, after, unknown));

        assertEquals(List.of(List.of("Before")), byLastLogon(Operator.BEFORE, day));
        assertEquals(List.of(List.of("Start"), List.of("End")), byLastLogon(Operator.ON, day));
        assertEquals(List.of(List.of("After")), byLastLogon(Operator.AFTER, day));
        assertEquals(List.of(List.of("Unknown")), byLastLogon(Operator.EMPTY, null));
    }

    @Test
    void combinesCreationDateWithATextConditionAndGrouping() {
        LocalDate day = LocalDate.of(2026, 11, 30);
        UserEntry alex = user("Alex", "Engineering");
        alex.setCreated(day.atTime(22, 30));
        UserEntry avery = user("Avery", "Sales");
        avery.setCreated(day.atStartOfDay());
        UserEntry patrick = user("Patrick", "Sales");
        patrick.setCreated(day.plusDays(1).atStartOfDay());
        when(users.getAllOrThrow("", "cn", "department", "whencreated")).thenReturn(List.of(alex, avery, patrick));

        var result = builder.build(Category.USERS, Set.of(), List.of(
                new Condition(Column.CREATED, Operator.ON, null, day),
                new Condition(Column.CN, Operator.CONTAINS, "Alex")), MatchMode.ALL, Column.DEPARTMENT);

        assertEquals(List.of(List.of("Engineering", "1")), result.rows());
        assertThrows(IllegalArgumentException.class, () -> new Condition(Column.CREATED, Operator.CONTAINS, "2026"));
        assertThrows(IllegalArgumentException.class, () -> new Condition(Column.CN, Operator.BEFORE, null, day));
        assertThrows(IllegalArgumentException.class, () -> new Condition(Column.CREATED, Operator.ON, null));
    }

    @Test
    void groupsComputersByOperatingSystemAndRejectsUserOnlyColumns() {
        var computers = mock(ComputersService.class);
        var engine = new ReportBuilderService(new ReportQueryService(null, null, computers, null, null, null, null));
        ComputerEntry match = new ComputerEntry();
        match.setOperatingSystem("Windows Server");
        match.setCreated(LocalDate.of(2026, 12, 1).atStartOfDay());
        ComputerEntry older = new ComputerEntry();
        older.setOperatingSystem("Windows Server");
        older.setCreated(LocalDate.of(2026, 11, 30).atStartOfDay());
        when(computers.getAllOrThrow("", "whencreated", "operatingsystem")).thenReturn(List.of(match, older));

        var result = engine.build(Category.COMPUTERS, Set.of(), List.of(
                new Condition(Column.CREATED, Operator.ON, null, LocalDate.of(2026, 12, 1))),
                MatchMode.ALL, Column.OPERATING_SYSTEM);

        assertEquals(List.of("reports.columns.operating_system", "report_builder.objects_count"), result.headerKeys());
        assertEquals(List.of(List.of("Windows Server", "1")), result.rows());
        assertThrows(IllegalArgumentException.class,
                () -> engine.build(Category.COMPUTERS, Set.of(Column.EMAIL), List.of(), MatchMode.ALL, null));
    }

    private List<List<String>> byLastLogon(Operator operator, LocalDate day) {
        return builder.build(Category.USERS, Set.of(Column.CN), List.of(new Condition(Column.LAST_LOGON, operator, null, day)),
                MatchMode.ALL, null).rows();
    }

    private UserEntry user(String name, String department) {
        UserEntry entry = new UserEntry();
        entry.setCn(name);
        entry.setDepartment(department);
        return entry;
    }
}
