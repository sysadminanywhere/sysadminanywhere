package com.sysadminanywhere.directory.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.naming.InvalidNameException;
import javax.naming.ldap.LdapName;
import java.io.IOException;
import java.net.HttpCookie;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;

@Slf4j
@Service
public class FreeIpaAdminService {
    private final FreeIpaProfile profile;
    private final LdapService ldap;
    private final ObjectMapper json;
    private final URI origin;
    private final HttpClient http;

    public FreeIpaAdminService(FreeIpaProfile profile, LdapService ldap, ObjectMapper json,
                               @Value("${directory.freeipa.api-url}") String apiUrl,
                               @Value("${ldap.host.server:localhost}") String ldapHost) {
        this.profile = profile;
        this.ldap = ldap;
        this.json = json;
        origin = profile.enabled() ? httpsOrigin(apiUrl.isBlank() ? "https://" + ldapHost : apiUrl) : null;
        http = profile.enabled() ? HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NEVER).build() : null;
    }

    public void setDisabled(Authentication actor, String username, boolean disabled) {
        String uid = userName(username);
        String method = disabled ? "user_disable" : "user_enable";
        execute(actor, cookie -> {
            try {
                if (!rpc(cookie, method, List.of(uid), Map.of()).path("result").asBoolean()) {
                    throw new IOException("FreeIPA did not confirm the account status change");
                }
            } catch (IpaError exception) {
                if (!exception.name.equals(disabled ? "AlreadyInactive" : "AlreadyActive")) throw exception;
            }
        });
        log.info("FreeIPA {} by {} for {}", method, actor.getName(), uid);
    }

    public void addMember(Authentication actor, String group, String member, boolean nestedGroup) {
        String type = nestedGroup ? "group" : "user";
        changeMember(actor, groupName(group), nestedGroup ? groupName(member) : userName(member), type, true);
    }

    public void removeMember(Authentication actor, String group, String memberDn) {
        String groupName = groupName(group);
        try {
            LdapName dn = new LdapName(memberDn);
            if (dn.isEmpty()) throw new InvalidNameException();
            var parent = dn.getPrefix(dn.size() - 1);
            var rdn = dn.getRdn(dn.size() - 1);
            if (rdn.size() == 1 && rdn.getValue() instanceof String member) {
                if ("uid".equalsIgnoreCase(rdn.getType()) && parent.equals(new LdapName(profile.usersDn().getName()))) {
                    changeMember(actor, groupName, userName(member), "user", false);
                    return;
                }
                if ("cn".equalsIgnoreCase(rdn.getType()) && parent.equals(new LdapName(profile.groupsDn().getName()))) {
                    changeMember(actor, groupName, groupName(member), "group", false);
                    return;
                }
            }
        } catch (InvalidNameException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid FreeIPA member DN", exception);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a local FreeIPA user or group");
    }

    private void changeMember(Authentication actor, String group, String member, String type, boolean add) {
        String method = add ? "group_add_member" : "group_remove_member";
        execute(actor, cookie -> {
            JsonNode result = rpc(cookie, method, List.of(group), Map.of(type, List.of(member)));
            if (!result.path("completed").isIntegralNumber()) {
                throw new IOException("Invalid FreeIPA membership response");
            }
            if (result.path("completed").asInt() == 1) return;

            // A repeated request can report zero updates even though the desired state already holds.
            JsonNode current = rpc(cookie, "group_show", List.of(group), Map.of()).path("result");
            if (!current.isObject()) throw new IOException("Invalid FreeIPA group response");
            boolean present = false;
            for (JsonNode entry : current.path("member_" + type)) {
                if (member.equalsIgnoreCase(entry.asText())) {
                    present = true;
                    break;
                }
            }
            if (present != add) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "FreeIPA rejected the membership change");
            }
        });
        log.info("FreeIPA {} by {} on {} for {} {}", method, actor.getName(), group, type, member);
    }

    private void execute(Authentication actor, IpaOperation operation) {
        String username = actor.getName();
        String service = actor.getDetails() instanceof String details ? details : null;
        try {
            String cookie = login(username, ldap.freeIpaPassword(service, username));
            try {
                operation.run(cookie);
            } finally {
                try {
                    rpc(cookie, "session_logout", List.of(), Map.of());
                } catch (IOException | RuntimeException exception) {
                    log.debug("Could not close FreeIPA API session", exception);
                }
            }
        } catch (IpaError exception) {
            HttpStatus status = switch (exception.name) {
                case "NotFound" -> HttpStatus.NOT_FOUND;
                case "ACIError", "AuthorizationError" -> HttpStatus.FORBIDDEN;
                default -> HttpStatus.CONFLICT;
            };
            log.info("FreeIPA rejected an operation by {} ({})", username, exception.name);
            throw new ResponseStatusException(status, "FreeIPA rejected the operation");
        } catch (IOException exception) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FreeIPA API unavailable", exception);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "FreeIPA API interrupted", exception);
        }
    }

    private String login(String username, String password) throws IOException, InterruptedException {
        String form = "user=" + URLEncoder.encode(username, StandardCharsets.UTF_8)
                + "&password=" + URLEncoder.encode(password, StandardCharsets.UTF_8);
        HttpResponse<String> response = send("login_password", "application/x-www-form-urlencoded", form, null);
        for (String header : response.headers().allValues("Set-Cookie")) {
            for (HttpCookie cookie : HttpCookie.parse(header)) {
                if ("ipa_session".equals(cookie.getName()) && !cookie.getValue().isBlank()) {
                    return cookie.getName() + "=" + cookie.getValue();
                }
            }
        }
        throw new IOException("FreeIPA API did not establish a session");
    }

    private JsonNode rpc(String cookie, String method, List<String> args, Map<String, ?> options)
            throws IOException, InterruptedException {
        String body = json.writeValueAsString(Map.of("method", method, "params", List.of(args, options), "id", 1));
        JsonNode envelope = json.readTree(send("json", "application/json", body, cookie).body());
        if (envelope == null || !envelope.has("error") || !envelope.has("result")) {
            throw new IOException("Invalid FreeIPA API response");
        }
        if (!envelope.path("error").isNull()) {
            throw new IpaError(envelope.path("error").path("name").asText());
        }
        return envelope.path("result");
    }

    private HttpResponse<String> send(String endpoint, String contentType, String body, String cookie)
            throws IOException, InterruptedException {
        HttpRequest.Builder request = HttpRequest.newBuilder(origin.resolve("/ipa/session/" + endpoint))
                .timeout(Duration.ofSeconds(15))
                .header("Referer", origin.resolve("/ipa").toString())
                .header("Content-Type", contentType)
                .header("Accept", cookie == null ? "text/plain" : "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body));
        if (cookie != null) request.header("Cookie", cookie);
        HttpResponse<String> response = http.send(request.build(), HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() == 401 || response.statusCode() == 403) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "FreeIPA denied HTTPS access");
        }
        if (response.statusCode() != 200) throw new IOException("FreeIPA API returned HTTP " + response.statusCode());
        return response;
    }

    private String userName(String value) {
        try {
            return profile.username(value.strip());
        } catch (BadCredentialsException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid FreeIPA username", exception);
        }
    }

    private String groupName(String value) {
        String name = value.strip();
        if (name.isEmpty() || name.length() > 255 || name.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid FreeIPA group name");
        }
        return name;
    }

    private static URI httpsOrigin(String value) {
        URI uri = URI.create(value.strip());
        if (!"https".equalsIgnoreCase(uri.getScheme()) || uri.getHost() == null || uri.getUserInfo() != null
                || !(uri.getPath().isEmpty() || "/".equals(uri.getPath()))
                || uri.getQuery() != null || uri.getFragment() != null) {
            throw new IllegalArgumentException("FREEIPA_API_URL must be an HTTPS origin");
        }
        return uri;
    }

    @FunctionalInterface
    private interface IpaOperation {
        void run(String cookie) throws IOException, InterruptedException;
    }

    private static final class IpaError extends RuntimeException {
        private final String name;

        private IpaError(String name) {
            this.name = name;
        }
    }
}
