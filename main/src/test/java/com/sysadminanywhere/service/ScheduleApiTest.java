package com.sysadminanywhere.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import com.sysadminanywhere.config.JacksonConfiguration;
import com.sysadminanywhere.config.ScheduleApiSecurity;
import com.sysadminanywhere.controller.ScheduleController;
import jakarta.servlet.Filter;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.support.StaticMessageSource;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockServletContext;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.test.context.support.TestPropertySourceUtils;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.support.AnnotationConfigWebApplicationContext;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;

import java.nio.file.Path;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class ScheduleApiTest {
    private static final String BASE = "/api/reports/schedules";
    @TempDir Path temp;

    @Configuration
    @EnableWebMvc
    @EnableWebSecurity
    static class Web {}

    @ParameterizedTest
    @EnumSource(value = DirectoryProvider.class, names = {"AD", "FREEIPA", "OPENLDAP"})
    void sessionPermissionsAndLifecycle(DirectoryProvider provider) throws Exception {
        try (var context = new AnnotationConfigWebApplicationContext()) {
            context.setServletContext(new MockServletContext());
            TestPropertySourceUtils.addInlinedPropertiesToEnvironment(context, "app.directory.provider=" + provider);
            context.register(Web.class, ScheduleApiSecurity.class);
            context.refresh();
            var mapper = new JacksonConfiguration().objectMapper();
            var messages = new StaticMessageSource();
            messages.setUseCodeAsDefaultMessage(true);
            var reports = new ReportQueryService(mapper, mock(UsersService.class), null, null, null, null, messages);
            var directory = mock(ReportDirectoryClient.class);
            var service = new ScheduledReportService(mapper, reports, null, new ReportBuilderService(reports),
                    messages, null, directory, "background", temp.resolve("config.json").toString(),
                    temp.resolve("runs.json").toString(), temp.resolve("out").toString());
            service.configureCatalog(provider, new CatalogReports(
                    new DirectoryBrowseService(provider, null, null, null, null), directory, null, "", ""));
            var mvc = MockMvcBuilders.standaloneSetup(new ScheduleController(service))
                    .addFilters(context.getBean("springSecurityFilterChain", Filter.class)).build();
            mvc.perform(get(BASE)).andExpect(status().isUnauthorized());
            for (String actor : List.of("operator", "admin")) {
                var session = new MockHttpSession();
                authenticate(session, actor, "ROLE_ADMIN");
                session.setAttribute("scheduleDirectoryToken", actor);
                var csrf = mapper.readTree(mvc.perform(get(BASE + "/csrf").session(session))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
                String header = csrf.get("header").asText(), token = csrf.get("token").asText();
                String payload = """
                        {"entry":"users","reportId":"catalog","frequency":"DAILY","hour":8,
                         "minute":10,"format":"CSV","enabled":false}
                        """;
                if (provider == DirectoryProvider.AD) {
                    payload = payload.replace("\"reportId\":\"catalog\"", """
                            "reportId":"custom","definition":{"columns":["CN"],"conditions":[],"mode":"ALL","category":"USERS"}
                            """);
                    doReturn(List.of()).when(directory).entries(eq("users"), eq(actor), anyString(), any());
                } else {
                    when(directory.catalog(provider.name().toLowerCase(Locale.ROOT), "users", actor))
                            .thenReturn(new DirectorySearchResult(List.of(), false, false));
                }
                mvc.perform(post(BASE).session(session).contentType("application/json").content(payload))
                        .andExpect(status().isForbidden());
                mvc.perform(post(BASE).session(session).header(header, token).contentType("application/json")
                        .content(payload.replace("8,", "88,"))).andExpect(status().isBadRequest());
                mvc.perform(post(BASE).session(session).header(header, token).contentType("application/json")
                        .content(payload.replaceFirst("\\{", "{\"id\":\"outside\","))).andExpect(status().isBadRequest());
                if (provider != DirectoryProvider.AD) {
                    mvc.perform(post(BASE).session(session).header(header, token).contentType("application/json")
                            .content(payload.replace("CSV", "PDF"))).andExpect(status().isBadRequest());
                }
                String url = mvc.perform(post(BASE).session(session).header(header, token)
                                .contentType("application/json").content(payload))
                        .andExpect(status().isCreated()).andReturn().getResponse().getHeader("Location");
                assertNotNull(url);
                mvc.perform(get(url).session(session)).andExpect(status().isOk());
                mvc.perform(put(url).session(session).header(header, token).contentType("application/json")
                        .content(payload.replace("DAILY", "WEEKLY"))).andExpect(status().isOk());
                assertEquals("WEEKLY", service.list().getFirst().getFrequency());
                session.removeAttribute("scheduleDirectoryToken");
                mvc.perform(post(url + "/runs").session(session).header(header, token))
                        .andExpect(status().isUnauthorized());
                session.setAttribute("scheduleDirectoryToken", actor);
                var run = mapper.readTree(mvc.perform(post(url + "/runs").session(session).header(header, token))
                        .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
                assertEquals("COMPLETED", run.get("status").asText(), service.runs().getFirst().getError());
                assertFalse(run.has("filePath"));
                if (provider == DirectoryProvider.AD) verify(directory).entries(eq("users"), eq(actor), anyString(), any());
                else verify(directory).catalog(provider.name().toLowerCase(Locale.ROOT), "users", actor);
                String file = BASE + "/files/" + run.get("file").asText();
                mvc.perform(get(file).session(session)).andExpect(status().isOk());
                mvc.perform(get(BASE + "/runs").session(session)).andExpect(status().isOk());
                authenticate(session, "reader", "ROLE_READER");
                for (String path : List.of(BASE, url, file, BASE + "/runs", BASE + "/csrf"))
                    mvc.perform(get(path).session(session)).andExpect(status().isForbidden());
                for (var request : List.of(post(BASE), put(url), delete(url), post(url + "/runs")))
                    mvc.perform(request.session(session).header(header, token).contentType("application/json")
                            .content(payload)).andExpect(status().isForbidden());
                assertEquals(1, service.list().size());
                authenticate(session, actor, "ROLE_ADMIN");
                mvc.perform(delete(url).session(session).header(header, token)).andExpect(status().isNoContent());
                mvc.perform(get(url).session(session)).andExpect(status().isNotFound());
                mvc.perform(put(url).session(session).header(header, token).contentType("application/json")
                        .content(payload)).andExpect(status().isNotFound());
                assertTrue(service.list().isEmpty());
            }
        }
    }

    private static void authenticate(MockHttpSession session, String actor, String role) {
        session.setAttribute("SPRING_SECURITY_CONTEXT",
                new SecurityContextImpl(new TestingAuthenticationToken(actor, null, role)));
    }
}
