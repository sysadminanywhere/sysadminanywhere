package com.sysadminanywhere.views.management;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

/** Tracks only successful creates from this dialog, never rows from a name search. */
public final class ImportRollback {
    public record Identity(String dn, UUID guid) {
        boolean matches(Identity current) {
            if (current == null || current.dn == null || !guid.equals(current.guid)) return false;
            try {
                return new javax.naming.ldap.LdapName(dn).equals(new javax.naming.ldap.LdapName(current.dn));
            } catch (javax.naming.InvalidNameException invalid) {
                return false;
            }
        }
    }
    private record Created(String name, Identity identity, Runnable onRemoved) {}
    private final List<Created> pending = new ArrayList<>();

    public static String failureKey(Exception exception) {
        if (exception instanceof org.springframework.web.client.HttpClientErrorException.Conflict) {
            return "directory_import.exists";
        }
        return com.sysadminanywhere.service.DirectoryBrowseService.writeErrorKey(exception, "common.error");
    }

    public void record(String name, String dn, UUID guid, Runnable onRemoved) {
        if (dn == null || dn.isBlank() || guid == null) {
            throw new IllegalStateException("Missing identity for import rollback");
        }
        pending.add(new Created(name, new Identity(dn, guid), onRemoved));
    }

    public int size() {
        return pending.size();
    }

    public void rollback(Function<String, Identity> lookup, Consumer<String> delete) {
        removeMatching(lookup, created -> delete.accept(created.identity().dn()));
    }

    void rollbackByName(Function<String, Identity> lookup, Consumer<String> delete) {
        removeMatching(lookup, created -> delete.accept(created.name()));
    }

    private void removeMatching(Function<String, Identity> lookup, Consumer<Created> remove) {
        var iterator = pending.reversed().iterator();
        while (iterator.hasNext()) {
            var created = iterator.next();
            try {
                if (!created.identity().matches(lookup.apply(created.name()))) continue;
                remove.accept(created);
            } catch (RuntimeException failure) {
                // Keep unconfirmed rows for a subsequent retry.
                continue;
            }
            iterator.remove();
            created.onRemoved().run();
        }
    }
}
