package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import com.sysadminanywhere.service.DirectoryBrowseService.LdapCatalog;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class LdapImportTest {
    private final LdapCatalogClient client = mock(LdapCatalogClient.class);

    private List<LdapImport.Row> parse(LdapImport batch, String csv) throws Exception {
        return batch.parse("entries.csv", new ByteArrayInputStream(csv.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void posixProfileUsesCnAndValidatesIdsAndHome() throws Exception {
        when(client.openLdapUserProfile()).thenReturn(new OpenLdapUserDto.Profile("cn", "posixAccount"));
        var batch = new LdapImport(new LdapCatalog(client, "openldap"), false);
        var rows = parse(batch, batch.columns() + "\nanna,123,42,/home/anna\nanna,124,42,/other\nbob,1,-1,home");
        assertTrue(batch.submit(rows.getFirst()));
        verify(client).createOpenLdapUser(new OpenLdapUserDto("anna", "anna", null, 123, 42, "/home/anna"));
        assertEquals("directory_import.untracked", rows.getFirst().error);
        assertEquals(0, batch.pending());
        assertFalse(batch.submit(rows.getFirst()));
        assertFalse(rows.get(1).ready());
        assertFalse(rows.get(2).ready());
    }

    @Test
    void inetOrgPersonAndAllGroupSchemas() throws Exception {
        when(client.openLdapUserProfile()).thenReturn(new OpenLdapUserDto.Profile("uid", "inetOrgPerson"));
        var catalog = new LdapCatalog(client, "openldap");
        var users = new LdapImport(catalog, false);
        users.submit(parse(users, "login,commonName,surname\nanna,Anna Doe,Doe").getFirst());
        verify(client).createOpenLdapUser(new OpenLdapUserDto("anna", "Anna Doe", "Doe", null, null, null));
        var groups = new LdapImport(catalog, true);
        var rows = parse(groups, groups.columns() + "\na,groupOfNames,,uid=test\nb,groupOfUniqueNames,,uid=test\nc,posixGroup,21,\nd,groupOfNames,,");
        rows.forEach(groups::submit);
        verify(client).createOpenLdapGroup(new OpenLdapGroupDto("a", OpenLdapGroupDto.Type.NAMES, null, "uid=test"));
        verify(client).createOpenLdapGroup(new OpenLdapGroupDto("b", OpenLdapGroupDto.Type.UNIQUE_NAMES, null, "uid=test"));
        verify(client).createOpenLdapGroup(new OpenLdapGroupDto("c", OpenLdapGroupDto.Type.POSIX, 21, null));
        assertFalse(rows.getLast().ready());
    }

    @Test
    void rollbackChecksIdentityAndSkipsReplacement() throws Exception {
        var batch = new LdapImport(new LdapCatalog(client, "freeipa"), false);
        var rows = parse(batch, "\uFEFFaccountName,firstName,lastName\nanna,Anna,Doe\nbob,Bob,Doe");
        for (var row : rows) {
            when(client.freeIpaUserDetails(row.name)).thenReturn(
                    Map.of("ipauniqueid", List.of(UUID.randomUUID().toString()), "dn", List.of("uid=" + row.name)));
            assertTrue(batch.submit(row));
        }
        when(client.freeIpaUserDetails("bob")).thenReturn(
                Map.of("ipauniqueid", List.of(UUID.randomUUID().toString()), "dn", List.of("uid=bob")));
        batch.rollback();
        verify(client).delete("users", "anna");
        verify(client, never()).delete("users", "bob");
        assertEquals(1, batch.pending());
    }

    @Test
    void rejectsPasswordFilesAndInvalidFreeIpaGids() throws Exception {
        var batch = new LdapImport(new LdapCatalog(client, "freeipa"), true);
        assertThrows(java.io.IOException.class, () -> parse(batch, "name,password\na,ignore"));
        var rows = parse(batch, "name,posix,gidNumber\na,false,2\nb,true,9999999999\nc,false,");
        assertFalse(rows.get(0).ready());
        assertFalse(rows.get(1).ready());
        assertTrue(rows.get(2).ready());
    }
}
