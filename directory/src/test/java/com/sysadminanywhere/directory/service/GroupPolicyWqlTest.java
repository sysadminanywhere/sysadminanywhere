package com.sysadminanywhere.directory.service;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GroupPolicyWqlTest {
    @Test
    void preservesQueryBoundariesAndPassesQueriesAsData() {
        String first = "SELECT * FROM Win32_Service WHERE Name = 'a;b'";
        String second = "SELECT * FROM Win32_OperatingSystem";

        String script = GroupPolicyWql.script("2;" + encodeQuery(first) + encodeQuery(second));

        assertTrue(script.contains(Base64.getEncoder().encodeToString(first.getBytes(StandardCharsets.UTF_8))));
        assertTrue(script.contains(Base64.getEncoder().encodeToString(second.getBytes(StandardCharsets.UTF_8))));
        assertFalse(script.contains(first));
        assertTrue(script.endsWith("'MATCH'"));
    }

    @Test
    void rejectsTruncatedQueries() {
        assertThrows(IllegalArgumentException.class,
                () -> GroupPolicyWql.script("1;3;10;50;WQL;root\\CIMv2;SELECT * FROM Win32_Service;"));
    }

    private String encodeQuery(String query) {
        return "3;10;" + query.length() + ";WQL;root\\CIMv2;" + query + ";";
    }
}
