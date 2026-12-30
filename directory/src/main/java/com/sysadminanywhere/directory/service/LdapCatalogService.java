package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapOuDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapCapabilities;
import com.sysadminanywhere.common.directory.dto.OpenLdapPasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapSchemaDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import org.apache.directory.api.ldap.extras.extended.pwdModify.PasswordModifyRequestImpl;
import org.apache.directory.api.ldap.model.entry.Attribute;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.apache.directory.api.ldap.model.entry.DefaultModification;
import org.apache.directory.api.ldap.model.entry.ModificationOperation;
import org.apache.directory.api.ldap.model.entry.Entry;
import org.apache.directory.api.ldap.model.message.controls.PagedResults;
import org.apache.directory.api.ldap.model.message.controls.PagedResultsImpl;
import org.apache.directory.api.ldap.model.entry.Value;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.apache.directory.api.ldap.model.exception.LdapInvalidDnException;
import org.apache.directory.api.ldap.model.exception.LdapNoPermissionException;
import org.apache.directory.api.ldap.model.message.AddRequestImpl;
import org.apache.directory.api.ldap.model.message.DeleteRequestImpl;
import org.apache.directory.api.ldap.model.message.ModifyDnRequestImpl;
import org.apache.directory.api.ldap.model.message.ModifyRequest;
import org.apache.directory.api.ldap.model.message.ModifyRequestImpl;
import org.apache.directory.api.ldap.model.message.ResultCodeEnum;
import org.apache.directory.api.ldap.model.message.SearchRequest;
import org.apache.directory.api.ldap.model.message.SearchRequestImpl;
import org.apache.directory.api.ldap.model.message.SearchResultEntry;
import org.apache.directory.api.ldap.model.message.SearchScope;
import org.apache.directory.api.ldap.model.name.Dn;
import org.apache.directory.ldap.client.api.LdapConnection;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.LinkedHashMap;

@Service
public class LdapCatalogService {
    // Bound the lock count even when clients submit arbitrary DNs. One Directory instance
    // must compare and modify a given entry without another editor interleaving a write.
    private final Object[] editLocks = java.util.stream.Stream.generate(Object::new).limit(256).toArray();

    private void editEntry(Dn key, LdapService.LdapConnectionOperation<Void> edit) {
        String normalized = key.getNormName().toLowerCase(java.util.Locale.ROOT);
        synchronized (editLocks[Math.floorMod(normalized.hashCode(), editLocks.length)]) {
            ldapService.executeAsCatalogUser(edit);
        }
    }

    private static final int SEARCH_LIMIT = 100;
    private static final List<String> PASSWORD_POLICY_FIELDS = List.of(
            "pwdMinLength", "pwdCheckQuality", "pwdInHistory", "pwdMinAge", "pwdMaxAge",
            "pwdExpireWarning", "pwdGraceAuthNLimit", "pwdMaxFailure", "pwdFailureCountInterval",
            "pwdLockout", "pwdLockoutDuration", "pwdMustChange", "pwdAllowUserChange", "pwdSafeModify");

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

    public DirectorySearchResult users(String query, int limit) {
        String term = searchTerm(query);
        String objectClass = openLdap.enabled() ? openLdap.userObjectClass() : "posixAccount";
        String login = openLdap.enabled() ? openLdap.loginAttribute() : "uid";
        String filter = "(&(objectClass=" + objectClass + ")(|(uid=" + term + ")(cn=" + term
                + ")(mail=" + term + ")))";
        return search(openLdap.enabled() ? openLdap.usersDn() : freeIpa.usersDn(), filter, login, "cn", "mail",
                freeIpa.enabled(), limit);
    }

    public DirectorySearchResult groups(String query, int limit) {
        String term = searchTerm(query);
        String groupClass = openLdap.enabled()
                ? "(|(objectClass=groupOfNames)(objectClass=groupOfUniqueNames)(objectClass=posixGroup))"
                : "(objectClass=groupOfNames)";
        String filter = "(&" + groupClass + "(|(cn=" + term + ")(description=" + term + ")))";
        return search(openLdap.enabled() ? openLdap.groupsDn() : freeIpa.groupsDn(), filter,
                "cn", "cn", "description", false, limit);
    }

    public List<String> groupMembers(String group) {
        return ldapService.executeAsCatalogUser(connection -> {
            Dn dn = openLdap.enabled() ? openLdap.resolve(connection, openLdap.groupDn(group), true) : freeIpa.groupDn(group);
            Entry entry = openLdap.enabled()
                    ? connection.lookup(dn, "objectClass", "member", "uniqueMember", "memberUid")
                    : connection.lookup(dn, "member", "objectClass");
            String memberAttribute = openLdap.enabled() ? OpenLdapProfile.catalogMemberAttribute(entry) : "member";
            if (entry == null || memberAttribute == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP group not found");
            }
            var members = entry.get(memberAttribute);
            // Both DN-based OpenLDAP schemas require at least one member. ACLs can hide it.
            if (openLdap.enabled() && !"memberUid".equals(memberAttribute)
                    && (members == null || members.size() == 0)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP group membership is not visible");
            }
            return attributeValues(members);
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

    public OpenLdapPasswordPolicyDto.Listing openLdapPasswordPolicies() throws LdapException {
        ensureOpenLdap();
        var base = openLdap.policyBaseDn();
        return ldapService.executeAsCatalogUser(connection -> {
            var request = new SearchRequestImpl();
            request.setBase(base);
            request.setScope(SearchScope.ONELEVEL);
            request.setFilter("(objectClass=pwdPolicy)");
            request.setSizeLimit(SEARCH_LIMIT + 1L);
            request.setTimeLimit(10);
            request.addAttributes("cn");
            List<OpenLdapPasswordPolicyDto.Choice> policies = new ArrayList<>();
            try (var cursor = connection.search(request)) {
                while (cursor.next()) {
                    if (cursor.get() instanceof SearchResultEntry result) {
                        var entry = result.getEntry();
                        policies.add(new OpenLdapPasswordPolicyDto.Choice(entry.getDn().getName(), text(entry, "cn")));
                    }
                }
                var code = cursor.getSearchResultDone().getLdapResult().getResultCode();
                if (code == ResultCodeEnum.NO_SUCH_OBJECT) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Password policy base is unavailable");
                }
                if (code == ResultCodeEnum.INSUFFICIENT_ACCESS_RIGHTS) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied access to the password policy base");
                }
                if (code != ResultCodeEnum.SUCCESS && code != ResultCodeEnum.SIZE_LIMIT_EXCEEDED) {
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not list password policies");
                }
                policies.sort(Comparator.comparing(OpenLdapPasswordPolicyDto.Choice::name, String.CASE_INSENSITIVE_ORDER));
                return new OpenLdapPasswordPolicyDto.Listing(policies.stream().limit(SEARCH_LIMIT).toList(),
                        policies.size() > SEARCH_LIMIT || code == ResultCodeEnum.SIZE_LIMIT_EXCEEDED);
            }
        });
    }

    public void assignOpenLdapPasswordPolicy(String login, OpenLdapPasswordPolicyDto.Assignment assignment) throws LdapException {
        ensureOpenLdap();
        openLdap.policyBaseDn();
        var direct = openLdapUserDn(login);
        if (assignment.clear() == (assignment.policyDn() != null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Specify a policy DN or explicitly clear the assignment");
        }
        var target = assignment.clear() ? null : openLdap.assignablePolicyDn(assignment.policyDn());
        ldapService.executeAsCatalogUser(connection -> {
            var userDn = openLdap.resolve(connection, direct, false);
            requireOpenLdapUser(connection.lookup(userDn, "objectClass"));
            if (target != null && !OpenLdapProfile.objectClass(connection.lookup(target, "objectClass"), "pwdPolicy")) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP password policy not found");
            }
            var request = new ModifyRequestImpl();
            request.setName(userDn);
            String[] values = target == null ? new String[0] : new String[]{target.getName()};
            request.addModification(new DefaultModification(ModificationOperation.REPLACE_ATTRIBUTE, "pwdPolicySubentry", values));
            var code = connection.modify(request).getLdapResult().getResultCode();
            if (code == ResultCodeEnum.SUCCESS) return null;
            throw switch (code) {
                case INSUFFICIENT_ACCESS_RIGHTS -> new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied the policy assignment");
                case NO_SUCH_OBJECT -> new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP user not found");
                case UNDEFINED_ATTRIBUTE_TYPE, UNWILLING_TO_PERFORM, OBJECT_CLASS_VIOLATION, CONSTRAINT_VIOLATION ->
                        new ResponseStatusException(HttpStatus.CONFLICT, "LDAP did not accept the password policy assignment");
                default -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not assign the password policy");
            };
        });
    }

    public void changeOpenLdapPassword(String currentPassword, String newPassword) {
        ensureOpenLdap();
        validatePasswordInput(currentPassword);
        validatePasswordInput(newPassword);
        ldapService.executeAsCatalogUser(connection -> {
            modifyOpenLdapPassword(connection, null, currentPassword, newPassword);
            return null;
        });
    }

    public void resetOpenLdapPassword(String login, String newPassword) throws LdapException {
        ensureOpenLdap();
        validatePasswordInput(newPassword);
        var direct = openLdapUserDn(login);
        ldapService.executeAsCatalogUser(connection -> {
            var target = openLdap.resolve(connection, direct, false);
            requireOpenLdapUser(connection.lookup(target, "objectClass"));
            modifyOpenLdapPassword(connection, target, null, newPassword);
            return null;
        });
    }

    private static void validatePasswordInput(String password) {
        if (password == null || password.isBlank() || password.length() > 1024 || password.indexOf(0) >= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid password input");
        }
    }

    private static void modifyOpenLdapPassword(LdapConnection connection, Dn target, String currentPassword, String newPassword) {
        var request = new PasswordModifyRequestImpl();
        if (target != null) request.setUserIdentity(target.getName().getBytes(StandardCharsets.UTF_8));
        byte[] current = currentPassword == null ? null : currentPassword.getBytes(StandardCharsets.UTF_8);
        byte[] replacement = newPassword.getBytes(StandardCharsets.UTF_8);
        if (current != null) request.setOldPassword(current);
        request.setNewPassword(replacement);
        ResultCodeEnum code;
        try {
            code = connection.extended(request).getLdapResult().getResultCode();
        } catch (LdapException exception) {
            // Password-bearing protocol exceptions are deliberately omitted from the application log.
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not complete the password operation");
        } finally {
            if (current != null) Arrays.fill(current, (byte) 0);
            Arrays.fill(replacement, (byte) 0);
        }
        if (code == ResultCodeEnum.SUCCESS) return;
        throw switch (code) {
            case INSUFFICIENT_ACCESS_RIGHTS -> new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied the password operation");
            case INVALID_CREDENTIALS -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "LDAP rejected the current password");
            case NO_SUCH_OBJECT -> new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP user not found");
            case CONSTRAINT_VIOLATION, UNWILLING_TO_PERFORM, INVALID_ATTRIBUTE_SYNTAX ->
                    new ResponseStatusException(HttpStatus.CONFLICT, "LDAP rejected the password operation under its directory policy");
            case PROTOCOL_ERROR, UNAVAILABLE_CRITICAL_EXTENSION ->
                    new ResponseStatusException(HttpStatus.NOT_IMPLEMENTED, "LDAP Password Modify is not available");
            default -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not complete the password operation");
        };
    }

    public void changeOpenLdapAccountLock(String login, OpenLdapPasswordPolicyDto.AccountAction action) throws LdapException {
        ensureOpenLdap();
        openLdap.policyBaseDn();
        var direct = openLdapUserDn(login);
        ldapService.executeAsCatalogUser(connection -> {
            var userDn = openLdap.resolve(connection, direct, false);
            requireOpenLdapUser(connection.lookup(userDn, "objectClass"));
            var request = new ModifyRequestImpl();
            request.setName(userDn);
            String[] values = switch (action) {
                case LOCK -> new String[]{"000001010000Z"};
                case UNLOCK -> new String[0];
            };
            request.addModification(new DefaultModification(ModificationOperation.REPLACE_ATTRIBUTE, "pwdAccountLockedTime", values));
            var code = connection.modify(request).getLdapResult().getResultCode();
            if (code == ResultCodeEnum.SUCCESS) return null;
            throw switch (code) {
                case INSUFFICIENT_ACCESS_RIGHTS -> new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied the account lock change");
                case NO_SUCH_OBJECT -> new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP user not found");
                case UNDEFINED_ATTRIBUTE_TYPE, UNWILLING_TO_PERFORM, OBJECT_CLASS_VIOLATION, CONSTRAINT_VIOLATION ->
                        new ResponseStatusException(HttpStatus.CONFLICT, "LDAP rejected the ppolicy account lock change");
                default -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not change the account lock");
            };
        });
    }

    public OpenLdapPasswordPolicyDto openLdapUserPasswordPolicy(String login) throws LdapException {
        ensureOpenLdap();
        var direct = openLdapUserDn(login);
        return ldapService.executeAsCatalogUser(connection -> {
            var userDn = openLdap.resolve(connection, direct, false);
            var user = requireOpenLdapUser(connection.lookup(userDn, "objectClass", "pwdPolicySubentry", "pwdAccountLockedTime"));
            String reference = text(user, "pwdPolicySubentry");
            String lockedTime = text(user, "pwdAccountLockedTime");
            String lock = lockedTime.isBlank() ? null : lockedTime;
            if (reference.isBlank()) {
                return new OpenLdapPasswordPolicyDto(OpenLdapPasswordPolicyDto.Status.NO_VISIBLE_ASSIGNMENT, null, Map.of(), lock);
            }
            List<String> fields = new ArrayList<>(PASSWORD_POLICY_FIELDS);
            fields.add("objectClass");
            Entry policy;
            try {
                policy = connection.lookup(new Dn(reference), fields.toArray(String[]::new));
            } catch (LdapNoPermissionException | LdapInvalidDnException exception) {
                policy = null;
            }
            if (!OpenLdapProfile.objectClass(policy, "pwdPolicy")) {
                return new OpenLdapPasswordPolicyDto(OpenLdapPasswordPolicyDto.Status.UNAVAILABLE, reference, Map.of(), lock);
            }
            var settings = new LinkedHashMap<String, String>();
            for (String field : PASSWORD_POLICY_FIELDS) {
                String value = text(policy, field);
                if (!value.isBlank()) settings.put(field, value);
            }
            return new OpenLdapPasswordPolicyDto(OpenLdapPasswordPolicyDto.Status.VISIBLE, reference, settings, lock);
        });
    }

    public Map<String, List<String>> openLdapCard(String name, boolean group) throws LdapException {
        ensureOpenLdap();
        if (group) validateOpenLdapGroupName(name);
        Dn direct = group ? openLdap.groupDn(name) : openLdapUserDn(name);
        String[] attributes = group
                ? new String[]{"entryUUID", "objectClass", "cn", "description", "gidNumber"}
                : new String[]{"entryUUID", "objectClass", "uid", "cn", "sn", "mail", "description", "uidNumber", "gidNumber", "homeDirectory"};
        return ldapService.executeAsCatalogUser(connection -> {
            var dn = openLdap.resolve(connection, direct, group);
            var entry = connection.lookup(dn, attributes);
            if (group) {
                if (OpenLdapProfile.catalogMemberAttribute(entry) == null) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP group not found");
                }
            } else {
                requireOpenLdapUser(entry);
            }
            Map<String, List<String>> fields = new LinkedHashMap<>();
            fields.put("dn", List.of(entry.getDn().getName()));
            for (String attribute : attributes) {
                var values = attributeValues(entry.get(attribute));
                if (!values.isEmpty()) fields.put(attribute, values);
            }
            return fields;
        });
    }

    public OpenLdapUserDto.Details openLdapUserDetails(String login) throws LdapException {
        ensureOpenLdap();
        var direct = openLdapUserDn(login);
        boolean posix = "posixAccount".equals(openLdap.userObjectClass());
        return ldapService.executeAsCatalogUser(connection -> {
            var dn = openLdap.resolve(connection, direct, false);
            String detail = posix ? "homeDirectory" : "sn";
            var entry = requireOpenLdapUser(connection.lookup(dn, "objectClass", "cn", detail));
            var attributes = new OpenLdapUserDto.Attributes(text(entry, "cn"), posix ? null : text(entry, "sn"),
                    posix ? text(entry, "homeDirectory") : null);
            return new OpenLdapUserDto.Details(login, openLdapUserProfile(), attributes);
        });
    }

    public void updateOpenLdapUserAttributes(String login, OpenLdapUserDto.Update change) throws LdapException {
        ensureOpenLdap();
        Dn direct = openLdapUserDn(login);
        boolean posix = "posixAccount".equals(openLdap.userObjectClass());
        boolean cnLogin = "cn".equals(openLdap.loginAttribute());
        if (cnLogin ? change.commonName() != null : !validUserField(change.commonName(), 256)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid common name or it is part of the login DN");
        }
        if (posix ? change.surname() != null || !validUserField(change.homeDirectory(), 1024)
                || !change.homeDirectory().startsWith("/") : change.homeDirectory() != null
                || !validUserField(change.surname(), 256)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid attributes for the configured user profile");
        }
        editEntry(direct, connection -> {
            var dn = openLdap.resolve(connection, direct, false);
            String detail = posix ? "homeDirectory" : "sn";
            var entry = requireOpenLdapUser(connection.lookup(dn, "objectClass", "cn", detail));
            checkExpectedUser(entry, posix, change.expected());
            var request = new ModifyRequestImpl();
            request.setName(dn);
            if (!cnLogin) replaceSingleUserValue(request, entry, "cn", change.commonName());
            replaceSingleUserValue(request, entry, detail, posix ? change.homeDirectory() : change.surname());
            if (!request.getModifications().isEmpty()) {
                var code = connection.modify(request).getLdapResult().getResultCode();
                if (code != ResultCodeEnum.SUCCESS) {
                    throw switch (code) {
                        case INSUFFICIENT_ACCESS_RIGHTS -> new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied the user update");
                        case NO_SUCH_OBJECT -> new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP user not found");
                        case NO_SUCH_ATTRIBUTE, ATTRIBUTE_OR_VALUE_EXISTS, OBJECT_CLASS_VIOLATION, CONSTRAINT_VIOLATION ->
                                new ResponseStatusException(HttpStatus.CONFLICT, "The user changed or its schema rejected the update");
                        case INVALID_ATTRIBUTE_SYNTAX -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid LDAP user attribute");
                        default -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not update the user");
                    };
                }
            }
            return null;
        });
    }

    private Entry requireOpenLdapUser(Entry entry) {
        if (!OpenLdapProfile.objectClass(entry, openLdap.userObjectClass())) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP user not found");
        }
        return entry;
    }

    private Dn openLdapUserDn(String login) throws LdapException {
        if (!validUserField(login, 256)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid login");
        }
        return openLdap.userDn(login);
    }

    static void checkExpectedUser(Entry entry, boolean posix, OpenLdapUserDto.Attributes expected) throws LdapException {
        if (expected == null) return;
        var actual = new OpenLdapUserDto.Attributes(text(entry, "cn"), posix ? null : text(entry, "sn"),
                posix ? text(entry, "homeDirectory") : null);
        if (!expected.equals(actual)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The user changed since it was opened");
        }
    }

    static void replaceSingleUserValue(ModifyRequest request, Entry entry, String attribute, String replacement)
            throws LdapException {
        Attribute current = entry.get(attribute);
        if (current == null || current.size() != 1) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A readable single-valued user attribute is required");
        }
        String value = current.getString();
        if (!replacement.equals(value)) {
            request.addModification(new DefaultModification(ModificationOperation.REMOVE_ATTRIBUTE, attribute, value));
            request.addModification(new DefaultModification(ModificationOperation.ADD_ATTRIBUTE, attribute, replacement));
        }
    }

    public void createOpenLdapUser(OpenLdapUserDto user) throws LdapException {
        ensureOpenLdap();
        addOpenLdapEntry(newOpenLdapUserEntry(user));
    }

    public OpenLdapCapabilities openLdapCapabilities(boolean operator) {
        ensureOpenLdap();
        String base = openLdap.configuredOuBaseDn();
        return ldapService.executeAsCatalogUser(connection ->
                new OpenLdapCapabilities(base, operator && base != null, operator && openLdap.hasPolicyBase(),
                        operator && openLdap.nested(false), operator && openLdap.nested(true)));
    }

    public OpenLdapOuDto.Scope openLdapOuScope() {
        ensureOpenLdap();
        return new OpenLdapOuDto.Scope(openLdap.ouBaseDn());
    }

    public OpenLdapOuDto.Listing openLdapOrganizationalUnits(String parentDn) throws LdapException {
        ensureOpenLdap();
        var parent = openLdap.ouParentDn(parentDn);
        return ldapService.executeAsCatalogUser(connection -> {
            var request = new SearchRequestImpl();
            request.setBase(parent);
            request.setScope(SearchScope.ONELEVEL);
            request.setFilter("(objectClass=organizationalUnit)");
            request.setSizeLimit(SEARCH_LIMIT + 1L);
            request.setTimeLimit(10);
            request.addAttributes("ou", "description");

            List<OpenLdapOuDto.Entry> entries = new ArrayList<>();
            try (var cursor = connection.search(request)) {
                while (cursor.next()) {
                    if (cursor.get() instanceof SearchResultEntry result) {
                        Entry entry = result.getEntry();
                        entries.add(new OpenLdapOuDto.Entry(entry.getDn().getName(), text(entry, "ou"),
                                text(entry, "description")));
                    }
                }
                var code = cursor.getSearchResultDone().getLdapResult().getResultCode();
                if (code == ResultCodeEnum.NO_SUCH_OBJECT) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP OU parent is not accessible");
                }
                if (code == ResultCodeEnum.INSUFFICIENT_ACCESS_RIGHTS) {
                    throw new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied access to the OU parent");
                }
                if (code != ResultCodeEnum.SUCCESS && code != ResultCodeEnum.SIZE_LIMIT_EXCEEDED) {
                    throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Could not read LDAP organizational units");
                }
                entries.sort(Comparator.comparing(OpenLdapOuDto.Entry::name, String.CASE_INSENSITIVE_ORDER));
                return new OpenLdapOuDto.Listing(parent.getName(), entries.stream().limit(SEARCH_LIMIT).toList(),
                        entries.size() > SEARCH_LIMIT || code == ResultCodeEnum.SIZE_LIMIT_EXCEEDED);
            }
        });
    }

    public void createOpenLdapOu(OpenLdapOuDto unit) throws LdapException {
        ensureOpenLdap();
        addOpenLdapEntry(newOpenLdapOuEntry(unit));
    }

    Entry newOpenLdapOuEntry(OpenLdapOuDto unit) throws LdapException {
        if (!validUserField(unit.name(), 255)
                || (unit.description() != null && !validUserField(unit.description(), 1024))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OU name or description");
        }
        var entry = new DefaultEntry(openLdap.ouDn(unit.parentDn(), unit.name()));
        entry.add("objectClass", "top", "organizationalUnit");
        entry.add("ou", unit.name());
        if (unit.description() != null) entry.add("description", unit.description());
        return entry;
    }

    public void deleteOpenLdapOu(String unitDn) throws LdapException {
        ensureOpenLdap();
        var dn = openLdap.removableOuDn(unitDn);
        ldapService.executeAsCatalogUser(connection -> {
            if (!OpenLdapProfile.objectClass(connection.lookup(dn, "objectClass"), "organizationalUnit")) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP OU not found");
            }
            var request = new DeleteRequestImpl();
            request.setName(dn);
            var code = connection.delete(request).getLdapResult().getResultCode();
            if (code == ResultCodeEnum.SUCCESS) return null;
            throw switch (code) {
                case INSUFFICIENT_ACCESS_RIGHTS -> new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied OU deletion");
                case NO_SUCH_OBJECT -> new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP OU not found");
                case NOT_ALLOWED_ON_NON_LEAF ->
                        new ResponseStatusException(HttpStatus.CONFLICT, "Only an empty OU can be deleted");
                default -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not delete the OU");
            };
        });
    }

    public void relocateOpenLdapOu(String sourceDn, OpenLdapOuDto.Relocation location) throws LdapException {
        ensureOpenLdap();
        if (!validUserField(location.name(), 255)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OU name");
        }
        var request = openLdap.relocateOu(sourceDn, location.parentDn(), location.name());
        ldapService.executeAsCatalogUser(connection -> {
            var source = connection.lookup(request.getName(), "objectClass");
            if (!OpenLdapProfile.objectClass(source, "organizationalUnit")) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP OU not found");
            }
            var parent = request.getNewSuperior();
            if (parent == null && request.getName().getRdn().getName().equals(request.getNewRdn().getName())) return null;
            if (parent != null && !parent.equals(new Dn(openLdap.ouBaseDn()))
                    && !OpenLdapProfile.objectClass(connection.lookup(parent, "objectClass"), "organizationalUnit")) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP destination OU not found");
            }
            var code = connection.modifyDn(request).getLdapResult().getResultCode();
            if (code == ResultCodeEnum.SUCCESS) return null;
            throw switch (code) {
                case INSUFFICIENT_ACCESS_RIGHTS -> new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied the OU move");
                case NO_SUCH_OBJECT -> new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP OU or parent not found");
                case ENTRY_ALREADY_EXISTS, NOT_ALLOWED_ON_NON_LEAF, UNWILLING_TO_PERFORM, OBJECT_CLASS_VIOLATION, CONSTRAINT_VIOLATION ->
                        new ResponseStatusException(HttpStatus.CONFLICT, "LDAP schema, subtree rules or a duplicate entry prevented the OU move");
                case NAMING_VIOLATION, INVALID_DN_SYNTAX -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid OU destination");
                default -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not move the OU");
            };
        });
    }

    public void updateOpenLdapOuDescription(String unitDn, String description) throws LdapException {
        ensureOpenLdap();
        updateOpenLdapDescription(openLdap.managedOuDn(unitDn), description, null, false,
                entry -> OpenLdapProfile.objectClass(entry, "organizationalUnit"));
    }

    public void moveOpenLdapEntry(String name, boolean group, OpenLdapOuDto.Move move) throws LdapException {
        ensureOpenLdap();
        if (group) validateOpenLdapGroupName(name);
        Dn direct = group ? openLdap.groupDn(name) : openLdapUserDn(name);
        if (!validUserField(move.sourceDn(), 4096)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Missing current DN");
        }
        ldapService.executeAsCatalogUser(connection -> {
            Dn parent = openLdap.destination(move.parentDn(), group);
            Dn source = openLdap.resolve(connection, direct, group);
            try {
                if (!new javax.naming.ldap.LdapName(source.getName()).equals(new javax.naming.ldap.LdapName(move.sourceDn()))) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "The entry has moved");
                }
            } catch (javax.naming.InvalidNameException invalid) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid source DN");
            }
            Entry entry = connection.lookup(source, "objectClass");
            if (group) {
                requireOpenLdapGroup(entry);
                openLdap.requireUnprotectedGroup(source);
                openLdap.requireUnprotectedGroup(new Dn(source.getRdn().getName() + "," + parent));
            } else {
                requireOpenLdapUser(entry);
                ldapService.checkLookupAccount(source);
            }
            if (!OpenLdapProfile.objectClass(connection.lookup(parent, "objectClass"), "organizationalUnit")) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Destination OU not found");
            }
            if (source.getParent().equals(parent)) return null;
            var request = new ModifyDnRequestImpl();
            request.setName(source);
            request.setNewRdn(source.getRdn());
            request.setNewSuperior(parent);
            request.setDeleteOldRdn(true);
            requireEntryChangeSuccess(connection.modifyDn(request).getLdapResult().getResultCode());
            return null;
        });
    }

    public void renameOpenLdapGroup(String group, String name) throws LdapException {
        ensureOpenLdap();
        validateOpenLdapGroupName(group);
        validateOpenLdapGroupName(name);
        var direct = openLdap.groupDn(group);
        var target = openLdap.groupDn(name);
        ldapService.executeAsCatalogUser(connection -> {
            var source = openLdap.resolve(connection, direct, true);
            openLdap.requireUnprotectedGroup(source);
            openLdap.requireUnprotectedGroup(new Dn(target.getRdn().getName() + "," + source.getParent()));
            requireOpenLdapGroup(connection.lookup(source, "objectClass"));
            if (group.equals(name)) return null;
            checkNameAvailable(connection, target, true, source);
            renameOpenLdapEntry(connection, source, target);
            return null;
        });
    }

    public void deleteOpenLdapGroup(String group) throws LdapException {
        ensureOpenLdap();
        validateOpenLdapGroupName(group);
        var direct = openLdap.groupDn(group);
        ldapService.executeAsCatalogUser(connection -> {
            var dn = openLdap.resolve(connection, direct, true);
            openLdap.requireUnprotectedGroup(dn);
            requireOpenLdapGroup(connection.lookup(dn, "objectClass"));
            deleteOpenLdapEntry(connection, dn);
            return null;
        });
    }

    private static void requireOpenLdapGroup(Entry entry) {
        if (OpenLdapProfile.catalogMemberAttribute(entry) == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP group not found");
        }
    }

    public void renameOpenLdapUser(String login, String newLogin) throws LdapException {
        ensureOpenLdap();
        var direct = openLdapUserDn(login);
        var target = openLdapUserDn(newLogin);
        ldapService.executeAsCatalogUser(connection -> {
            var source = openLdap.resolve(connection, direct, false);
            requireOpenLdapUser(connection.lookup(source, "objectClass"));
            if (!login.equals(newLogin)) {
                ldapService.checkLookupAccount(source);
                checkNameAvailable(connection, target, false, source);
                renameOpenLdapEntry(connection, source, target);
            }
            return null;
        });
    }

    public void deleteOpenLdapUser(String login) throws LdapException {
        ensureOpenLdap();
        var direct = openLdapUserDn(login);
        ldapService.executeAsCatalogUser(connection -> {
            var dn = openLdap.resolve(connection, direct, false);
            requireOpenLdapUser(connection.lookup(dn, "objectClass"));
            deleteOpenLdapEntry(connection, dn);
            return null;
        });
    }

    private static void renameOpenLdapEntry(LdapConnection connection, Dn source, Dn target) throws LdapException {
        var request = new ModifyDnRequestImpl();
        request.setName(source);
        request.setNewRdn(target.getRdn());
        request.setDeleteOldRdn(true);
        requireEntryChangeSuccess(connection.modifyDn(request).getLdapResult().getResultCode());
    }

    private static void deleteOpenLdapEntry(LdapConnection connection, Dn dn) throws LdapException {
        var request = new DeleteRequestImpl();
        request.setName(dn);
        requireEntryChangeSuccess(connection.delete(request).getLdapResult().getResultCode());
    }

    private static void requireEntryChangeSuccess(ResultCodeEnum code) {
        if (code == ResultCodeEnum.SUCCESS) return;
        throw switch (code) {
            case INSUFFICIENT_ACCESS_RIGHTS -> new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied the entry change");
            case NO_SUCH_OBJECT -> new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP entry not found");
            case ENTRY_ALREADY_EXISTS, NOT_ALLOWED_ON_NON_LEAF, UNWILLING_TO_PERFORM, OBJECT_CLASS_VIOLATION, CONSTRAINT_VIOLATION ->
                    new ResponseStatusException(HttpStatus.CONFLICT, "The LDAP server rejected the entry change");
            case NAMING_VIOLATION, INVALID_DN_SYNTAX -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid LDAP entry name");
            default -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not complete the entry change");
        };
    }

    public void updateOpenLdapGroupDescription(String group, String description, List<String> expected) throws LdapException {
        ensureOpenLdap();
        validateOpenLdapGroupName(group);
        updateOpenLdapDescription(openLdap.groupDn(group), description, expected, true,
                entry -> OpenLdapProfile.catalogMemberAttribute(entry) != null);
    }

    private void updateOpenLdapDescription(Dn direct, String description, List<String> expected, boolean group, java.util.function.Predicate<Entry> supported) {
        if (description == null || description.length() > 1024 || description.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid description");
        }
        editEntry(direct, connection -> {
            Dn dn = group ? openLdap.resolve(connection, direct, true) : direct;
            var entry = connection.lookup(dn, "objectClass", "description");
            if (!supported.test(entry)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP entry not found");
            }
            var request = new ModifyRequestImpl();
            request.setName(dn);
            if (expected != null) {
                var current = entry.get("description");
                if (expected.size() > 1 || (current == null ? !expected.isEmpty() :
                        current.size() != 1 || !expected.equals(List.of(current.getString())))) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "The group description changed");
                }
            }
            String[] values = description.isBlank() ? new String[0] : new String[]{description};
            request.addModification(new DefaultModification(ModificationOperation.REPLACE_ATTRIBUTE, "description", values));
            var code = connection.modify(request).getLdapResult().getResultCode();
            if (code == ResultCodeEnum.SUCCESS) return null;
            throw switch (code) {
                case INSUFFICIENT_ACCESS_RIGHTS -> new ResponseStatusException(HttpStatus.FORBIDDEN, "LDAP denied the description change");
                case NO_SUCH_OBJECT -> new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP entry not found");
                case OBJECT_CLASS_VIOLATION, CONSTRAINT_VIOLATION ->
                        new ResponseStatusException(HttpStatus.CONFLICT, "The LDAP schema rejected the description");
                default -> new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP could not update the description");
            };
        });
    }

    private void checkNameAvailable(LdapConnection connection, Dn target, boolean group, Dn source) throws Exception {
        if (!openLdap.nested(group)) return;
        Dn resolved = openLdap.resolve(connection, target, group);
        if (!resolved.equals(source) && (!resolved.equals(target) || connection.exists(target))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The name is already in use");
        }
    }

    private void addOpenLdapEntry(Entry entry) {
        ldapService.executeAsCatalogUser(connection -> {
            if (OpenLdapProfile.catalogMemberAttribute(entry) != null) {
                checkNameAvailable(connection, entry.getDn(), true, null);
            } else if (OpenLdapProfile.objectClass(entry, openLdap.userObjectClass())) {
                checkNameAvailable(connection, entry.getDn(), false, null);
            }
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

    public void changeOpenLdapUserMember(String group, String login, boolean add) {
        if (login == null || login.isBlank() || login.length() > 256 || login.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid LDAP login");
        }
        changeOpenLdapGroupMember(group, login, add, true);
    }

    public void changeOpenLdapGroupMember(String group, String member, boolean add) {
        changeOpenLdapGroupMember(group, member, add, false);
    }

    private void changeOpenLdapGroupMember(String group, String member, boolean add, boolean byLogin) {
        ensureOpenLdap();
        validateOpenLdapGroupName(group);
        ldapService.executeAsCatalogUser(connection -> {
            Dn groupDn = openLdap.resolve(connection, openLdap.groupDn(group), true);
            var entry = connection.lookup(groupDn, "objectClass");
            String attribute = OpenLdapProfile.catalogMemberAttribute(entry);
            if (attribute == null) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP group not found");
            }
            String value;
            if (byLogin) {
                var user = connection.lookup(openLdap.resolve(connection, openLdap.userDn(member), false), "objectClass", "uid");
                value = openLdap.userMembershipValue(attribute, user);
            } else {
                value = openLdap.validateGroupMember(attribute, member, add);
            }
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

    private DirectorySearchResult search(Dn base, String filter, String name, String displayName, String detail, boolean account, int limit) {
        if (limit < 1 || limit > 1000) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Search limit must be between 1 and 1000");
        }
        return ldapService.executeAsCatalogUser(connection -> {
            SearchRequest request = new SearchRequestImpl();
            request.setBase(base);
            request.setScope(openLdap.nested(base.equals(openLdap.groupsDn())) ? SearchScope.SUBTREE : SearchScope.ONELEVEL);
            request.setFilter(filter);
            request.setSizeLimit(limit + 1L);
            request.setTimeLimit(10);
            request.addAttributes(name, detail);
            if (!name.equals(displayName)) request.addAttributes(displayName);
            if (account) request.addAttributes("nsAccountLock");

            List<DirectorySearchResult.Entry> entries = new ArrayList<>();
            var paging = new PagedResultsImpl();
            paging.setSize(SEARCH_LIMIT);
            paging.setCritical(false);
            if (limit > SEARCH_LIMIT) request.addControl(paging);
            boolean partial;
            boolean omittedIdentifiers = false;
            int received = 0;
            int reads = 0;
            do {
                int before = received;
                try (var cursor = connection.search(request)) {
                    while (cursor.next()) {
                        if (cursor.get() instanceof SearchResultEntry result) {
                            Entry entry = result.getEntry();
                            if (++received > limit) continue;
                            var identifier = entry.get(name);
                            // The card and all writes require an unambiguous, readable key.
                            if (identifier == null || identifier.size() != 1 || identifier.getString().isBlank()) {
                                omittedIdentifiers = true;
                                continue;
                            }
                            Boolean disabled = account ? accountDisabled(text(entry, "nsAccountLock")) : null;
                            entries.add(new DirectorySearchResult.Entry(identifier.getString(), text(entry, displayName),
                                    text(entry, detail), disabled));
                        }
                    }
                    var done = cursor.getSearchResultDone();
                    var code = done.getLdapResult().getResultCode();
                    if (code != ResultCodeEnum.SUCCESS && code != ResultCodeEnum.SIZE_LIMIT_EXCEEDED) {
                        throw new IllegalStateException("LDAP search failed: " + code);
                    }
                    var response = (PagedResults) done.getControl(PagedResults.OID);
                    byte[] cookie = response == null ? null : response.getCookie();
                    boolean more = cookie != null && cookie.length > 0;
                    partial = code == ResultCodeEnum.SIZE_LIMIT_EXCEEDED || received > limit;
                    if (partial || !more) break;
                    if (received >= limit || received == before || ++reads >= 20) {
                        partial = true;
                        break;
                    }
                    paging.setCookie(cookie);
                }
            } while (true);
            entries.sort(Comparator.comparing(DirectorySearchResult.Entry::name, String.CASE_INSENSITIVE_ORDER));
            return new DirectorySearchResult(List.copyOf(entries), partial, omittedIdentifiers);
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

    static Boolean accountDisabled(String flag) {
        if ("true".equalsIgnoreCase(flag)) return Boolean.TRUE;
        if ("false".equalsIgnoreCase(flag)) return Boolean.FALSE;
        return null;
    }

    private static String text(Entry entry, String attribute) throws LdapException {
        Attribute value = entry.get(attribute);
        return value == null ? "" : value.getString();
    }
}
