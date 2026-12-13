package com.sysadminanywhere.directory.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ComputersAccountStatusTest {
    @Test
    void togglesOnlyTheDisabledFlag() {
        assertEquals(4098, ComputersService.withAccountDisabled(4096, true));
        assertEquals(4098, ComputersService.withAccountDisabled(4098, true));
        assertEquals(4096, ComputersService.withAccountDisabled(4098, false));
    }
}
