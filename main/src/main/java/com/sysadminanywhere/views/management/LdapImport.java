package com.sysadminanywhere.views.management;

import com.sysadminanywhere.common.directory.dto.FreeIpaGroupSettings;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import com.sysadminanywhere.control.SpreadsheetImport;
import com.sysadminanywhere.service.DirectoryBrowseService.LdapCatalog;
import org.apache.commons.csv.CSVFormat;
import org.apache.commons.csv.CSVParser;
import org.apache.commons.csv.CSVRecord;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

final class LdapImport {
    static final class Row {
        final long number;
        final String name;
        private final Runnable create;
        String status;
        String error;

        Row(long number, String name, Runnable create, String error) {
            this.number = number;
            this.name = name;
            this.create = create;
            this.status = error == null ? "directory_import.ready" : "directory_import.invalid";
            this.error = error;
        }

        boolean ready() {
            return "directory_import.ready".equals(status);
        }
    }

    private final LdapCatalog catalog;
    private final boolean groups;
    private final boolean ipa;
    private final boolean posix;
    private final boolean cnLogin;
    private final ImportRollback rollback = new ImportRollback();

    LdapImport(LdapCatalog catalog, boolean groups) {
        this.catalog = catalog;
        this.groups = groups;
        ipa = "freeipa".equals(catalog.provider());
        var profile = ipa || groups ? null : catalog.client().openLdapUserProfile();
        posix = profile != null && "posixAccount".equals(profile.objectClass());
        cnLogin = profile != null && "cn".equals(profile.loginAttribute());
    }

    String columns() {
        if (groups) return ipa ? "name,description,posix,gidNumber" : "name,type,gidNumber,initialMember";
        if (ipa) return "accountName,firstName,lastName";
        return (cnLogin ? "" : "login,") + "commonName," + (posix ? "uidNumber,gidNumber,homeDirectory" : "surname");
    }

    List<Row> parse(String file, InputStream input) throws IOException {
        boolean excel = file.toLowerCase(Locale.ROOT).endsWith(".xlsx");
        if (!excel && !file.toLowerCase(Locale.ROOT).endsWith(".csv")) throw new IOException("Unsupported format");
        byte[] bytes = input.readAllBytes();
        String csv = excel ? SpreadsheetImport.firstSheetAsCsv(bytes) : new String(bytes, StandardCharsets.UTF_8);
        var format = CSVFormat.DEFAULT.builder().setHeader().setSkipHeaderRecord(true).setTrim(true).get();
        var rows = new ArrayList<Row>();
        var names = new HashSet<String>();
        try (var parser = CSVParser.parse(csv.replaceFirst("^\\uFEFF", ""), format)) {
            var headers = parser.getHeaderNames();
            if (new HashSet<>(headers).size() != headers.size()
                    || headers.stream().anyMatch(h -> h.equalsIgnoreCase("password"))) {
                throw new IOException("Unsupported headers");
            }
            for (CSVRecord record : parser) {
                String name = groups ? value(record, "name") : ipa ? value(record, "accountName")
                        : value(record, cnLogin ? "commonName" : "login");
                try {
                    if (name.isBlank() || !record.isConsistent()) throw new IllegalArgumentException();
                    Runnable create = creation(record, name);
                    boolean unique = names.add(name.toLowerCase(Locale.ROOT));
                    rows.add(new Row(record.getRecordNumber(), name, create, unique ? null : "directory_import.duplicate"));
                } catch (IllegalArgumentException ex) {
                    rows.add(new Row(record.getRecordNumber(), name, null, "directory_import.fields"));
                }
            }
        }
        return rows;
    }

    private Runnable creation(CSVRecord record, String name) {
        var client = catalog.client();
        if (ipa && !groups) {
            var attrs = Map.of("firstName", required(record, "firstName"), "lastName", required(record, "lastName"));
            return () -> client.create("users", name, attrs);
        }
        String gid = value(record, "gidNumber");
        if (ipa) {
            boolean unix = switch (value(record, "posix").toLowerCase(Locale.ROOT)) {
                case "", "true" -> true;
                case "false" -> false;
                default -> throw new IllegalArgumentException();
            };
            Long number = gid.isEmpty() ? null : Long.valueOf(gid);
            if (number != null && (!unix || number < 1 || number > 4294967294L)) throw new IllegalArgumentException();
            var settings = new FreeIpaGroupSettings(value(record, "description"), unix, number);
            return () -> client.createFreeIpaGroup(name, settings);
        }
        if (groups) {
            String type = required(record, "type");
            var schema = java.util.Arrays.stream(OpenLdapGroupDto.Type.values())
                    .filter(t -> t.objectClass().equalsIgnoreCase(type)).findFirst().orElseThrow(IllegalArgumentException::new);
            boolean unix = schema == OpenLdapGroupDto.Type.POSIX;
            if (!unix && !gid.isEmpty()) throw new IllegalArgumentException();
            String member = unix ? value(record, "initialMember") : required(record, "initialMember");
            var group = new OpenLdapGroupDto(name, schema, unix ? number(gid) : null, member.isEmpty() ? null : member);
            return () -> client.createOpenLdapGroup(group);
        }
        if (cnLogin && !value(record, "login").isBlank() && !name.equals(value(record, "login"))) {
            throw new IllegalArgumentException();
        }
        String home = posix ? required(record, "homeDirectory") : null;
        if (posix && !home.startsWith("/")) throw new IllegalArgumentException();
        var user = new OpenLdapUserDto(name, required(record, "commonName"), posix ? null : required(record, "surname"),
                posix ? number(required(record, "uidNumber")) : null, posix ? number(gid) : null, home);
        return () -> client.createOpenLdapUser(user);
    }

    private static int number(String value) {
        int result = Integer.parseInt(value);
        if (result < 0) throw new IllegalArgumentException();
        return result;
    }

    private static String value(CSVRecord row, String key) {
        return row.isSet(key) ? row.get(key).strip() : "";
    }

    private static String required(CSVRecord row, String key) {
        String result = value(row, key);
        if (result.isEmpty()) throw new IllegalArgumentException();
        return result;
    }

    boolean submit(Row row) {
        if (!row.ready()) return false;
        row.status = "directory_import.invalid";
        try {
            row.create.run();
        } catch (HttpClientErrorException.Conflict ex) {
            row.error = catalog.provider() + ".write_rejected";
            return false;
        } catch (RestClientException ex) {
            row.error = ImportRollback.failureKey(ex);
            return false;
        }
        row.status = "directory_import.imported";
        try {
            var id = identity(row.name);
            rollback.record(row.name, id.dn(), id.guid(), () -> row.status = "directory_import.rolled_back");
        } catch (RestClientException | IllegalArgumentException ex) {
            row.error = "directory_import.untracked";
        }
        return true;
    }

    private ImportRollback.Identity identity(String name) {
        var details = catalog.details(groups, name);
        var ids = details.getOrDefault(ipa ? "ipauniqueid" : "entryUUID", List.of());
        var dns = details.getOrDefault("dn", List.of());
        if (ids.size() != 1 || dns.size() != 1) throw new IllegalArgumentException();
        return new ImportRollback.Identity(dns.getFirst(), UUID.fromString(ids.getFirst()));
    }

    int pending() {
        return rollback.size();
    }

    void rollback() {
        rollback.rollbackByName(this::identity, name -> {
            if (ipa) catalog.client().delete(groups ? "groups" : "users", name);
            else if (groups) catalog.client().deleteOpenLdapGroup(name);
            else catalog.client().deleteOpenLdapUser(name);
        });
    }
}
