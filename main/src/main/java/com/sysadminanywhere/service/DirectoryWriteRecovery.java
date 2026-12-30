package com.sysadminanywhere.service;

import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.util.function.BooleanSupplier;

/** A read can confirm current state, never which request caused it. */
public final class DirectoryWriteRecovery {
    private DirectoryWriteRecovery() {}

    public static boolean uncertain(Exception failure) {
        if (failure instanceof RestClientResponseException response) {
            return response.getStatusCode().is5xxServerError() || response.getStatusCode().value() == 408;
        }
        return failure instanceof RestClientException;
    }

    public static String userMessage(BooleanSupplier visible) {
        try {
            if (visible.getAsBoolean()) return "directory.user_visible";
        } catch (RestClientException ignored) {
            // A failed read does not prove that the account is absent.
        }
        return "directory.user_unconfirmed";
    }
}
