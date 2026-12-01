package com.sysadminanywhere.service;

import com.sysadminanywhere.config.JacksonConfiguration;
import com.sysadminanywhere.service.ReportBuilderService.Category;
import com.sysadminanywhere.service.ReportBuilderService.Column;
import com.sysadminanywhere.service.ReportBuilderService.Condition;
import com.sysadminanywhere.service.ReportBuilderService.MatchMode;
import com.sysadminanywhere.service.ReportBuilderService.Operator;
import com.sysadminanywhere.service.ReportPresetService.Definition;
import com.vaadin.flow.spring.security.AuthenticationContext;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

class ReportPresetServiceTest {
    @Test
    void roundTripsAReportDefinitionWithMixedConditions() throws Exception {
        var mapper = new JacksonConfiguration().objectMapper();
        var definition = new Definition(Set.of(Column.CN, Column.EMAIL), List.of(
                new Condition(Column.CN, Operator.CONTAINS, "Alex"),
                new Condition(Column.EMAIL, Operator.EMPTY, null),
                new Condition(Column.CREATED, Operator.AFTER, null, LocalDate.of(2026, 12, 1))),
                MatchMode.ANY, Column.DEPARTMENT, Category.USERS);

        assertEquals(definition, mapper.readValue(mapper.writeValueAsString(definition), Definition.class));
    }

    @Test
    void loadsOldUserPresetsAndSchedulesWithoutACategory() throws Exception {
        var mapper = new JacksonConfiguration().objectMapper();
        String definition = """
                {"columns":["CN"],"conditions":[],"mode":"ALL","groupBy":null}
                """;
        assertEquals(Category.USERS, mapper.readValue(definition, Definition.class).category());

        String schedule = """
                {"entry":"users","reportId":"custom","definition":%s}
                """.formatted(definition);
        var stored = mapper.readValue(schedule, com.sysadminanywhere.model.ScheduledReportConfig.class);
        assertEquals(Category.USERS, stored.getDefinition().category());

        var printers = new Definition(Set.of(Column.DRIVER), List.of(), MatchMode.ALL, null, Category.PRINTERS);
        assertEquals(printers, mapper.readValue(mapper.writeValueAsString(printers), Definition.class));
    }

    @Test
    void deniesUnauthenticatedAccessBeforeExecutingSql() {
        var jdbc = mock(JdbcClient.class);
        var service = new ReportPresetService(jdbc, new JacksonConfiguration().objectMapper(),
                mock(AuthenticationContext.class));

        assertThrows(AccessDeniedException.class, service::names);
        verifyNoInteractions(jdbc);
    }
}
