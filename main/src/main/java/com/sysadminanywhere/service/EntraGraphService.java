package com.sysadminanywhere.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.config.EntraSecurityConfiguration;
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

@Service
@ConditionalOnProperty(name = "app.directory.provider", havingValue = "ENTRA_ID")
public class EntraGraphService {
    private static final String HOST = "graph.microsoft.com";
    private static final String ROOT = "https://" + HOST + "/v1.0";
    private static final long MAX_RETRY_WAIT_SECONDS = 2;
    private final DefaultOAuth2AuthorizedClientManager clients;
    private final ObjectMapper json;
    private final RestClient graph;

    public EntraGraphService(DefaultOAuth2AuthorizedClientManager clients, ObjectMapper json) {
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
