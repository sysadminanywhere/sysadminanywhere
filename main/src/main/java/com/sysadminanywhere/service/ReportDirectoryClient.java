package com.sysadminanywhere.service;

import com.sysadminanywhere.common.directory.dto.CatalogMembershipReport;
import com.sysadminanywhere.common.directory.dto.EntryDto;
import com.sysadminanywhere.common.directory.dto.SearchDto;
import com.sysadminanywhere.common.directory.model.*;
import com.sysadminanywhere.domain.SearchScope;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Objects;

@Component
public class ReportDirectoryClient {
    private final RestClient client;

    public ReportDirectoryClient(@Qualifier("directoryServiceRestClient") RestClient client) {
        this.client = client;
    }

    com.sysadminanywhere.common.directory.dto.DirectorySearchResult catalog(String provider, String entry, String token) {
        return client.get().uri("/api/{provider}/{entry}?limit=1000", provider, entry)
                .headers(headers -> headers.setBearerAuth(token)).retrieve()
                .body(com.sysadminanywhere.common.directory.dto.DirectorySearchResult.class);
    }

    CatalogMembershipReport membershipReport(String provider, String token) {
        return client.get().uri("/api/{provider}/groups/membership-report", provider)
                .headers(headers -> headers.setBearerAuth(token)).retrieve().body(CatalogMembershipReport.class);
    }

    List<UserEntry> users(String token, String filter, String[] attributes) {
        return list("users", token, filter, attributes, UserEntry[].class);
    }

    List<?> entries(String entry, String token, String filter, String[] attributes) {
        return switch (entry) {
            case "users" -> users(token, filter, attributes);
            case "computers" -> list(entry, token, filter, attributes, ComputerEntry[].class);
            case "groups" -> list(entry, token, filter, attributes, GroupEntry[].class);
            case "printers" -> list(entry, token, filter, attributes, PrinterEntry[].class);
            case "contacts" -> list(entry, token, filter, attributes, ContactEntry[].class);
            default -> throw new IllegalArgumentException("Unsupported report category: " + entry);
        };
    }

    long maxPwdAgeDays(String token) {
        EntryDto root = client.get().uri("/api/ldap/rootdse").headers(headers -> headers.setBearerAuth(token))
                .retrieve().body(EntryDto.class);
        String baseDn = LdapService.getDirectoryAttribute(root, "rootdomainnamingcontext");
        if (baseDn == null || baseDn.isBlank()) throw new IllegalStateException("Directory has no domain naming context");
        var search = new SearchDto(baseDn, "(objectClass=domain)", SearchScope.OBJECT.ordinal(), "maxPwdAge");
        EntryDto[] entries = client.post().uri("/api/ldap/search").headers(headers -> headers.setBearerAuth(token))
                .body(search).retrieve().body(EntryDto[].class);
        return LdapService.passwordAgeDays(LdapService.maxPwdAge(List.of(Objects.requireNonNull(entries, "Directory returned no password policy response"))));
    }

    private <T> List<T> list(String entry, String token, String filter, String[] attributes, Class<T[]> responseType) {
        T[] result = client.get().uri(builder -> builder.path("/api/{entry}/list")
                        .queryParam("filters", "{filter}").queryParam("attributes", (Object[]) attributes).build(entry, filter))
                .headers(headers -> headers.setBearerAuth(token)).retrieve().body(responseType);
        return List.of(Objects.requireNonNull(result, "Directory returned no report data"));
    }
}
