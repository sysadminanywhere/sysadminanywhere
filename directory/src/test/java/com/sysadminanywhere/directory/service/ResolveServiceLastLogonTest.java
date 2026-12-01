package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.model.UserEntry;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ResolveServiceLastLogonTest {
    @Test
    void readsWindowsFileTimeAndLeavesAnUnknownLogonEmpty() throws Exception {
        var entry = new DefaultEntry("cn=example,dc=example,dc=com");
        entry.add("lastLogon", "116444736001234567");
        var resolver = new ResolveService<>(UserEntry.class);

        assertEquals(LocalDateTime.of(1970, 1, 1, 0, 0, 0, 123456700),
                resolver.getADValue(entry).getLastLogon());

        entry.put("lastLogon", "0");
        assertNull(resolver.getADValue(entry).getLastLogon());
    }
}
