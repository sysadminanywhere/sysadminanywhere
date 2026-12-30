package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.OpenLdapMembershipDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapMembershipDto.Member;
import com.sysadminanywhere.common.directory.dto.OpenLdapMembershipDto.Type;
import org.apache.directory.api.ldap.model.entry.Entry;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.apache.directory.api.ldap.model.exception.LdapNoPermissionException;
import org.apache.directory.api.ldap.model.name.Dn;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import javax.naming.InvalidNameException;
import javax.naming.ldap.LdapName;
import java.util.ArrayDeque;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;

@Service
public class OpenLdapMembershipService {
    private static final int LOOKUP_LIMIT = 100;
    private static final int ASSIGNMENT_LIMIT = 1000;

    private final OpenLdapProfile profile;
    private final LdapService ldap;

    public OpenLdapMembershipService(OpenLdapProfile profile, LdapService ldap) {
        this.profile = profile;
        this.ldap = ldap;
    }

    public OpenLdapMembershipDto effectiveMembers(String group) throws LdapException {
        if (!profile.enabled()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "OpenLDAP is unavailable");
        if (group.isBlank() || group.length() > 255 || group.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OpenLDAP group name");
        }
        var root = profile.groupDn(group);
        return ldap.executeAsCatalogUser(connection -> readEffectiveMembers(connection, profile.resolve(connection, root, true)));
    }

    OpenLdapMembershipDto readEffectiveMembers(LdapConnection connection, Dn root)
            throws LdapException, InvalidNameException {
        var people = new LdapName(profile.usersDn().getName());
        var groups = new LdapName(profile.groupsDn().getName());
        var first = lookup(connection, root);
        if (OpenLdapProfile.catalogMemberAttribute(first) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP group not found");
        }

        var pending = new ArrayDeque<Entry>();
        pending.add(first);
        var visited = new HashSet<LdapName>();
        visited.add(new LdapName(root.getName()));
        var members = new LinkedHashSet<Member>();
        boolean partial = false;
        int lookups = 1;
        int assignments = 0;
        traversal:
        while (!pending.isEmpty()) {
            Entry group = pending.remove();
            String attribute = OpenLdapProfile.catalogMemberAttribute(group);
            var values = group.get(attribute);
            if (values == null || values.size() == 0) {
                // A missing mandatory DN attribute may have been hidden by ACLs.
                partial |= !"memberUid".equals(attribute);
                continue;
            }

            for (var raw : values) {
                if (++assignments > ASSIGNMENT_LIMIT) {
                    partial = true;
                    break traversal;
                }
                String value = raw.getString();
                if ("memberUid".equals(attribute)) {
                    members.add(new Member(value, Type.UID));
                    continue;
                }

                LdapName name;
                try {
                    name = new LdapName(value);
                } catch (InvalidNameException exception) {
                    partial = true;
                    continue;
                }
                boolean isUserDn = isCatalogChild(name, people, false);
                boolean isGroupDn = isCatalogChild(name, groups, true);
                if (!isUserDn && !isGroupDn) {
                    partial = true;
                    continue;
                }
                if (!visited.add(name)) continue;
                if (++lookups > LOOKUP_LIMIT) {
                    partial = true;
                    break traversal;
                }
                Entry target = lookup(connection, new Dn(name.toString()));
                if (isGroupDn && OpenLdapProfile.catalogMemberAttribute(target) != null) {
                    pending.add(target);
                } else if (isUserDn && OpenLdapProfile.objectClass(target, profile.userObjectClass())) {
                    members.add(new Member(target.getDn().getName(), Type.DN));
                } else {
                    partial = true;
                }
            }
        }

        var sorted = members.stream()
                .sorted(Comparator.comparing(Member::value, String.CASE_INSENSITIVE_ORDER).thenComparing(Member::type))
                .toList();
        return new OpenLdapMembershipDto(sorted, partial);
    }

    private boolean isCatalogChild(LdapName name, LdapName parent, boolean group) {
        return name.size() > parent.size() && (profile.nested(group) || name.size() == parent.size() + 1)
                && OpenLdapProfile.inOuTree((LdapName) name.getPrefix(name.size() - 1), parent);
    }

    private static Entry lookup(LdapConnection connection, Dn dn) throws LdapException {
        try {
            return connection.lookup(dn, "objectClass", "member", "uniqueMember", "memberUid");
        } catch (LdapNoPermissionException exception) {
            return null;
        }
    }
}
