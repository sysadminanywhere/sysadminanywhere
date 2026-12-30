package com.sysadminanywhere.service;

import com.sysadminanywhere.common.directory.dto.CatalogMembershipReport;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class CatalogReports {
    private final DirectoryBrowseService browse;
    private final ReportDirectoryClient directory;
    private final AuthService auth;
    private final String username;
    private final String password;

    public CatalogReports(DirectoryBrowseService browse, ReportDirectoryClient directory, AuthService auth,
                          @Value("${REPORTS_LDAP_USERNAME:}") String username,
                          @Value("${REPORTS_LDAP_PASSWORD:}") String password) {
        this.browse = browse;
        this.directory = directory;
        this.auth = auth;
        this.username = username;
        this.password = password;
    }

    String csv(String entry, boolean automatic, String sessionToken) {
        var ldap = (DirectoryBrowseService.LdapCatalog) browse.catalog();
        boolean groups = "groups".equals(entry);
        if (!automatic && sessionToken == null) return render(ldap.search(groups, "", null), groups);
        String token = automatic ? readerToken() : sessionToken;
        DirectorySearchResult result = directory.catalog(ldap.provider(), entry, token);
        return render(new DirectoryBrowseService.CatalogPage(result.entries(), null,
                result.limitReached(), result.omittedIdentifiers()), groups);
    }

    String membershipCsv(boolean automatic, String sessionToken) {
        var ldap = (DirectoryBrowseService.LdapCatalog) browse.catalog();
        return membershipCsv(!automatic && sessionToken == null
                ? ldap.client().membershipReport(ldap.provider())
                : directory.membershipReport(ldap.provider(), automatic ? readerToken() : sessionToken));
    }

    public static String membershipCsv(CatalogMembershipReport report) {
        if (report == null || report.partial() || report.rows() == null)
            throw new IllegalStateException("Incomplete LDAP membership report");
        return ReportQueryService.csv(List.of("Group", "Group DN", "Scope", "Type", "Member"),
                report.rows().stream().map(row -> List.of(row.group(), row.groupDn(), row.scope(), row.type(), row.member())));
    }

    private String readerToken() {
        if (username.isBlank() || password.isBlank()) throw new IllegalStateException("Scheduled LDAP reader missing");
        var user = auth.authenticate(username, password);
        if (!List.of("ROLE_READER").equals(user.roles())) throw new IllegalStateException("LDAP reader required");
        return user.token();
    }

    static String render(DirectoryBrowseService.CatalogPage page, boolean groups) {
        if (page.limitReached() || page.omittedIdentifiers() || page.next() != null || page.entries() == null)
            throw new IllegalStateException("Incomplete LDAP report");
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (var row : page.entries()) {
            if (row == null || row.name() == null || row.name().isBlank() || !names.add(row.name()))
                throw new IllegalStateException("Missing or ambiguous LDAP identifier");
        }
        return ReportQueryService.csv(groups ? List.of("Group", "Description") : List.of("Login", "Name", "Email"),
                page.entries().stream().map(row -> groups
                        ? List.of(row.name(), Objects.toString(row.detail(), ""))
                        : List.of(row.name(), Objects.toString(row.displayName(), ""), Objects.toString(row.detail(), ""))));
    }
}
