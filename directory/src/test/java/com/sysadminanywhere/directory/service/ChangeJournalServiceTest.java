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
    void separatesCatalogsAndReaders(@TempDir Path temp) {
        var path = temp.resolve("journal.json").toString();
        var mapper = new ObjectMapper().findAndRegisterModules();
        var journal = new ChangeJournalService(mapper, DirectoryProvider.OPENLDAP, path, 10);
        var context = SecurityContextHolder.getContext();
        try {
            context.setAuthentication(new TestingAuthenticationToken("reader2", null));
            journal.recordCatalog("alice", "users", "resetOpenLdapPassword");
            context.setAuthentication(new TestingAuthenticationToken("reader", null));
            journal.recordCatalog(null, "users", "changeOpenLdapPassword");
            var own = journal.catalogHistory(Map.of("actor", "read"), false);
            assertEquals(1, own.size());
            assertEquals("reader", own.getFirst().getObjectName());
            assertEquals(Map.of("operation", "changeOpenLdapPassword"), own.getFirst().getAfter());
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
