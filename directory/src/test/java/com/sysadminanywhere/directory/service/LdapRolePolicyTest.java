package com.sysadminanywhere.directory.service;

import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.BadCredentialsException;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class LdapRolePolicyTest {
    private static final String BASE_DN = "DC=example,DC=com";

    @Test
    void ordinaryAccountHasReadOnlyRole() {
        LdapRolePolicy policy = new LdapRolePolicy("", "", "");
        assertEquals(List.of("ROLE_READER"), policy.roles("alice", List.of(), BASE_DN));
    }

    @Test
    void directDomainAdminMembershipGrantsAdmin() {
        LdapRolePolicy policy = new LdapRolePolicy("", "", "");
        assertEquals(List.of("ROLE_READER", "ROLE_ADMIN"), policy.roles("alice",
                List.of("cn=domain admins,cn=users,dc=EXAMPLE,dc=COM"), BASE_DN));
    }

    @Test
    void matchingNameInDifferentContainerDoesNotGrantAdmin() {
        LdapRolePolicy policy = new LdapRolePolicy("", "", "");
        assertEquals(List.of("ROLE_READER"), policy.roles("alice",
                List.of("CN=Domain Admins,OU=Other," + BASE_DN), BASE_DN));
    }

    @Test
    void configuredGroupAndUserNamesAreExact() {
        LdapRolePolicy policy = new LdapRolePolicy("CN=Operators,OU=Groups," + BASE_DN,
                "DOMAIN\\backup", "");
        assertEquals(List.of("ROLE_READER", "ROLE_ADMIN"), policy.roles("DOMAIN\\BACKUP", List.of(), BASE_DN));
        assertEquals(List.of("ROLE_READER", "ROLE_ADMIN"), policy.roles("alice",
                List.of("CN=Operators,OU=Groups," + BASE_DN), BASE_DN));
        assertEquals(List.of("ROLE_READER"), policy.roles("backup", List.of(), BASE_DN));
    }

    @Test
    void wmiReaderCannotBecomeAdmin() {
        LdapRolePolicy policy = new LdapRolePolicy("", "", "readonly");
        assertEquals(List.of("ROLE_READER", "ROLE_WMI_READER"), policy.roles("READONLY", List.of(), BASE_DN));
    }

    @Test
    void freeIpaUsesGroupMembershipForAdministratorRole() {
        LdapRolePolicy policy = new LdapRolePolicy("", "alice", "alice");
        String administrators = "cn=sysadminanywhere-admins,cn=groups,cn=accounts," + BASE_DN;

        assertEquals(List.of("ROLE_READER"), policy.freeIpaRoles(List.of(), administrators, ""));
        assertEquals(List.of("ROLE_READER", "ROLE_ADMIN"),
                policy.freeIpaRoles(List.of(administrators), administrators, ""));
    }

    @Test
    void freeIpaReaderGroupRestrictionAllowsAdministratorsAndReadersOnly() {
        String administrators = "cn=delegated-admins,cn=groups,cn=accounts," + BASE_DN;
        String readers = "cn=directory-readers,cn=groups,cn=accounts," + BASE_DN;
        String defaultAdmin = "cn=sysadminanywhere-admins,cn=groups,cn=accounts," + BASE_DN;
        LdapRolePolicy policy = new LdapRolePolicy(administrators, "", "");

        assertEquals(List.of("ROLE_READER"), policy.freeIpaRoles(List.of(readers), defaultAdmin, readers));
        assertEquals(List.of("ROLE_READER", "ROLE_ADMIN"),
                policy.freeIpaRoles(List.of(administrators), defaultAdmin, readers));
        assertThrows(BadCredentialsException.class,
                () -> policy.freeIpaRoles(List.of(defaultAdmin), defaultAdmin, readers));
    }
}
