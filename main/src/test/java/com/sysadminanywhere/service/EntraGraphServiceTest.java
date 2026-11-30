package com.sysadminanywhere.service;

import org.junit.jupiter.api.Test;

import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

class EntraGraphServiceTest {
    @Test
    void continuationCanOnlyTargetTheOriginalMicrosoftGraphCollection() {
        assertDoesNotThrow(() -> EntraGraphService.validateGraphUri("/users",
                URI.create("https://graph.microsoft.com/v1.0/users?$skiptoken=next%2Bpage")));

        for (String invalid : List.of(
                "http://graph.microsoft.com/v1.0/users",
                "https://different.example/v1.0/users",
                "https://graph.microsoft.com:8443/v1.0/users",
                "https://graph.microsoft.com/v1.0/groups",
                "https://person@graph.microsoft.com/v1.0/users",
                "https://graph.microsoft.com/v1.0/users#other"
        )) {
            assertThrows(IllegalArgumentException.class,
                    () -> EntraGraphService.validateGraphUri("/users", URI.create(invalid)));
        }
    }
}
