package com.sysadminanywhere.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.service.EntraGraphService.EditableEntry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.ConcurrentModificationException;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

class EntraEditTest {
    private static final UUID ID = UUID.fromString("00000000-0000-4000-8000-000000000001");
    private static final String USER = """
            {"id":"%s","onPremisesSyncEnabled":null,"displayName":"Alex","givenName":"Alex",
             "surname":"Smith","userType":"Member"}
            """.formatted(ID);
    private static final String GROUP = """
            {"id":"%s","onPremisesSyncEnabled":false,"displayName":"Team","description":"old",
             "groupTypes":[],"mailEnabled":false,"securityEnabled":true,"isAssignableToRole":false}
            """.formatted(ID);
    private final RestClient.Builder builder = RestClient.builder();
    private final MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
    private final RestClient graph = builder.build();
    private final ObjectMapper json = new ObjectMapper();

    @AfterEach
    void clear() {
        SecurityContextHolder.clearContext();
        server.verify();
    }

    @Test
    void editingRequiresAdminAndAnExplicitSwitchForEachType() {
        var users = new EntraGraphService(null, json, true, false);
        var groups = new EntraGraphService(null, json, false, true);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "test", null, AuthorityUtils.createAuthorityList("ROLE_READER")));
        assertThrows(AccessDeniedException.class, () -> users.editable(false, ID));
        assertThrows(AccessDeniedException.class, () -> groups.update(new EditableEntry(true, ID, Map.of()), Map.of()));
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "test", null, AuthorityUtils.createAuthorityList("ROLE_ADMIN")));
        assertTrue(users.canEdit(false));
        assertFalse(users.canEdit(true));
        assertTrue(groups.canEdit(true));
        assertFalse(groups.canEdit(false));
    }

    @Test
    void sendsOnlyChangedUserFields() {
        server.expect(method(HttpMethod.GET)).andRespond(withSuccess().body(USER));
        server.expect(method(HttpMethod.PATCH)).andExpect(requestTo("https://graph.microsoft.com/v1.0/users/" + ID))
                .andExpect(header("Authorization", "Bearer token"))
                .andExpect(content().string("{\"surname\":\"Jones\"}")).andRespond(withNoContent());
        var original = new EditableEntry(false, ID, Map.of("displayName", "Alex", "givenName", "Alex", "surname", "Smith"));
        EntraGraphService.saveChanges(graph, json, "token", original, Map.of("displayName", "Alex", "surname", "Jones"));
    }

    @Test
    void neverRetriesFailedGroupWrite() {
        server.expect(method(HttpMethod.GET)).andRespond(withSuccess().body(GROUP));
        server.expect(method(HttpMethod.PATCH)).andExpect(requestTo("https://graph.microsoft.com/v1.0/groups/" + ID))
                .andExpect(content().string("{\"description\":\"new\"}"))
                .andRespond(withStatus(HttpStatus.TOO_MANY_REQUESTS));
        var original = new EditableEntry(true, ID, Map.of("displayName", "Team", "description", "old"));
        assertThrows(HttpClientErrorException.TooManyRequests.class,
                () -> EntraGraphService.saveChanges(graph, json, "token", original, Map.of("description", "new")));
    }

    @Test
    void refusesSyncedGuestDynamicAndRoleAssignableObjects() {
        server.expect(method(HttpMethod.GET)).andRespond(withSuccess().body(USER.replace("null", "true")));
        server.expect(method(HttpMethod.GET)).andRespond(withSuccess().body(USER.replace("Member", "Guest")));
        server.expect(method(HttpMethod.GET)).andRespond(withSuccess().body(GROUP.replace("[]", "[\"DynamicMembership\"]")));
        server.expect(method(HttpMethod.GET)).andRespond(withSuccess().body(GROUP.replace("Role\":false", "Role\":true")));
        for (boolean group : new boolean[]{false, false, true, true}) {
            assertThrows(AccessDeniedException.class, () -> EntraGraphService.loadEditable(graph, json, "token", group, ID));
        }
    }

    @Test
    void rejectsUnlistedAttributesAndStaleProfileBeforePatch() {
        var original = new EditableEntry(true, ID, Map.of("displayName", "Team", "description", "older"));
        assertThrows(IllegalArgumentException.class, () -> EntraGraphService.saveChanges(graph, json, "token",
                original, Map.of("mail", "other@example.test")));
        server.expect(method(HttpMethod.GET)).andRespond(withSuccess().body(GROUP));
        assertThrows(ConcurrentModificationException.class, () -> EntraGraphService.saveChanges(graph, json, "token",
                original, Map.of("description", "new")));
    }
}
