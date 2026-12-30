package com.sysadminanywhere.common.security;

import com.nimbusds.jwt.JWTClaimsSet;
import org.junit.jupiter.api.Test;

import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ServiceJwtTest {
    private static final String SECRET = "fixture-key-0123456789-0123456789-0123456789";

    @Test
    void acceptsLegacySessionButRejectsWrongSignature() {
        // Synthetic JJWT 0.13.0 HS256 fixture with expiration in 2100.
        String encoded = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiJjb21wYXQiLCJyb2xlcyI6WyJST0xFX1JFQURFUiJdLCJzZXJ2aWNlIjoibWFpbiIsImV4cCI6NDEwMjQ0NDgwMH0.4aZW6bPytGOmLBuW5EBeshuTAYVRBRfLIudMy4aObVU";
        var claims = ServiceJwt.verify(SECRET, encoded);
        assertEquals("compat", claims.getSubject());
        assertEquals("main", ServiceJwt.string(claims, "service"));
        assertEquals(List.of("ROLE_READER"), ServiceJwt.strings(claims, "roles"));
        assertThrows(SecurityException.class, () -> ServiceJwt.verify(SECRET + "-other", encoded));
    }

    @Test
    void rejectsExpiredPrematureAndUnboundedTokens() {
        for (var claims : List.of(new JWTClaimsSet.Builder().expirationTime(new Date(0)).build(),
                new JWTClaimsSet.Builder().notBeforeTime(new Date(System.currentTimeMillis() + 60_000))
                        .expirationTime(new Date(System.currentTimeMillis() + 120_000)).build(),
                new JWTClaimsSet.Builder().subject("no-expiry").build())) {
            var token = ServiceJwt.sign(SECRET, claims);
            assertThrows(SecurityException.class, () -> ServiceJwt.verify(SECRET, token));
        }
    }
}
