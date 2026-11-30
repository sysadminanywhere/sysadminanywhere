package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import org.apache.directory.api.ldap.model.exception.LdapInvalidDnException;
import org.apache.directory.api.ldap.model.name.Dn;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;

import javax.naming.ldap.Rdn;
import java.util.Locale;

@Component
public final class FreeIpaProfile {
    private final Dn baseDn;
    private final Dn usersDn;
    private final Dn groupsDn;

    public FreeIpaProfile(@Value("${directory.provider}") DirectoryProvider provider,
                          @Value("${directory.freeipa.base-dn}") String configuredBaseDn,
                          @Value("${ldap.host.use.ssl:false}") boolean useSsl,
                          @Value("${ldap.host.verify-certificate:false}") boolean verifyCertificate)
            throws LdapInvalidDnException {
        if (provider == DirectoryProvider.FREEIPA) {
            if (configuredBaseDn.isBlank() || !useSsl || !verifyCertificate) {
                throw new IllegalArgumentException(
                        "FreeIPA requires FREEIPA_BASE_DN, LDAP_USE_SSL=true and LDAP_VERIFY_CERTIFICATE=true");
            }
            baseDn = new Dn(configuredBaseDn);
            usersDn = new Dn("cn=users,cn=accounts," + baseDn);
            groupsDn = new Dn("cn=groups,cn=accounts," + baseDn);
        } else {
            baseDn = null;
            usersDn = null;
            groupsDn = null;
        }
    }

    public boolean enabled() {
        return baseDn != null;
    }

    Dn baseDn() {
        return baseDn;
    }

    Dn usersDn() {
        return usersDn;
    }

    Dn groupsDn() {
        return groupsDn;
    }

    String username(String login) {
        String username = login.toLowerCase(Locale.ROOT);
        // Accept a FreeIPA uid only. The bind always targets an active user in this realm.
        if (username.length() > 255 || !username.matches("(?![0-9]+$)[a-z0-9_.][a-z0-9_.-]*\\$?")) {
            throw new BadCredentialsException("Invalid FreeIPA login");
        }
        return username;
    }

    Dn userDn(String username) throws LdapInvalidDnException {
        return new Dn("uid=" + Rdn.escapeValue(username) + "," + usersDn);
    }

    Dn groupDn(String group) throws LdapInvalidDnException {
        return new Dn("cn=" + Rdn.escapeValue(group) + "," + groupsDn);
    }
}
