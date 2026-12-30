package com.sysadminanywhere.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.config.EntraSecurityConfiguration;
import com.sysadminanywhere.security.UiAuthorization;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.security.access.AccessDeniedException;
import com.vaadin.flow.server.VaadinServletRequest;
import com.vaadin.flow.server.VaadinServletResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpHeaders;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.client.OAuth2AuthorizeRequest;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizedClientManager;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.Map;
import java.util.LinkedHashMap;

@Service
@ConditionalOnProperty(name = "app.directory.provider", havingValue = "ENTRA_ID")
public class EntraGraphService {
    private static final String HOST = "graph.microsoft.com";
    private static final String ROOT = "https://" + HOST + "/v1.0";
    private static final long MAX_RETRY_WAIT_SECONDS = 2;
    private final DefaultOAuth2AuthorizedClientManager clients;
    private final ObjectMapper json;
    private final RestClient graph;

    private final boolean editUsers;
    private final boolean editGroups;

    public EntraGraphService(DefaultOAuth2AuthorizedClientManager clients, ObjectMapper json,
                             @Value("${app.directory.entra.edit-users:false}") boolean editUsers,
                             @Value("${app.directory.entra.edit-groups:false}") boolean editGroups) {
        this.editUsers = editUsers;
        this.editGroups = editGroups;
        this.clients = clients;
        this.json = json;
        var requests = new JdkClientHttpRequestFactory(HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build());
        requests.setReadTimeout(Duration.ofSeconds(15));
        graph = RestClient.builder().requestFactory(requests).build();
    }

    public Page search(boolean groups, String search, URI next) {
        String path = groups ? "/groups" : "/users";
        if (next != null) return read(path, next);

        var uri = UriComponentsBuilder.fromUriString(ROOT + path)
                .queryParam("$select", groups ? "id,displayName,description" : "id,displayName,userPrincipalName")
                .queryParam("$top", 100);
        String term = search.strip().replace("'", "''");
        if (term.isEmpty()) return read(path, uri.build().toUri());

        String filter = "startswith(displayName,'" + term + "')";
        if (!groups) filter += " or startswith(userPrincipalName,'" + term + "')";
        return read(path, uri.queryParam("$filter", "{filter}").encode().buildAndExpand(filter).toUri());
    }

    public Map<String, List<String>> details(boolean group, String id) {
        return readDetails(graph, json, accessToken(), group, id);
    }

    static Map<String, List<String>> readDetails(RestClient graph, ObjectMapper json, String token,
                                                  boolean group, String id) {
        UUID objectId;
        try {
            objectId = UUID.fromString(id);
            if (!objectId.toString().equalsIgnoreCase(id)) throw new IllegalArgumentException();
        } catch (IllegalArgumentException ex) {
            throw new RestClientException("Invalid directory object ID", ex);
        }
        var attributes = group ? List.of("id", "displayName", "mail", "description")
                : List.of("id", "displayName", "userPrincipalName", "mail", "givenName", "surname");
        String path = (group ? "/groups/" : "/users/") + objectId;
        var uri = UriComponentsBuilder.fromUriString(ROOT + path)
                .queryParam("$select", String.join(",", attributes)).build().toUri();
        validateGraphUri(path, uri);
        String body = readBody(graph, uri, token);
        try {
            JsonNode object = body == null ? null : json.readTree(body);
            if (object == null || !id.equalsIgnoreCase(text(object, "id"))) {
                throw new RestClientException("Unexpected Microsoft Graph object");
            }
            Map<String, List<String>> result = new LinkedHashMap<>();
            for (String key : attributes) {
                String value = text(object, key);
                if (!value.isBlank()) result.put(key, List.of(value));
            }
            return result;
        } catch (IOException ex) {
            throw new RestClientException("Invalid Microsoft Graph response", ex);
        }
    }

    public boolean canEdit(boolean group) {
        return (group ? editGroups : editUsers) && UiAuthorization.isAdmin();
    }

    public record EditableEntry(boolean group, UUID id, Map<String, String> fields) {
        public EditableEntry {
            fields = Map.copyOf(fields);
        }
    }

    public EditableEntry editable(boolean group, UUID id) {
        if (!canEdit(group)) throw new AccessDeniedException("Editing is unavailable");
        return loadEditable(graph, json, accessToken(), group, id);
    }

    public void update(EditableEntry original, Map<String, String> values) {
        if (!canEdit(original.group())) throw new AccessDeniedException("Editing is unavailable");
        saveChanges(graph, json, accessToken(), original, values);
    }

    private static List<String> editableFields(boolean group) {
        return group ? List.of("displayName", "description") : List.of("displayName", "givenName", "surname");
    }

    private static String objectPath(boolean group, UUID id) {
        return (group ? "/groups/" : "/users/") + id;
    }

    static EditableEntry loadEditable(RestClient graph, ObjectMapper json, String token, boolean group, UUID id) {
        String path = objectPath(group, id);
        String select = "id,onPremisesSyncEnabled," + String.join(",", editableFields(group))
                + (group ? ",groupTypes,isAssignableToRole,mailEnabled,securityEnabled" : ",userType");
        URI uri = UriComponentsBuilder.fromUriString(ROOT + path).queryParam("$select", select).build().toUri();
        String body = readBody(graph, uri, token);
        try {
            var object = body == null ? null : json.readTree(body);
            if (object == null || !id.toString().equalsIgnoreCase(text(object, "id"))) {
                throw new RestClientException("Unexpected Microsoft Graph object");
            }
            var sync = object.path("onPremisesSyncEnabled");
            if (!(sync.isNull() || sync.isBoolean() && !sync.booleanValue())) {
                throw new AccessDeniedException("Unknown or synchronized source");
            }
            if (group) {
                var types = object.path("groupTypes");
                var role = object.path("isAssignableToRole");
                boolean unified = types.isArray() && types.size() == 1 && "Unified".equals(types.get(0).asText());
                boolean security = types.isArray() && types.isEmpty() && object.path("securityEnabled").asBoolean()
                        && !object.path("mailEnabled").asBoolean(true);
                if (!(role.isNull() || role.isBoolean() && !role.booleanValue()) || !(unified || security)) {
                    throw new AccessDeniedException("Unsupported group type");
                }
            } else if (!"Member".equals(text(object, "userType"))) {
                throw new AccessDeniedException("Unsupported user type");
            }
            Map<String, String> fields = new LinkedHashMap<>();
            for (String key : editableFields(group)) {
                if (!object.has(key)) throw new AccessDeniedException("Incomplete profile");
                fields.put(key, text(object, key));
            }
            return new EditableEntry(group, id, fields);
        } catch (IOException ex) {
            throw new RestClientException("Invalid Microsoft Graph profile", ex);
        }
    }

    static void saveChanges(RestClient graph, ObjectMapper json, String token, EditableEntry original,
                            Map<String, String> values) {
        var allowed = editableFields(original.group());
        if (!allowed.containsAll(values.keySet())) throw new IllegalArgumentException("Unsupported field");
        Map<String, String> changes = new LinkedHashMap<>();
        values.forEach((key, value) -> {
            if (value == null || value.equals(original.fields().get(key))) return;
            if (key.equals("displayName") && value.isBlank()) throw new IllegalArgumentException("Missing name");
            changes.put(key, value.isBlank() ? null : value);
        });
        if (changes.isEmpty()) return;
        var current = loadEditable(graph, json, token, original.group(), original.id());
        if (!current.equals(original)) throw new java.util.ConcurrentModificationException();
        URI uri = URI.create(ROOT + objectPath(original.group(), original.id()));
        graph.patch().uri(uri).headers(headers -> headers.setBearerAuth(token))
                .contentType(MediaType.APPLICATION_JSON).body(changes).retrieve().toBodilessEntity();
    }

    public Page members(String group, URI next) {
        String path = "/groups/" + UUID.fromString(group) + "/members";
        return read(path, next == null ? UriComponentsBuilder.fromUriString(ROOT + path)
                .queryParam("$select", "id,displayName").queryParam("$top", 100).build().toUri() : next);
    }

    private Page read(String path, URI uri) {
        validateGraphUri(path, uri);
        String body = readBody(graph, uri, accessToken());
        try {
            JsonNode response = body == null ? null : json.readTree(body);
            if (response == null || !response.path("value").isArray()) {
                throw new RestClientException("Invalid Microsoft Graph response");
            }
            List<Row> rows = new ArrayList<>();
            for (JsonNode entry : response.path("value")) {
                String id = text(entry, "id");
                String name = text(entry, "displayName");
                String detail = switch (path) {
                    case "/users" -> text(entry, "userPrincipalName");
                    case "/groups" -> text(entry, "description");
                    default -> text(entry, "@odata.type").replace("#microsoft.graph.", "");
                };
                if (!id.isBlank()) rows.add(new Row(id, name.isBlank() ? id : name, detail));
            }
            String link = text(response, "@odata.nextLink");
            URI next = link.isBlank() ? null : URI.create(link);
            if (next != null) validateGraphUri(path, next);
            return new Page(rows, next);
        } catch (IOException | IllegalArgumentException exception) {
            throw new RestClientException("Invalid Microsoft Graph response", exception);
        }
    }

    static String readBody(RestClient graph, URI uri, String token) {
        try {
            return get(graph, uri, token);
        } catch (HttpClientErrorException.TooManyRequests throttled) {
            HttpHeaders headers = throttled.getResponseHeaders();
            String retryAfter = headers == null ? null : headers.getFirst(HttpHeaders.RETRY_AFTER);
            long seconds;
            try {
                seconds = retryAfter == null ? 1 : Long.parseLong(retryAfter.strip());
            } catch (NumberFormatException exception) {
                throw throttled;
            }
            if (seconds < 0 || seconds > MAX_RETRY_WAIT_SECONDS) throw throttled;
            try {
                Thread.sleep(Duration.ofSeconds(seconds));
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new RestClientException("Microsoft Graph retry interrupted", exception);
            }
            return get(graph, uri, token);
        }
    }

    private static String get(RestClient graph, URI uri, String token) {
        return graph.get().uri(uri).headers(headers -> headers.setBearerAuth(token))
                .retrieve().body(String.class);
    }

    static void validateGraphUri(String path, URI uri) {
        if (!"https".equalsIgnoreCase(uri.getScheme()) || !HOST.equalsIgnoreCase(uri.getHost())
                || (uri.getPort() != -1 && uri.getPort() != 443) || uri.getUserInfo() != null
                || uri.getFragment() != null || !("/v1.0" + path).equals(uri.getRawPath())) {
            throw new IllegalArgumentException("Unexpected Microsoft Graph page URL");
        }
    }

    private String accessToken() {
        var request = OAuth2AuthorizeRequest.withClientRegistrationId(EntraSecurityConfiguration.REGISTRATION)
                .principal(SecurityContextHolder.getContext().getAuthentication())
                .attribute(HttpServletRequest.class.getName(), VaadinServletRequest.getCurrent().getHttpServletRequest())
                .attribute(HttpServletResponse.class.getName(), VaadinServletResponse.getCurrent().getHttpServletResponse())
                .build();
        var client = clients.authorize(request);
        if (client == null || (client.getAccessToken().getExpiresAt() != null
                && !client.getAccessToken().getExpiresAt().isAfter(java.time.Instant.now()))) {
            throw new OAuth2AuthorizationException(new OAuth2Error("entra_session_expired"));
        }
        return client.getAccessToken().getTokenValue();
    }

    private static String text(JsonNode entry, String field) {
        return entry.path(field).asText("");
    }

    public record Row(String id, String name, String detail) {}
    public record Page(List<Row> rows, URI next) {}
}
