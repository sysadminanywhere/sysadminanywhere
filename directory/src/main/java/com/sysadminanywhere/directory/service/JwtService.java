package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.security.ServiceJwt;
import com.nimbusds.jwt.JWTClaimsSet;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.Date;
import java.util.List;

@Service
public class JwtService {

    @Value("${app.jwt.secret}")
    private String secret;

    public String generateToken(String username, List<String> roles, String service) {
        return generateToken(username, roles, service, List.of());
    }

    public String generateToken(String username, List<String> roles, String service, List<String> groups) {
        return generateToken(username, roles, service, groups, DirectoryProvider.AD, null);
    }

    public String generateFreeIpaToken(String username, List<String> roles, String service) {
        // FreeIPA memberOf can contain many internal permissions in addition to user groups.
        return generateToken(username, roles, service, List.of(), DirectoryProvider.FREEIPA, null);
    }

    public String generateOpenLdapToken(String username, List<String> roles, String service, String entryId) {
        return generateToken(username, roles, service, List.of(), DirectoryProvider.OPENLDAP, entryId);
    }

    private String generateToken(String username, List<String> roles, String service, List<String> groups,
                                 DirectoryProvider provider, String entryId) {
        return ServiceJwt.sign(secret, new JWTClaimsSet.Builder()
                .subject(username)
                .claim("roles", roles)
                .claim("groups", groups)
                .claim("service", service)
                .claim("directoryProvider", provider.name())
                .claim("directoryEntryId", entryId)
                .issueTime(new Date())
                .expirationTime(new Date(System.currentTimeMillis() + 1000 * 60 * 60))
                .build());
    }

    public String generateApiToken(String username, String tokenId, List<String> scopes, String service, Date expiresAt) {
        return ServiceJwt.sign(secret, new JWTClaimsSet.Builder()
                .jwtID(tokenId)
                .subject(username)
                .claim("tokenType", "api")
                .claim("roles", List.of())
                .claim("scopes", scopes)
                .claim("service", service)
                .issueTime(new Date())
                .expirationTime(expiresAt)
                .build());
    }

    public JwtPrincipal parseAndValidate(String token) {
        var claims = ServiceJwt.verify(secret, token);

        String username = claims.getSubject();
        List<String> roles = ServiceJwt.strings(claims, "roles");
        String service = ServiceJwt.string(claims, "service");
        String tokenType = ServiceJwt.string(claims, "tokenType");
        List<String> scopes = ServiceJwt.strings(claims, "scopes");
        String provider = ServiceJwt.string(claims, "directoryProvider");

        return new JwtPrincipal(username, roles == null ? List.of() : roles, service,
                "api".equals(tokenType), claims.getJWTID(), scopes == null ? List.of() : scopes,
                provider == null ? DirectoryProvider.AD : DirectoryProvider.valueOf(provider),
                ServiceJwt.string(claims, "directoryEntryId"));
    }

    public record JwtPrincipal(String username, List<String> roles, String service,
                               boolean apiToken, String tokenId, List<String> scopes, DirectoryProvider provider, String entryId) {}

}
