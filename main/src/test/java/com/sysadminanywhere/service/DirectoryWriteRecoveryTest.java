package com.sysadminanywhere.service;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.*;
import static org.junit.jupiter.api.Assertions.*;

class DirectoryWriteRecoveryTest {
    @Test void distinguishesRejectionFromUnknownOutcome() {
        assertFalse(DirectoryWriteRecovery.uncertain(new HttpClientErrorException(HttpStatus.FORBIDDEN)));
        assertFalse(DirectoryWriteRecovery.uncertain(new HttpClientErrorException(HttpStatus.CONFLICT)));
        assertTrue(DirectoryWriteRecovery.uncertain(new ResourceAccessException("EOF")));
        assertTrue(DirectoryWriteRecovery.uncertain(new HttpServerErrorException(HttpStatus.BAD_GATEWAY)));
    }

    @Test void onlyPositiveReadConfirmsVisibility() {
        assertEquals("directory.user_visible", DirectoryWriteRecovery.userMessage(() -> true));
        assertEquals("directory.user_unconfirmed", DirectoryWriteRecovery.userMessage(() -> false));
        assertEquals("directory.user_unconfirmed", DirectoryWriteRecovery.userMessage(() -> {
            throw new ResourceAccessException("offline");
        }));
    }
}
