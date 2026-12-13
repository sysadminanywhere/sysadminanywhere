package com.sysadminanywhere.directory.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LdapCatalogAccountStateTest {
    @Test
    void preservesUnknownOrUnreadableAccountLock() {
        assertNull(LdapCatalogService.accountDisabled(null));
        assertNull(LdapCatalogService.accountDisabled(""));
        assertNull(LdapCatalogService.accountDisabled("unexpected"));
        assertEquals(Boolean.FALSE, LdapCatalogService.accountDisabled("FALSE"));
        assertEquals(Boolean.TRUE, LdapCatalogService.accountDisabled("true"));
    }
}
