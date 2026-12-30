package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import org.apache.directory.api.ldap.model.entry.Entry;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.apache.directory.api.ldap.model.exception.LdapNoPermissionException;
import org.apache.directory.api.ldap.model.name.Dn;
import org.apache.directory.api.ldap.model.message.ModifyDnRequest;
import org.apache.directory.api.ldap.model.message.SearchRequestImpl;
import org.apache.directory.api.ldap.model.message.SearchResultEntry;
import org.apache.directory.api.ldap.model.message.SearchScope;
import org.apache.directory.api.ldap.model.message.ResultCodeEnum;
import org.apache.directory.api.ldap.model.message.ModifyDnRequestImpl;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.server.ResponseStatusException;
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
    private final LdapName ouBase;
    private final LdapName policyBase;
    private final String loginAttribute;
    private final String userObjectClass;
    private final List<Dn> adminGroups;
    private final List<Dn> readerGroups;

    public OpenLdapProfile(@Value("${directory.provider}") DirectoryProvider provider,
                           @Value("${directory.openldap.users-dn}") String users,
                           @Value("${directory.openldap.groups-dn}") String groups,
                           @Value("${directory.openldap.user-rdn}") String userRdn,
                           @Value("${directory.openldap.user-object-class}") String userObjectClass,
                           @Value("${directory.openldap.ou-base-dn}") String ouBase,
                           @Value("${directory.openldap.policy-base-dn}") String policyBase,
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
            this.userObjectClass = switch (userObjectClass.strip().toLowerCase(Locale.ROOT)) {
                case "inetorgperson" -> "inetOrgPerson";
                case "posixaccount" -> "posixAccount";
                default -> throw new IllegalArgumentException("OPENLDAP_USER_OBJECT_CLASS must be inetOrgPerson or posixAccount");
            };
            usersDn = new Dn(users.strip());
            groupsDn = new Dn(groups.strip());
            this.ouBase = ouBase.isBlank() ? null : new LdapName(ouBase.strip());
            this.policyBase = policyBase.isBlank() ? null : new LdapName(policyBase.strip());
            LdapName groupBase = new LdapName(groupsDn.getName());
            this.adminGroups = configuredGroups(adminGroups, groupBase);
            this.readerGroups = configuredGroups(readerGroups, groupBase);
        } else {
            usersDn = null;
            groupsDn = null;
            this.ouBase = null;
            this.policyBase = null;
            loginAttribute = "uid";
            this.userObjectClass = "inetOrgPerson";
            this.adminGroups = List.of();
            this.readerGroups = List.of();
        }
    }

    public boolean enabled() { return usersDn != null; }

    Dn usersDn() { return usersDn; }

    Dn groupsDn() { return groupsDn; }

    String loginAttribute() { return loginAttribute; }
    String userObjectClass() { return userObjectClass; }

    Dn userDn(String login) throws LdapException {
        if (login == null || login.isBlank() || login.length() > 256 || login.chars().anyMatch(Character::isISOControl)) {
            throw new BadCredentialsException("Invalid OpenLDAP login");
        }
        return new Dn(loginAttribute + "=" + Rdn.escapeValue(login) + "," + usersDn);
    }

    Dn groupDn(String group) throws LdapException {
        return new Dn("cn=" + Rdn.escapeValue(group) + "," + groupsDn);
    }

    boolean nested(boolean group) {
        if (ouBase == null) return false;
        try {
            return new LdapName((group ? groupsDn : usersDn).getName()).startsWith(ouBase);
        } catch (InvalidNameException invalid) {
            return false;
        }
    }

    static boolean inOuTree(LdapName name, LdapName base) {
        if (!name.startsWith(base)) return false;
        for (int i = base.size(); i < name.size(); i++) {
            var rdn = name.getRdn(i);
            if (rdn.size() != 1 || !"ou".equalsIgnoreCase(rdn.getType())) return false;
        }
        return true;
    }

    Dn destination(String parent, boolean group) throws Exception {
        if (parent == null || parent.isBlank()) throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing OU");
        if (!nested(group)) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "OU moves are not configured");
        Dn dn = ouParentDn(parent);
        if (!inOuTree(new LdapName(dn.getName()), new LdapName((group ? groupsDn : usersDn).getName()))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Outside the configured entry base");
        }
        return dn;
    }

    // Existing APIs identify entries by login or group name. Never choose the first of several matches.
    Dn resolve(LdapConnection connection, Dn expected, boolean group) throws Exception {
        if (!nested(group)) return expected;
        String attribute = group ? "cn" : loginAttribute;
        String value = new Rdn(expected.getRdn().getName()).getValue().toString();
        String type = group ? "(|(objectClass=groupOfNames)(objectClass=groupOfUniqueNames)(objectClass=posixGroup))"
                : "(objectClass=" + userObjectClass + ")";
        var request = new SearchRequestImpl();
        request.setBase(group ? groupsDn : usersDn);
        request.setScope(SearchScope.SUBTREE);
        request.setFilter("(&" + type + "(" + attribute + "=" + LdapService.escapeFilterValue(value) + "))");
        request.addAttributes("1.1");
        request.setSizeLimit(2);
        request.setTimeLimit(10);
        Dn found = null;
        try (var cursor = connection.search(request)) {
            while (cursor.next()) {
                if (!(cursor.get() instanceof SearchResultEntry result)) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Incomplete LDAP name search");
                }
                Dn candidate = result.getEntry().getDn();
                if (!new Rdn(candidate.getRdn().getName()).equals(new Rdn(expected.getRdn().getName()))) continue;
                if (found != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "Ambiguous LDAP name");
                found = candidate;
            }
            var code = cursor.getSearchResultDone().getLdapResult().getResultCode();
            if (code == ResultCodeEnum.INSUFFICIENT_ACCESS_RIGHTS || code == ResultCodeEnum.NO_SUCH_OBJECT) {
                if (found == null) return expected;
            }
            if (code != ResultCodeEnum.SUCCESS) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Incomplete LDAP name search");
            }
        }
        return found == null ? expected : found;
    }

    void requireUnprotectedGroup(Dn dn) {
        try {
            var name = new LdapName(dn.getName());
            for (var roleGroups : List.of(adminGroups, readerGroups)) {
                for (Dn group : roleGroups) {
                    if (name.equals(new LdapName(group.getName()))) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT, "The group is configured for an application role");
                    }
                }
            }
        } catch (InvalidNameException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OpenLDAP group DN", exception);
        }
    }

    String accountName(Entry account) throws InvalidNameException {
        if (!objectClass(account, userObjectClass)) {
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

    boolean hasPolicyBase() {
        return policyBase != null;
    }

    String configuredOuBaseDn() {
        return ouBase == null ? null : ouBase.toString();
    }

    Dn policyBaseDn() throws LdapException {
        if (policyBase == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "OpenLDAP password policy base is not configured");
        }
        return new Dn(policyBase.toString());
    }

    Dn assignablePolicyDn(String value) throws LdapException {
        policyBaseDn();
        if (value.isBlank() || value.length() > 4096 || value.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid password policy DN");
        }
        try {
            var name = new LdapName(value);
            if (name.size() != policyBase.size() + 1 || !name.startsWith(policyBase)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Password policy is outside the configured base");
            }
            return new Dn(name.toString());
        } catch (InvalidNameException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid password policy DN", exception);
        }
    }

    String ouBaseDn() {
        if (ouBase == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "OpenLDAP OU base is not configured");
        }
        return ouBase.toString();
    }

    Dn ouDn(String parentDn, String name) throws LdapException {
        return new Dn("ou=" + Rdn.escapeValue(name) + "," + ouParentDn(parentDn));
    }

    Dn ouParentDn(String parentDn) throws LdapException {
        ouBaseDn();
        if (parentDn != null && (parentDn.length() > 4096 || parentDn.chars().anyMatch(Character::isISOControl))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OU parent DN");
        }
        try {
            var parent = parentDn == null || parentDn.isBlank() ? ouBase : new LdapName(parentDn);
            if (!parent.startsWith(ouBase)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "OU parent is outside the configured base");
            }
            return new Dn(parent.toString());
        } catch (InvalidNameException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OU parent DN", exception);
        }
    }

    Dn managedOuDn(String unitDn) throws LdapException {
        var dn = ouParentDn(unitDn);
        if (dn.size() <= ouBase.size() || !"ou".equalsIgnoreCase(dn.getRdn().getType()) || dn.getRdn().size() != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Specify an OU below the configured base");
        }
        return dn;
    }

    Dn removableOuDn(String unitDn) throws LdapException {
        var source = managedOuDn(unitDn);
        try {
            var name = new LdapName(source.getName());
            if (new LdapName(usersDn.getName()).startsWith(name) || new LdapName(groupsDn.getName()).startsWith(name)
                    || (policyBase != null && policyBase.startsWith(name))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "The OU contains a configured directory base");
            }
            return source;
        } catch (InvalidNameException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OU DN", exception);
        }
    }

    ModifyDnRequest relocateOu(String sourceDn, String parentDn, String name) throws LdapException {
        var source = removableOuDn(sourceDn);
        var parent = parentDn == null || parentDn.isBlank() ? source.getParent() : ouParentDn(parentDn);
        try {
            if (new LdapName(parent.getName()).startsWith(new LdapName(source.getName()))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An OU cannot move under itself");
            }
        } catch (InvalidNameException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OU DN", exception);
        }
        var target = new Dn("ou=" + Rdn.escapeValue(name) + "," + parent);
        var request = new ModifyDnRequestImpl();
        request.setName(source);
        request.setNewRdn(target.getRdn());
        request.setDeleteOldRdn(true);
        if (!source.getParent().equals(parent)) request.setNewSuperior(parent);
        return request;
    }

    String userMembershipValue(String attribute, Entry user) throws LdapException {
        if (!objectClass(user, userObjectClass)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP user is missing or not visible");
        }
        if ("memberUid".equals(attribute)) {
            var uid = user.get("uid");
            if (uid == null || uid.size() != 1) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "POSIX membership requires a single visible uid");
            }
            return validateGroupMember(attribute, uid.getString(), true);
        }
        return validateGroupMember(attribute, user.getDn().getName(), true);
    }

    String validateGroupMember(String attribute, String member, boolean add) {
        if (member == null || member.isBlank() || member.length() > 2048 || member.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid LDAP member");
        }
        // Removing the original value also supports legacy members outside the configured bases.
        if (!add) return member;
        if ("memberUid".equals(attribute)) {
            if (member.length() <= 256 && !member.contains("=") && !member.contains(",")) return member;
        } else {
            try {
                LdapName name = new LdapName(member);
                var people = new LdapName(usersDn.getName());
                var groups = new LdapName(groupsDn.getName());
                if ((nested(false) && isMemberDn(name, people, loginAttribute))
                        || (nested(true) && isMemberDn(name, groups, "cn"))
                        || (name.startsWith(people) && name.size() == people.size() + 1)
                        || (name.startsWith(groups) && name.size() == groups.size() + 1)) return name.toString();
            } catch (InvalidNameException exception) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid LDAP member DN", exception);
            }
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Member must match the group schema and configured bases");
    }

    private static boolean isMemberDn(LdapName name, LdapName base, String attribute) {
        if (name.size() <= base.size()) return false;
        var leaf = name.getRdn(name.size() - 1);
        return leaf.size() == 1 && attribute.equalsIgnoreCase(leaf.getType())
                && inOuTree((LdapName) name.getPrefix(name.size() - 1), base);
    }

    static String catalogMemberAttribute(Entry group) {
        for (var type : OpenLdapGroupDto.Type.values()) {
            if (objectClass(group, type.objectClass())) return type.memberAttribute();
        }
        return null;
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
