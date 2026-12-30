package com.sysadminanywhere.directory.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.common.directory.DirectoryProvider;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ChangeJournalServiceTest {
    @Test
    void mixedBatchRetainsEachOutcomeAndIsolatesActors(@TempDir Path temp) {
        var journal = new ChangeJournalService(new ObjectMapper().findAndRegisterModules(),
                DirectoryProvider.FREEIPA, temp.resolve("events").toString(), 10);
        journal.recordCatalog("alice", "users", "setDisabled", "operator", 204, "series", null);
        journal.recordCatalog("bob", "users", "setDisabled", "reader", 403, "series", null);
        journal.recordCatalog("bob", "users", "setDisabled", "operator", 409, "series", null);
        var rows = journal.find(Map.of("actor", "operator"));
        assertEquals(2, rows.size());
        assertTrue(rows.stream().allMatch(row -> "PARTIAL".equals(row.getAfter().get("batchResult"))));
        assertEquals(java.util.Set.of("SUCCESS", "REJECTED"), rows.stream().map(row -> row.getAfter().get("result"))
                .collect(java.util.stream.Collectors.toSet()));
        var denied = journal.find(Map.of("actor", "reader")).getFirst();
        assertEquals("DENIED", denied.getAfter().get("result"));
        assertFalse(denied.getAfter().containsKey("batchResult"));
    }

    @Test
    void separatesCatalogsAndReaders(@TempDir Path temp) {
        var path = temp.resolve("journal.json").toString();
        var mapper = new ObjectMapper().findAndRegisterModules();
        var journal = new ChangeJournalService(mapper, DirectoryProvider.OPENLDAP, path, 10);
        var context = SecurityContextHolder.getContext();
        try {
            context.setAuthentication(new TestingAuthenticationToken("reader2", null));
            journal.recordCatalog("alice", "users", "resetOpenLdapPassword", "reader2", 403, null, null);
            context.setAuthentication(new TestingAuthenticationToken("reader", null));
            journal.recordCatalog("reader", "users", "changeOpenLdapPassword", "reader", 204, null, null);
            var own = journal.catalogHistory(Map.of("actor", "read"), false);
            assertEquals(1, own.size());
            assertEquals("reader", own.getFirst().getObjectName());
            assertEquals(Map.of("operation", "changeOpenLdapPassword", "status", "204", "result", "SUCCESS"), own.getFirst().getAfter());
            assertEquals(2, journal.catalogHistory(Map.of(), true).size());
            assertTrue(new ChangeJournalService(mapper, DirectoryProvider.FREEIPA, path, 10).find(Map.of()).isEmpty());
            assertTrue(new ChangeJournalService(mapper, path, 10).find(Map.of()).isEmpty());
        } finally {
            SecurityContextHolder.clearContext();
        }
    }

    @Test
    void distinguishesMissingAndEmptyFromUnreadableHistory(@TempDir Path temp) throws Exception {
        var path = temp.resolve("history.json");
        var journal = new ChangeJournalService(new ObjectMapper(), path.toString(), 10);
        assertTrue(journal.find(Map.of()).isEmpty());
        Files.writeString(path, "[]");
        assertTrue(journal.find(Map.of()).isEmpty());
        for (String broken : new String[] {"null", "[null]", "["}) {
            Files.writeString(path, broken);
            assertThrows(IllegalStateException.class, () -> journal.find(Map.of()));
        }
    }
}
