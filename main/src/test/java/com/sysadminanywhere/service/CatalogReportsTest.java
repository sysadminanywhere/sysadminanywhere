package com.sysadminanywhere.service;

import com.sysadminanywhere.common.directory.dto.CatalogMembershipReport;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult.Entry;
import com.sysadminanywhere.service.DirectoryBrowseService.CatalogPage;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class CatalogReportsTest {
    private final Entry row = new Entry("alice", "Alice", "a@example.test", null);

    @Test
    void rejectsTruncatedAndAmbiguousRows() {
        var entries = List.of(row);
        for (var page : List.of(new CatalogPage(entries, null, true),
                new CatalogPage(entries, null, false, true),
                new CatalogPage(List.of(row, row), null, false),
                new CatalogPage(List.of(new Entry(" ", "", "", null)), null, false))) {
            assertThrows(IllegalStateException.class, () -> CatalogReports.render(page, false));
        }
    }

    @Test
    void neverExportsAnIncompleteMembershipGraph() {
        var rows = List.of(new CatalogMembershipReport.Row("staff", "cn=staff,dc=test", "DIRECT", "UID", "alice"));
        assertThrows(IllegalStateException.class, () -> CatalogReports.membershipCsv(new CatalogMembershipReport(rows, true)));
        assertThrows(IllegalStateException.class, () -> CatalogReports.membershipCsv(null));
        assertTrue(CatalogReports.membershipCsv(new CatalogMembershipReport(rows, false)).contains("alice"));
    }

    @Test
    void writesOnlyTheRequestedColumns() {
        var page = new CatalogPage(List.of(row), null, false);
        assertTrue(CatalogReports.render(page, false).contains("Alice"));
        assertFalse(CatalogReports.render(page, true).contains("Alice"));
        assertTrue(CatalogReports.render(page, true).contains("alice"));
    }
}
