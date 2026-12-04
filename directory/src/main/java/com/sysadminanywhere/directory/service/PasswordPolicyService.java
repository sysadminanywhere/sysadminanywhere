package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.PasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.PasswordPolicySettingsDto;
import java.util.LinkedHashMap;
import java.util.Map;
import org.apache.directory.api.ldap.model.entry.DefaultEntry;
import org.apache.directory.api.ldap.model.name.Rdn;
import java.util.stream.StreamSupport;
import java.util.List;
import java.util.Optional;
import org.apache.directory.api.ldap.model.entry.Entry;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.apache.directory.api.ldap.model.exception.LdapInvalidDnException;
import org.apache.directory.api.ldap.model.message.ModifyRequestImpl;
import org.apache.directory.api.ldap.model.message.SearchScope;
import org.apache.directory.api.ldap.model.name.Dn;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PasswordPolicyService {
    private static final String SETTINGS_CLASS = "(objectClass=msDS-PasswordSettings)";
    private static final String USER_FILTER = "(&(objectClass=user)(objectCategory=person))";
    private static final String SUBJECT_FILTER =
            "(|(&(objectClass=user)(objectCategory=person))(&(objectClass=group)(groupType:1.2.840.113556.1.4.803:=2147483650)))";
    private static final String[] DOMAIN_ATTRIBUTES = {
            "name", "minPwdLength", "pwdHistoryLength", "pwdProperties", "minPwdAge", "maxPwdAge",
            "lockoutThreshold", "lockoutDuration", "lockOutObservationWindow"
    };
    private static final String[] SETTINGS_ATTRIBUTES = {
            "cn", "msDS-PasswordSettingsPrecedence", "msDS-MinimumPasswordLength", "msDS-PasswordHistoryLength",
            "msDS-PasswordComplexityEnabled", "msDS-PasswordReversibleEncryptionEnabled",
            "msDS-MinimumPasswordAge", "msDS-MaximumPasswordAge", "msDS-LockoutThreshold",
            "msDS-LockoutDuration", "msDS-LockoutObservationWindow", "msDS-PSOAppliesTo"
    };

    private final LdapService ldap;

    public PasswordPolicyService(LdapService ldap) {
        this.ldap = ldap;
    }

    public PasswordPolicyDto domainPolicy() throws LdapException {
        var entry = require(domain(), "(objectClass=domainDNS)", DOMAIN_ATTRIBUTES);
        Integer flags = integer(entry, "pwdProperties");
        String name = value(entry, "name");
        return new PasswordPolicyDto(entry.getDn().getName(), name == null ? entry.getDn().getName() : name, false, null,
                integer(entry, "minPwdLength"), integer(entry, "pwdHistoryLength"),
                flags == null ? null : (flags & 1) != 0, flags == null ? null : (flags & 16) != 0,
                duration(entry, "minPwdAge"), duration(entry, "maxPwdAge"), integer(entry, "lockoutThreshold"),
                duration(entry, "lockoutDuration"), duration(entry, "lockOutObservationWindow"), List.of());
    }

    public List<PasswordPolicyDto> policies() throws LdapException {
        return ldap.searchWithAttributes(container(), SETTINGS_CLASS, SearchScope.ONELEVEL, SETTINGS_ATTRIBUTES)
                .stream().map(PasswordPolicyService::settings).toList();
    }

    public Optional<PasswordPolicyDto> resultantPolicy(String userDn) throws LdapException {
        var user = require(local(userDn), USER_FILTER, "msDS-ResultantPSO");
        var resultant = value(user, "msDS-ResultantPSO");
        return resultant == null ? Optional.empty()
                : Optional.of(settings(require(policy(resultant), SETTINGS_CLASS, SETTINGS_ATTRIBUTES)));
    }

    public PasswordPolicyDto create(String name, PasswordPolicySettingsDto settings) throws LdapException {
        if (name == null || name.isBlank() || name.strip().length() > 64
                || name.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid policy name");
        }
        String cn = name.strip();
        Dn dn = new Dn(new Rdn("CN", cn).getName() + "," + container().getName());
        var entry = new DefaultEntry(dn);
        entry.add("objectClass", "top", "msDS-PasswordSettings");
        entry.add("cn", cn);
        for (var field : encoded(settings).entrySet()) entry.add(field.getKey(), field.getValue());
        ldap.addPasswordPolicy(entry);
        return settings(require(dn, SETTINGS_CLASS, SETTINGS_ATTRIBUTES));
    }

    public void update(String policyDn, PasswordPolicySettingsDto expected, PasswordPolicySettingsDto settings)
            throws LdapException {
        Dn dn = policy(policyDn);
        var before = require(dn, SETTINGS_CLASS, SETTINGS_ATTRIBUTES);
        Map<String, String> desired = encoded(settings);
        if (!PasswordPolicySettingsDto.from(settings(before)).equals(expected)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Password policy changed. Reload it.");
        }

        var request = new ModifyRequestImpl();
        request.setName(dn);
        for (var field : desired.entrySet()) {
            String previous = value(before, field.getKey());
            if (!field.getValue().equalsIgnoreCase(previous)) {
                if (previous != null) request.remove(field.getKey(), previous);
                request.add(field.getKey(), field.getValue());
            }
        }
        if (!request.getModifications().isEmpty()) ldap.updatePasswordPolicy(request);
    }

    public void delete(String policyDn) throws LdapException {
        Dn dn = policy(policyDn);
        require(dn, SETTINGS_CLASS, "cn");
        ldap.deletePasswordPolicy(dn);
    }

    static Map<String, String> encoded(PasswordPolicySettingsDto settings) {
        if (settings == null || settings.complexity() == null || settings.reversibleEncryption() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "All password policy settings are required");
        }
        if (settings.maximumAgeSeconds() != null && settings.minimumAgeSeconds() != null
                && settings.maximumAgeSeconds() <= settings.minimumAgeSeconds()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Maximum age must exceed minimum age");
        }
        Map<String, String> attributes = new LinkedHashMap<>();
        attributes.put("msDS-PasswordSettingsPrecedence", integer(settings.precedence(), 1, Integer.MAX_VALUE));
        attributes.put("msDS-MinimumPasswordLength", integer(settings.minimumLength(), 0, 255));
        attributes.put("msDS-PasswordHistoryLength", integer(settings.historyLength(), 0, 1024));
        attributes.put("msDS-PasswordComplexityEnabled", settings.complexity() ? "TRUE" : "FALSE");
        attributes.put("msDS-PasswordReversibleEncryptionEnabled", settings.reversibleEncryption() ? "TRUE" : "FALSE");
        attributes.put("msDS-MinimumPasswordAge", interval(settings.minimumAgeSeconds(), false));
        attributes.put("msDS-MaximumPasswordAge", interval(settings.maximumAgeSeconds(), true));
        attributes.put("msDS-LockoutThreshold", integer(settings.lockoutThreshold(), 0, 65535));
        attributes.put("msDS-LockoutDuration", interval(settings.lockoutDurationSeconds(), false));
        attributes.put("msDS-LockoutObservationWindow", interval(settings.lockoutWindowSeconds(), false));
        return attributes;
    }

    private static String integer(Integer value, int minimum, int maximum) {
        if (value == null || value < minimum || value > maximum) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Integer value out of range");
        }
        return value.toString();
    }

    private static String interval(Long seconds, boolean allowNoLimit) {
        if (seconds == null && allowNoLimit) return Long.toString(Long.MIN_VALUE);
        if (seconds == null || seconds < 0 || seconds > Long.MAX_VALUE / 10_000_000L) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Interval out of range");
        }
        return Long.toString(-seconds * 10_000_000L);
    }

    public void changeSubject(String policyDn, String subjectDn, boolean assigned) throws LdapException {
        Dn settings = policy(policyDn);
        require(settings, SETTINGS_CLASS, "cn");
        Dn subject = local(subjectDn);
        if (assigned) require(subject, SUBJECT_FILTER, "name");

        var request = new ModifyRequestImpl();
        request.setName(settings);
        if (assigned) request.add("msDS-PSOAppliesTo", subject.getName());
        else request.remove("msDS-PSOAppliesTo", subject.getName());
        ldap.modifyPasswordPolicySubject(request, assigned);
    }

    private Entry require(Dn dn, String filter, String... attributes) {
        return ldap.searchWithAttributes(dn, filter, SearchScope.OBJECT, attributes).stream().findFirst()
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Directory entry not found"));
    }

    private Dn domain() throws LdapException {
        var namingContext = ldap.getDomainEntry().get("defaultNamingContext");
        return namingContext == null ? ldap.getBaseDn() : new Dn(namingContext.getString());
    }

    private Dn container() throws LdapException {
        return new Dn("CN=Password Settings Container,CN=System," + domain().getName());
    }

    private Dn local(String dn) throws LdapException {
        try {
            Dn parsed = new Dn(dn);
            if (parsed.isDescendantOf(domain())) return parsed;
        } catch (LdapInvalidDnException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid DN", exception);
        }
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "DN is outside the domain");
    }

    private Dn policy(String dn) throws LdapException {
        Dn parsed = local(dn);
        if (!container().equals(parsed.getParent())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "DN is outside the Password Settings Container");
        }
        return parsed;
    }

    static PasswordPolicyDto settings(Entry entry) {
        var members = entry.get("msDS-PSOAppliesTo");
        return new PasswordPolicyDto(entry.getDn().getName(), value(entry, "cn"), true,
                integer(entry, "msDS-PasswordSettingsPrecedence"), integer(entry, "msDS-MinimumPasswordLength"),
                integer(entry, "msDS-PasswordHistoryLength"), flag(entry, "msDS-PasswordComplexityEnabled"),
                flag(entry, "msDS-PasswordReversibleEncryptionEnabled"), duration(entry, "msDS-MinimumPasswordAge"),
                duration(entry, "msDS-MaximumPasswordAge"), integer(entry, "msDS-LockoutThreshold"),
                duration(entry, "msDS-LockoutDuration"), duration(entry, "msDS-LockoutObservationWindow"),
                members == null ? List.of() : StreamSupport.stream(members.spliterator(), false).map(value -> value.getString()).toList());
    }

    private static String value(Entry entry, String key) {
        var attribute = entry.get(key);
        return attribute == null || attribute.size() == 0 ? null : attribute.iterator().next().getString();
    }

    private static Integer integer(Entry entry, String key) {
        String value = value(entry, key);
        return value == null ? null : Integer.valueOf(value);
    }

    private static Boolean flag(Entry entry, String key) {
        String value = value(entry, key);
        return value == null ? null : Boolean.valueOf(value);
    }

    private static Long duration(Entry entry, String key) {
        String value = value(entry, key);
        if (value == null) return null;
        long ticks = Long.parseLong(value);
        return ticks == Long.MIN_VALUE ? null : Math.abs(ticks / 10_000_000L);
    }
}
