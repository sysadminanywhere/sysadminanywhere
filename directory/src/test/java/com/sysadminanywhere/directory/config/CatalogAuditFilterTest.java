package com.sysadminanywhere.directory.config;

import com.sysadminanywhere.directory.controller.CatalogWrite;
import com.sysadminanywhere.directory.controller.FreeIpaController;
import com.sysadminanywhere.directory.controller.LdapCatalogController;
import com.sysadminanywhere.directory.service.ChangeJournalService;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CatalogAuditFilterTest {
    @Test
    void allWritesDeclareTheirAuditTarget() {
        for (var controller : List.of(FreeIpaController.class, LdapCatalogController.class)) {
            for (var method : controller.getDeclaredMethods()) {
                var route = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
                if (route == null) continue;
                boolean write = !method.getName().equals("testHbac")
                        && Arrays.stream(route.method()).anyMatch(verb -> verb != RequestMethod.GET);
                var audit = method.getAnnotation(CatalogWrite.class);
                assertEquals(write, audit != null, method.getName());
                if (audit != null && !audit.parameter().isEmpty()) {
                    assertTrue(Arrays.stream(method.getParameters())
                            .anyMatch(param -> param.getName().equals(audit.parameter())), method.getName());
                }
            }
        }
    }

    @Test
    void failedPasswordWriteRecordsOnlyIdentifierAndOutcome() throws Exception {
        var journal = mock(ChangeJournalService.class);
        var filter = new CatalogAuditFilter(journal, null, "freeipa");
        var request = new MockHttpServletRequest("PUT", "/api/freeipa/users/password");
        var method = Arrays.stream(FreeIpaController.class.getDeclaredMethods())
                .filter(m -> m.getName().equals("resetPassword")).findFirst().orElseThrow();
        request.setAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE,
                new HandlerMethod(mock(FreeIpaController.class), method));
        request.setParameter("name", "target");
        request.setParameter("password", "sensitive");
        request.setContent("sensitive".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        SecurityContextHolder.getContext().setAuthentication(new TestingAuthenticationToken("reader", null, "ROLE_READER"));
        try {
            var response = new MockHttpServletResponse();
            filter.doFilter(request, response, (req, res) -> response.sendError(403));
            verify(journal).recordCatalog("target", "users", "resetPassword", "reader", 403, null, null);
            verifyNoMoreInteractions(journal);
        } finally {
            SecurityContextHolder.clearContext();
        }
    }
}
