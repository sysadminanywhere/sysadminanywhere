package com.sysadminanywhere.common.security;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jose.crypto.MACVerifier;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;

import java.nio.charset.StandardCharsets;
import java.text.ParseException;
import java.util.Date;
import java.util.List;

/** Shared format for internal session and API tokens, independent of external identity providers. */
public final class ServiceJwt {
    private ServiceJwt() {}

    public static String sign(String secret, JWTClaimsSet claims) {
        try {
            var token = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
            token.sign(new MACSigner(secret.getBytes(StandardCharsets.UTF_8)));
            return token.serialize();
        } catch (JOSEException e) {
            throw new IllegalStateException("Cannot sign service token", e);
        }
    }

    public static JWTClaimsSet verify(String secret, String encoded) {
        try {
            var token = SignedJWT.parse(encoded);
            if (!JWSAlgorithm.HS256.equals(token.getHeader().getAlgorithm())
                    || !token.verify(new MACVerifier(secret.getBytes(StandardCharsets.UTF_8)))) {
                throw new SecurityException("Invalid service token signature");
            }
            var claims = token.getJWTClaimsSet();
            var now = new Date();
            if (claims.getExpirationTime() == null || !claims.getExpirationTime().after(now)
                    || (claims.getNotBeforeTime() != null && claims.getNotBeforeTime().after(now))) {
                throw new SecurityException("Service token outside validity period");
            }
            return claims;
        } catch (ParseException | JOSEException e) {
            throw new SecurityException("Invalid service token", e);
        }
    }

    public static String string(JWTClaimsSet claims, String name) {
        try {
            return claims.getStringClaim(name);
        } catch (ParseException e) {
            throw new SecurityException("Invalid service token claim", e);
        }
    }

    public static List<String> strings(JWTClaimsSet claims, String name) {
        try {
            return claims.getStringListClaim(name);
        } catch (ParseException e) {
            throw new SecurityException("Invalid service token list", e);
        }
    }
}
