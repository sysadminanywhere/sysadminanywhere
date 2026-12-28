package com.sysadminanywhere.views.management;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ImportRollbackTest {
    @Test
    void skipsReplacementsAndRetriesOnlyUnconfirmedDeletes() {
        var rollback = new ImportRollback();
        var guid = UUID.randomUUID();
        var removed = new ArrayList<String>();
        for (String name : List.of("first", "replaced", "denied", "last")) {
            rollback.record(name, "cn=" + name, guid, () -> removed.add(name));
        }
        rollback.rollback(name -> new ImportRollback.Identity("cn=" + name,
                name.equals("replaced") ? UUID.randomUUID() : guid), dn -> {
            if (dn.equals("cn=denied")) throw new IllegalStateException();
            assertNotEquals("cn=replaced", dn);
        });
        assertEquals(List.of("last", "first"), removed);
        assertEquals(2, rollback.size());
        rollback.rollback(name -> new ImportRollback.Identity("cn=" + name, guid), dn -> {});
        assertEquals(List.of("last", "first", "denied", "replaced"), removed);
        assertEquals(0, rollback.size());
    }

    @Test
    void acceptsEquivalentLdapNamesForTheSameGuid() {
        var rollback = new ImportRollback();
        var guid = UUID.randomUUID();
        var deleted = new ArrayList<String>();
        rollback.record("Test", "cn=Test,OU=Lab", guid, () -> {});
        rollback.rollback(name -> new ImportRollback.Identity("CN=Test,ou=Lab", guid), deleted::add);
        assertEquals(List.of("cn=Test,OU=Lab"), deleted);
        assertEquals(0, rollback.size());
    }

    @Test
    void refusesMissingIdentityAndDifferentDn() {
        var rollback = new ImportRollback();
        var guid = UUID.randomUUID();
        assertThrows(IllegalStateException.class, () -> rollback.record("x", "cn=x", null, () -> {}));
        rollback.record("x", "cn=x", guid, () -> fail());
        rollback.rollback(name -> null, dn -> fail());
        rollback.rollback(name -> new ImportRollback.Identity("cn=other", guid), dn -> fail());
        assertEquals(1, rollback.size());
    }
}
