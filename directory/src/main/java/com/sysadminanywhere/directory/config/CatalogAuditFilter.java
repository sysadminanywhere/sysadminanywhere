package com.sysadminanywhere.directory.config;

import com.sysadminanywhere.directory.controller.CatalogWrite;
import com.sysadminanywhere.directory.service.ChangeJournalService;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.io.IOException;
import java.util.Set;
import java.util.UUID;

@Slf4j
final class CatalogAuditFilter extends OncePerRequestFilter {
    private final ChangeJournalService journal;
    private final ObjectProvider<RequestMappingHandlerMapping> mappings;
    private final String prefix;

    CatalogAuditFilter(ChangeJournalService journal, ObjectProvider<RequestMappingHandlerMapping> mappings, String provider) {
        this.journal = journal;
        this.mappings = mappings;
        this.prefix = "/api/" + provider + "/";
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || !request.getRequestURI().startsWith(request.getContextPath() + prefix)
                || !Set.of("PUT", "POST", "DELETE", "PATCH").contains(request.getMethod())) {
            chain.doFilter(request, response);
            return;
        }
        int status = 500;
        try {
            chain.doFilter(request, response);
            status = response.getStatus();
        } finally {
            try {
                record(request, status, auth.getName());
            } catch (Exception ignored) {
                log.warn("Could not capture catalog write outcome");
            }
        }
    }

    private void record(HttpServletRequest request, int status, String actor) throws Exception {
        Object handler = request.getAttribute(HandlerMapping.BEST_MATCHING_HANDLER_ATTRIBUTE);
        // URL authorization can reject a reader before DispatcherServlet selects a controller.
        if (handler == null && status == 403) {
            var match = mappings.getObject().getHandler(request);
            if (match != null) handler = match.getHandler();
        }
        if (!(handler instanceof HandlerMethod method)) return;
        var write = method.getMethodAnnotation(CatalogWrite.class);
        if (write == null) return;
        String operation = method.getMethod().getName();
        String target = write.parameter().isEmpty() ? (String) request.getAttribute(CatalogWrite.TARGET)
                : request.getParameter(write.parameter());
        if (target == null || target.isBlank()) {
            target = switch (operation) {
                case "changeOpenLdapPassword" -> actor;
                case "saveKerberosPolicy" -> "global";
                default -> write.resource();
            };
        }
        String batch = null;
        if (operation.equals("setDisabled") || operation.equals("changeUserMember")) {
            String id = request.getHeader("X-Catalog-Batch");
            if (id != null && id.length() == 36) {
                try {
                    batch = UUID.fromString(id).toString();
                } catch (IllegalArgumentException ignored) {
                    // A malformed correlation ID must not suppress the individual event.
                }
            }
        }
        String member = null;
        if ("changeUserMember".equals(operation)) {
            member = request.getParameter("login");
            operation = switch (String.valueOf(request.getParameter("add"))) {
                case "true" -> "addUserMember";
                case "false" -> "removeUserMember";
                default -> operation;
            };
        } else if ("setDisabled".equals(operation)) {
            operation = switch (String.valueOf(request.getParameter("disabled"))) {
                case "true" -> "disableUser";
                case "false" -> "enableUser";
                default -> operation;
            };
        }
        journal.recordCatalog(target, write.resource(), operation, actor, status, batch, member);
    }
}
