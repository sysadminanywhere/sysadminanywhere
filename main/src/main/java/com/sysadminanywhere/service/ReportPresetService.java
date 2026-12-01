package com.sysadminanywhere.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.service.ReportBuilderService.Category;
import com.sysadminanywhere.service.ReportBuilderService.Column;
import com.sysadminanywhere.service.ReportBuilderService.Condition;
import com.sysadminanywhere.service.ReportBuilderService.MatchMode;
import com.vaadin.flow.spring.security.AuthenticationContext;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class ReportPresetService {
    public static final int MAX_NAME_LENGTH = 120;

    private final JdbcClient jdbc;
    private final ObjectMapper mapper;
    private final AuthenticationContext authentication;

    public record Definition(Set<Column> columns, List<Condition> conditions, MatchMode mode, Column groupBy, Category category) {
        public Definition {
            category = category == null ? Category.USERS : category;
            columns = Set.copyOf(columns);
            conditions = List.copyOf(conditions);
            Objects.requireNonNull(mode);
            if (groupBy == null ? columns.isEmpty() : !groupBy.isText()) {
                throw new IllegalArgumentException("Invalid report output");
            }
            List<Column> available = category.columns();
            if (!available.containsAll(columns) || (groupBy != null && !available.contains(groupBy))
                    || conditions.stream().anyMatch(condition -> !available.contains(condition.column()))) {
                throw new IllegalArgumentException("Invalid report column");
            }
        }
    }

    public List<String> names() {
        return forOwner("SELECT name FROM user_report_presets WHERE owner = :owner ORDER BY name")
                .query(String.class).list();
    }

    public Optional<Definition> load(String name) {
        return forOwner("SELECT definition FROM user_report_presets WHERE owner = :owner AND name = :name")
                .param("name", checkedName(name))
                .query(String.class).optional().map(this::readDefinition);
    }

    public boolean create(String name, Definition definition) {
        return forOwner("""
                INSERT INTO user_report_presets (owner, name, definition) VALUES (:owner, :name, :definition)
                ON CONFLICT (owner, name) DO NOTHING
                """).param("name", checkedName(name)).param("definition", writeDefinition(definition))
                .update() == 1;
    }

    public boolean update(String name, Definition definition) {
        return forOwner("UPDATE user_report_presets SET definition = :definition WHERE owner = :owner AND name = :name")
                .param("name", checkedName(name)).param("definition", writeDefinition(definition))
                .update() == 1;
    }

    public boolean delete(String name) {
        return forOwner("DELETE FROM user_report_presets WHERE owner = :owner AND name = :name")
                .param("name", checkedName(name)).update() == 1;
    }

    private JdbcClient.StatementSpec forOwner(String sql) {
        String currentOwner = owner();
        return jdbc.sql(sql).param("owner", currentOwner);
    }

    private String checkedName(String name) {
        String trimmed = name.strip();
        if (trimmed.isEmpty() || trimmed.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException("Invalid report preset name");
        }
        return trimmed;
    }

    private String owner() {
        if (!authentication.isAuthenticated()) throw new AccessDeniedException("Authentication required");
        Object principal = authentication.getAuthenticatedUser(Object.class).orElseThrow(
                () -> new AccessDeniedException("Authenticated principal required"));
        if (principal instanceof OidcUser oidc) {
            return "oidc:" + oidc.getIssuer() + ":" + oidc.getSubject();
        }
        return authentication.getPrincipalName().map(name -> "local:" + name)
                .orElseThrow(() -> new AccessDeniedException("Authenticated principal name required"));
    }

    private String writeDefinition(Definition definition) {
        try {
            return mapper.writeValueAsString(definition);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to serialize report preset", exception);
        }
    }

    private Definition readDefinition(String json) {
        try {
            return mapper.readValue(json, Definition.class);
        } catch (JsonProcessingException exception) {
            throw new IllegalStateException("Unable to read report preset", exception);
        }
    }
}
