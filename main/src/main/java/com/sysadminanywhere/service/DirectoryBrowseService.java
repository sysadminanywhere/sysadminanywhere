package com.sysadminanywhere.service;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult.Entry;
import com.sysadminanywhere.common.directory.model.GroupEntry;
import com.sysadminanywhere.common.directory.model.UserEntry;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;

import java.net.URI;
import java.util.List;
import java.util.Map;

@Service
public class DirectoryBrowseService {
    private final ActiveDirectory activeDirectory;
    private final CatalogAdapter catalog;

    public DirectoryBrowseService(@Value("${app.directory.provider}") DirectoryProvider provider,
                                  UsersService users, GroupsService groups, LdapCatalogClient ldap,
                                  ObjectProvider<EntraGraphService> graph) {
        activeDirectory = new ActiveDirectory(users, groups);
        catalog = switch (provider) {
            case AD -> null;
            case FREEIPA -> new LdapCatalog(ldap, "freeipa");
            case OPENLDAP -> new LdapCatalog(ldap, "openldap");
            case ENTRA_ID -> new EntraCatalog(graph.getObject());
        };
    }

    public ActiveDirectory activeDirectory() {
        return activeDirectory;
    }

    public CatalogAdapter catalog() {
        return catalog;
    }

    public record ActiveDirectory(UsersService users, GroupsService groups) {
        public Page<UserEntry> users(Pageable page, String filter) {
            return users.getAllOrThrow(page, filter, "cn", "description", "distinguishedName",
                    "userAccountControl", "pwdLastSet");
        }

        public Page<GroupEntry> groups(Pageable page, String filter) {
            return groups.getAllOrThrow(page, filter, "cn", "description", "distinguishedName");
        }
    }

    public record CatalogPage(List<Entry> entries, URI next, boolean limitReached, boolean omittedIdentifiers) {
        public CatalogPage(List<Entry> entries, URI next, boolean limitReached) {
            this(entries, next, limitReached, false);
        }
    }

    public sealed interface CatalogAdapter permits LdapCatalog, EntraCatalog {
        Map<String, List<String>> details(boolean group, String id);
        CatalogPage search(boolean groups, String query, URI next);
        CatalogPage members(String group, URI next);
        String errorKey(RuntimeException exception);
    }

    public static String directoryErrorKey(RuntimeException exception, String fallback) {
        if (exception instanceof ResourceAccessException) return "catalog.connection_lost";
        if (exception instanceof org.springframework.web.client.RestClientResponseException error) {
            if (error.getStatusCode().is5xxServerError()) return "directory.unavailable";
            return switch (error.getStatusCode().value()) {
                case 401 -> "catalog.session_expired";
                case 403 -> "catalog.access_denied";
                case 404 -> "catalog.missing";
                case 409, 412 -> "catalog.changed";
                case 408 -> "directory.unavailable";
                case 429 -> "catalog.throttled";
                default -> fallback;
            };
        }
        return fallback;
    }

    public static String writeErrorKey(Exception exception, String fallback) {
        // A dropped response does not imply that the server rolled back a write.
        if (exception instanceof ResourceAccessException
                || exception instanceof org.springframework.web.client.RestClientResponseException response
                && (response.getStatusCode().is5xxServerError() || response.getStatusCode().value() == 408)) {
            return "catalog.write_unconfirmed";
        }
        if (exception instanceof HttpClientErrorException error) return directoryErrorKey(error, fallback);
        return fallback;
    }

    public record LdapCatalog(LdapCatalogClient client, String provider) implements CatalogAdapter {
        @Override
        public Map<String, List<String>> details(boolean group, String id) {
            if ("openldap".equals(provider)) return client.openLdapCard(id, group);
            return group ? client.freeIpaGroupDetails(id) : client.freeIpaUserDetails(id);
        }

        @Override
        public CatalogPage search(boolean groups, String query, URI next) {
            var result = groups ? client.groups(provider, query, 1000) : client.users(provider, query, 1000);
            return new CatalogPage(result.entries(), null, result.limitReached(), result.omittedIdentifiers());
        }

        @Override
        public CatalogPage members(String group, URI next) {
            var values = client.members(provider, group);
            var rows = values.stream().filter(value -> value != null && !value.isBlank())
                    .map(value -> new Entry(value, value, "", null)).toList();
            return new CatalogPage(rows, null, false, rows.size() != values.size());
        }

        @Override
        public String errorKey(RuntimeException exception) {
            return directoryErrorKey(exception, provider + ".read_error");
        }
    }

    public record EntraCatalog(EntraGraphService graph) implements CatalogAdapter {
        @Override
        public Map<String, List<String>> details(boolean group, String id) {
            return graph.details(group, id);
        }

        @Override
        public CatalogPage search(boolean groups, String query, URI next) {
            return page(graph.search(groups, query, next));
        }

        @Override
        public CatalogPage members(String group, URI next) {
            return page(graph.members(group, next));
        }

        private static CatalogPage page(EntraGraphService.Page page) {
            var rows = page.rows().stream()
                    .map(row -> new Entry(row.id(), row.name(), row.detail(), null)).toList();
            return new CatalogPage(rows, page.next(), false);
        }

        @Override
        public String errorKey(RuntimeException exception) {
            if (exception instanceof HttpClientErrorException.NotFound) return "catalog.missing";
            if (exception instanceof OAuth2AuthorizationException || exception instanceof HttpClientErrorException.Unauthorized) {
                return "entra.session_expired";
            }
            if (exception instanceof HttpClientErrorException.Forbidden) return "entra.access_denied";
            if (exception instanceof HttpClientErrorException.TooManyRequests) return "entra.throttled";
            return "entra.read_error";
        }
    }
}
