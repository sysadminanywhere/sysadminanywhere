package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapSchemaDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import org.apache.directory.api.ldap.model.entry.Attribute;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.apache.directory.api.ldap.model.entry.DefaultModification;
import org.apache.directory.api.ldap.model.entry.ModificationOperation;
import org.apache.directory.api.ldap.model.entry.Entry;
import org.apache.directory.api.ldap.model.entry.Value;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.apache.directory.api.ldap.model.message.AddRequestImpl;
import org.apache.directory.api.ldap.model.message.ModifyRequestImpl;
import org.apache.directory.api.ldap.model.message.ResultCodeEnum;
import org.apache.directory.api.ldap.model.message.SearchRequest;
import org.apache.directory.api.ldap.model.message.SearchRequestImpl;
import org.apache.directory.api.ldap.model.message.SearchResultEntry;
import org.apache.directory.api.ldap.model.message.SearchScope;
import org.apache.directory.api.ldap.model.name.Dn;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class LdapCatalogService {
    private static final int SEARCH_LIMIT = 100;

    private final FreeIpaProfile freeIpa;
    private final OpenLdapProfile openLdap;
    private final LdapService ldapService;

    public LdapCatalogService(FreeIpaProfile freeIpa, OpenLdapProfile openLdap, LdapService ldapService) {
        this.freeIpa = freeIpa;
        this.openLdap = openLdap;
        this.ldapService = ldapService;
    }

    public OpenLdapSchemaDto openLdapSchema() {
        if (!openLdap.enabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "OpenLDAP schema is unavailable");
        }
        return ldapService.executeAsCatalogUser(connection -> {
            Entry groupBase = connection.lookup(openLdap.groupsDn(), "subschemaSubentry");
            String schemaDn = groupBase == null ? "" : text(groupBase, "subschemaSubentry");
            if (!schemaDn.isBlank()) {
                try (var cursor = connection.search(new Dn(schemaDn), "(objectClass=subschema)", SearchScope.OBJECT,
                        "objectClasses", "attributeTypes")) {
                    if (cursor.next()) {
                        Entry schema = cursor.get();
                        var objectClasses = attributeValues(schema.get("objectClasses"));
                        var attributeTypes = attributeValues(schema.get("attributeTypes"));
                        if (!objectClasses.isEmpty() || !attributeTypes.isEmpty()) {
                            return new OpenLdapSchemaDto(schemaDn, objectClasses, attributeTypes);
                        }
                    }
                }
            }
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "OpenLDAP schema is unavailable");
        });
    }

    public DirectorySearchResult users(String query) {
        String term = searchTerm(query);
        String objectClass = openLdap.enabled() ? openLdap.userObjectClass() : "posixAccount";
        String login = openLdap.enabled() ? openLdap.loginAttribute() : "uid";
        String filter = "(&(objectClass=" + objectClass + ")(|(" + login + "=" + term + ")(cn=" + term
                + ")(mail=" + term + ")))";
        return search(openLdap.enabled() ? openLdap.usersDn() : freeIpa.usersDn(), filter, login, "cn", "mail",
                freeIpa.enabled());
    }

    public DirectorySearchResult groups(String query) {
        String term = searchTerm(query);
        String groupClass = openLdap.enabled()
                ? "(|(objectClass=groupOfNames)(objectClass=groupOfUniqueNames)(objectClass=posixGroup))"
                : "(objectClass=groupOfNames)";
        String filter = "(&" + groupClass + "(|(cn=" + term + ")(description=" + term + ")))";
        return search(openLdap.enabled() ? openLdap.groupsDn() : freeIpa.groupsDn(), filter,
                "cn", "cn", "description", false);
    }

    public List<String> groupMembers(String group) {
        return ldapService.executeAsCatalogUser(connection -> {
            Dn dn = openLdap.enabled() ? openLdap.groupDn(group) : freeIpa.groupDn(group);
            Entry entry = openLdap.enabled()
                    ? connection.lookup(dn, "objectClass", "member", "uniqueMember", "memberUid")
                    : connection.lookup(dn, "member", "objectClass");
            String memberAttribute = openLdap.enabled() ? OpenLdapProfile.catalogMemberAttribute(entry) : "member";
            if (entry == null || memberAttribute == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP group not found");
            }
            return attributeValues(entry.get(memberAttribute));
        });
    }

    public void createOpenLdapGroup(OpenLdapGroupDto group) throws LdapException {
        ensureOpenLdap();
        addOpenLdapEntry(newOpenLdapGroupEntry(group));
    }

    public OpenLdapUserDto.Profile openLdapUserProfile() {
        ensureOpenLdap();
        return new OpenLdapUserDto.Profile(openLdap.loginAttribute(), openLdap.userObjectClass());
    }

    public void createOpenLdapUser(OpenLdapUserDto user) throws LdapException {
        ensureOpenLdap();
        addOpenLdapEntry(newOpenLdapUserEntry(user));
    }

    private void addOpenLdapEntry(Entry entry) {
        ldapService.executeAsCatalogUser(connection -> {
            var request = new AddRequestImpl();
            request.setEntry(entry);
            var code = connection.add(request).getLdapResult().getResultCode();
            if (code == ResultCodeEnum.SUCCESS) return null;
            throw switch (code) {
                case INSUFFICIENT_ACCESS_RIGHTS -> new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied entry creation");
                case NO_SUCH_OBJECT -> new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP parent entry not found");
                case ENTRY_ALREADY_EXISTS, OBJECT_CLASS_VIOLATION, CONSTRAINT_VIOLATION ->
                        new ResponseStatusException(HttpStatus.CONFLICT, "The entry already exists or violates its schema");
                case INVALID_ATTRIBUTE_SYNTAX -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid LDAP attribute");
                default -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not create the entry");
            };
        });
    }

    Entry newOpenLdapUserEntry(OpenLdapUserDto user) throws LdapException {
        if (!validUserField(user.login(), 256) || !validUserField(user.commonName(), 256)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Login and common name are required");
        }
        if ("cn".equals(openLdap.loginAttribute()) && !user.login().equals(user.commonName())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Login and common name must match for cn RDN");
        }
        var entry = new DefaultEntry(openLdap.userDn(user.login()));
        entry.add("uid", user.login());
        entry.add("cn", user.commonName());
        if ("posixAccount".equals(openLdap.userObjectClass())) {
            if (user.uidNumber() == null || user.uidNumber() < 0 || user.gidNumber() == null || user.gidNumber() < 0
                    || !validUserField(user.homeDirectory(), 1024) || !user.homeDirectory().startsWith("/")
                    || user.surname() != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "POSIX users require UID, GID and an absolute home directory");
            }
            entry.add("objectClass", "top", "account", "posixAccount");
            entry.add("uidNumber", user.uidNumber().toString());
            entry.add("gidNumber", user.gidNumber().toString());
            entry.add("homeDirectory", user.homeDirectory());
        } else {
            if (!validUserField(user.surname(), 256) || user.uidNumber() != null || user.gidNumber() != null
                    || user.homeDirectory() != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "inetOrgPerson users require a surname");
            }
            entry.add("objectClass", "top", "inetOrgPerson");
            entry.add("sn", user.surname());
        }
        return entry;
    }

    private static boolean validUserField(String value, int maxLength) {
        return value != null && !value.isBlank() && value.length() <= maxLength
                && value.chars().noneMatch(Character::isISOControl);
    }

    Entry newOpenLdapGroupEntry(OpenLdapGroupDto group) throws LdapException {
        validateOpenLdapGroupName(group.name());
        var type = group.type();
        if (type == null || (type == OpenLdapGroupDto.Type.POSIX
                ? group.gidNumber() == null || group.gidNumber() < 0 : group.gidNumber() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Select a group type and provide a GID for POSIX groups");
        }

        Dn dn = openLdap.groupDn(group.name());
        var entry = new DefaultEntry(dn);
        entry.add("objectClass", "top", type.objectClass());
        entry.add("cn", group.name());
        if (type == OpenLdapGroupDto.Type.POSIX) entry.add("gidNumber", group.gidNumber().toString());
        if (type != OpenLdapGroupDto.Type.POSIX || group.initialMember() != null) {
            String member = openLdap.validateGroupMember(type.memberAttribute(), group.initialMember(), true);
            if (type != OpenLdapGroupDto.Type.POSIX && dn.equals(new Dn(member))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A group cannot contain itself");
            }
            entry.add(type.memberAttribute(), member);
        }
        return entry;
    }

    public void changeOpenLdapGroupMember(String group, String member, boolean add) {
        ensureOpenLdap();
        validateOpenLdapGroupName(group);
        ldapService.executeAsCatalogUser(connection -> {
            Dn groupDn = openLdap.groupDn(group);
            var entry = connection.lookup(groupDn, "objectClass");
            String attribute = OpenLdapProfile.catalogMemberAttribute(entry);
            if (attribute == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP group not found");
            }
            String value = openLdap.validateGroupMember(attribute, member, add);
            if (add && !attribute.equals("memberUid") && groupDn.equals(new Dn(value))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A group cannot contain itself");
            }
            var operation = add ? ModificationOperation.ADD_ATTRIBUTE : ModificationOperation.REMOVE_ATTRIBUTE;
            var request = new ModifyRequestImpl();
            request.setName(groupDn);
            request.addModification(new DefaultModification(operation, attribute, value));
            var code = connection.modify(request).getLdapResult().getResultCode();
            if (code == ResultCodeEnum.SUCCESS
                    || (add && code == ResultCodeEnum.ATTRIBUTE_OR_VALUE_EXISTS)
                    || (!add && code == ResultCodeEnum.NO_SUCH_ATTRIBUTE)) {
                return null;
            }
            throw switch (code) {
                case INSUFFICIENT_ACCESS_RIGHTS -> new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied the membership change");
                case NO_SUCH_OBJECT -> new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP group not found");
                case OBJECT_CLASS_VIOLATION, CONSTRAINT_VIOLATION ->
                        new ResponseStatusException(HttpStatus.CONFLICT, "The group schema rejected the membership change");
                case INVALID_ATTRIBUTE_SYNTAX -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid LDAP member");
                default -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not complete the membership change");
            };
        });
    }

    private void ensureOpenLdap() {
        if (!openLdap.enabled()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "OpenLDAP is unavailable");
        }
    }

    private static void validateOpenLdapGroupName(String group) {
        if (group == null || group.isBlank() || group.length() > 255 || group.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OpenLDAP group name");
        }
    }

    private DirectorySearchResult search(Dn base, String filter, String name, String displayName, String detail, boolean account) {
        return ldapService.executeAsCatalogUser(connection -> {
            SearchRequest request = new SearchRequestImpl();
            request.setBase(base);
            request.setScope(SearchScope.ONELEVEL);
            request.setFilter(filter);
            request.setSizeLimit(SEARCH_LIMIT + 1L);
            request.setTimeLimit(10);
            request.addAttributes(name, detail);
            if (!name.equals(displayName)) request.addAttributes(displayName);
            if (account) request.addAttributes("nsAccountLock");

            List<DirectorySearchResult.Entry> entries = new ArrayList<>();
            try (var cursor = connection.search(request)) {
                while (cursor.next()) {
                    if (cursor.get() instanceof SearchResultEntry result) {
                        Entry entry = result.getEntry();
                        Boolean disabled = account ? Boolean.valueOf(text(entry, "nsAccountLock")) : null;
                        entries.add(new DirectorySearchResult.Entry(text(entry, name), text(entry, displayName),
                                text(entry, detail), disabled));
                    }
                }
                ResultCodeEnum code = cursor.getSearchResultDone().getLdapResult().getResultCode();
                if (code != ResultCodeEnum.SUCCESS && code != ResultCodeEnum.SIZE_LIMIT_EXCEEDED) {
                    throw new IllegalStateException("LDAP search failed: " + code);
                }
                entries.sort(Comparator.comparing(DirectorySearchResult.Entry::name, String.CASE_INSENSITIVE_ORDER));
                return new DirectorySearchResult(entries.stream().limit(SEARCH_LIMIT).toList(),
                        entries.size() > SEARCH_LIMIT || code == ResultCodeEnum.SIZE_LIMIT_EXCEEDED);
            }
        });
    }

    private static List<String> attributeValues(Attribute attribute) {
        if (attribute == null) return List.of();
        List<String> result = new ArrayList<>();
        for (Value value : attribute) {
            result.add(value.getString());
        }
        result.sort(String.CASE_INSENSITIVE_ORDER);
        return result;
    }

    private static String searchTerm(String query) {
        return query.isBlank() ? "*" : "*" + LdapService.escapeFilterValue(query.strip()) + "*";
    }

    private String text(Entry entry, String attribute) throws LdapException {
        Attribute value = entry.get(attribute);
        return value == null ? "" : value.getString();
    }
}
