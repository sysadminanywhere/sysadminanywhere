package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import org.apache.directory.api.ldap.model.entry.Entry;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.apache.directory.api.ldap.model.exception.LdapNoPermissionException;
import org.apache.directory.api.ldap.model.name.Dn;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.stereotype.Component;

import javax.naming.InvalidNameException;
import javax.naming.ldap.LdapName;
import javax.naming.ldap.Rdn;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Component
public final class OpenLdapProfile {
    private final Dn usersDn;
    private final Dn groupsDn;
    private final String loginAttribute;
    private final List<Dn> adminGroups;
    private final List<Dn> readerGroups;

    public OpenLdapProfile(@Value("${directory.provider}") DirectoryProvider provider,
                           @Value("${directory.openldap.users-dn}") String users,
                           @Value("${directory.openldap.groups-dn}") String groups,
                           @Value("${directory.openldap.user-rdn}") String userRdn,
                           @Value("${directory.authorization.admin-group-dns:}") String adminGroups,
                           @Value("${directory.openldap.reader-group-dns}") String readerGroups,
                           @Value("${ldap.host.use.ssl:false}") boolean useSsl,
                           @Value("${ldap.host.verify-certificate:false}") boolean verifyCertificate)
            throws LdapException, InvalidNameException {
        if (provider == DirectoryProvider.OPENLDAP) {
            if (users.isBlank() || groups.isBlank() || !useSsl || !verifyCertificate) {
                throw new IllegalArgumentException("OpenLDAP requires user and group bases and verified LDAPS");
            }
            loginAttribute = userRdn.strip().toLowerCase(Locale.ROOT);
            if (!List.of("uid", "cn").contains(loginAttribute)) {
                throw new IllegalArgumentException("OPENLDAP_USER_RDN must be uid or cn");
            }
            usersDn = new Dn(users.strip());
            groupsDn = new Dn(groups.strip());
            LdapName groupBase = new LdapName(groupsDn.getName());
            this.adminGroups = configuredGroups(adminGroups, groupBase);
            this.readerGroups = configuredGroups(readerGroups, groupBase);
        } else {
            usersDn = null;
            groupsDn = null;
            loginAttribute = "uid";
            this.adminGroups = List.of();
            this.readerGroups = List.of();
        }
    }

    public boolean enabled() { return usersDn != null; }

    Dn usersDn() { return usersDn; }

    Dn groupsDn() { return groupsDn; }

    String loginAttribute() { return loginAttribute; }

    Dn userDn(String login) throws LdapException {
        if (login == null || login.isBlank() || login.length() > 256 || login.chars().anyMatch(Character::isISOControl)) {
            throw new BadCredentialsException("Invalid OpenLDAP login");
        }
        return new Dn(loginAttribute + "=" + Rdn.escapeValue(login) + "," + usersDn);
    }

    Dn groupDn(String group) throws LdapException {
        return new Dn("cn=" + Rdn.escapeValue(group) + "," + groupsDn);
    }

    String accountName(Entry account) throws InvalidNameException {
        if (!objectClass(account, "inetOrgPerson")) {
            throw new BadCredentialsException("OpenLDAP account was not found");
        }
        LdapName dn = new LdapName(account.getDn().getName());
        Rdn rdn = dn.getRdn(dn.size() - 1);
        if (rdn.size() != 1 || !loginAttribute.equalsIgnoreCase(rdn.getType())
                || !(rdn.getValue() instanceof String username)) {
            throw new BadCredentialsException("Invalid OpenLDAP account DN");
        }
        return username;
    }

    List<String> roles(LdapConnection connection, Dn user) throws LdapException {
        if (memberOf(connection, user, adminGroups)) return List.of("ROLE_READER", "ROLE_ADMIN");
        if (readerGroups.isEmpty() || memberOf(connection, user, readerGroups)) return List.of("ROLE_READER");
        throw new BadCredentialsException("OpenLDAP account has no application role");
    }

    private boolean memberOf(LdapConnection connection, Dn user, List<Dn> groups) throws LdapException {
        for (Dn group : groups) {
            try {
                Entry entry = connection.lookup(group, "objectClass");
                if (objectClass(entry, "groupOfNames") && connection.compare(group, "member", user.getName())) return true;
            } catch (LdapNoPermissionException ignored) {
                // An unreadable or non-comparable group cannot grant a role.
            }
        }
        return false;
    }

    static boolean objectClass(Entry entry, String type) {
        if (entry == null || entry.get("objectClass") == null) return false;
        for (var value : entry.get("objectClass")) {
            if (type.equalsIgnoreCase(value.getString())) return true;
        }
        return false;
    }

    private static List<Dn> configuredGroups(String config, LdapName base) throws LdapException, InvalidNameException {
        List<Dn> result = new ArrayList<>();
        for (String value : config.split(";")) {
            if (value.isBlank()) continue;
            LdapName name = new LdapName(value.strip());
            if (name.size() != base.size() + 1 || !name.startsWith(base)
                    || name.getRdn(name.size() - 1).size() != 1
                    || !"cn".equalsIgnoreCase(name.getRdn(name.size() - 1).getType())) {
                throw new IllegalArgumentException("OpenLDAP role group must be a direct group under OPENLDAP_GROUPS_DN");
            }
            result.add(new Dn(name.toString()));
        }
        return List.copyOf(result);
    }
}
