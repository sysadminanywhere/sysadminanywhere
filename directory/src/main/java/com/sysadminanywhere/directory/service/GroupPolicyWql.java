package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.WmiFilter.Status;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

final class GroupPolicyWql {
    private GroupPolicyWql() {
    }

    static Status evaluate(String computer, String username, String password, String definition) {
        if (definition == null) return Status.EVALUATION_FAILED;
        try {
            return switch (GroupPolicyWinRm.execute(computer, username, password, script(definition))) {
                case "MATCH" -> Status.MATCH;
                case "NO_MATCH" -> Status.NO_MATCH;
                default -> Status.EVALUATION_FAILED;
            };
        } catch (IllegalArgumentException exception) {
            return Status.EVALUATION_FAILED;
        }
    }

    static String script(String definition) {
        // AD prefixes each query with the lengths of its language, namespace and WQL text.
        // Read by length so a semicolon inside a WQL string literal stays part of the query.
        var script = new StringBuilder("$ErrorActionPreference = 'Stop'\n");
        int separator = definition.indexOf(';');
        if (separator < 0) throw new IllegalArgumentException("Invalid WMI filter");
        int count = Integer.parseInt(definition.substring(0, separator));
        if (count < 1 || count > definition.length()) throw new IllegalArgumentException("Invalid query count");
        int offset = separator + 1;
        for (int query = 0; query < count; query++) {
            int[] lengths = new int[3];
            for (int field = 0; field < lengths.length; field++) {
                separator = definition.indexOf(';', offset);
                if (separator < 0) throw new IllegalArgumentException("Missing WMI field length");
                lengths[field] = Integer.parseInt(definition.substring(offset, separator));
                offset = separator + 1;
            }
            String[] fields = new String[3];
            for (int field = 0; field < fields.length; field++) {
                int length = lengths[field];
                if (length <= 0 || length >= definition.length() - offset
                        || definition.charAt(offset + length) != ';') {
                    throw new IllegalArgumentException("Invalid WMI field length");
                }
                fields[field] = definition.substring(offset, offset + length);
                offset += length + 1;
            }
            if (!"WQL".equalsIgnoreCase(fields[0])) throw new IllegalArgumentException("Unsupported WMI query language");
            script.append("if (-not @(Get-CimInstance -Namespace ").append(encoded(fields[1]))
                    .append(" -QueryDialect WQL -Query ").append(encoded(fields[2]))
                    .append(" -OperationTimeoutSec 5 | Select-Object -First 1).Count) { 'NO_MATCH'; exit 0 }\n");
        }
        if (offset != definition.length()) throw new IllegalArgumentException("Extra WMI query data");
        return script.append("'MATCH'").toString();
    }

    private static String encoded(String value) {
        String base64 = Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8));
        return "([Text.Encoding]::UTF8.GetString([Convert]::FromBase64String('" + base64 + "')))";
    }
}
