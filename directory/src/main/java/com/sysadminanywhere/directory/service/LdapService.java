package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.Applicability;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.EffectiveApply;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.LoopbackMode;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.PolicySource;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.WmiFilter;

import com.sysadminanywhere.common.PageResponse;
import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.AuditDto;
import com.sysadminanywhere.common.directory.dto.EntryDto;
import com.sysadminanywhere.common.directory.dto.JwtResponse;
import com.sysadminanywhere.common.directory.dto.BulkOperationResult;
import com.sysadminanywhere.common.directory.dto.DomainHealthDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyLinkDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyOptionsDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyTargetDto;
import com.sysadminanywhere.common.directory.model.Container;
import com.sysadminanywhere.common.directory.model.Containers;
import io.jsonwebtoken.security.Keys;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.apache.directory.api.ldap.model.cursor.SearchCursor;
import org.apache.directory.api.ldap.model.entry.*;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.apache.directory.api.ldap.model.message.*;
import org.apache.directory.api.ldap.model.message.controls.*;
import org.apache.directory.api.ldap.model.name.Dn;
import org.apache.directory.ldap.client.api.*;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import com.sysadminanywhere.common.directory.dto.PrinterMetadata;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.security.cert.X509Certificate;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import javax.net.ssl.SSLContext;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import javax.net.ssl.TrustManager;
import javax.net.ssl.X509TrustManager;
import java.util.*;
import java.util.stream.Collectors;

@Slf4j
@Service
public class LdapService {

    private final JwtService jwtService;
    private final VaultService vaultService;

    private final UserConnectionManager userConnectionManager;
    private final ChangeJournalService changeJournalService;
    private final LdapRolePolicy rolePolicy;
    private final FreeIpaProfile freeIpa;
    private final OpenLdapProfile openLdap;

    @org.springframework.beans.factory.annotation.Value("${directory.freeipa.reader-group-dns}")
    private String freeIpaReaderGroupDns;

    @org.springframework.beans.factory.annotation.Value("${ldap.host.server:localhost}")
    private String ldapHost;

    @org.springframework.beans.factory.annotation.Value("${ldap.host.port:389}")
    private int ldapPort;

    @org.springframework.beans.factory.annotation.Value("${ldap.host.use.ssl:false}")
    private boolean ldapUseSsl;

    @org.springframework.beans.factory.annotation.Value("${ldap.host.verify-certificate:false}")
    private boolean ldapVerifyCertificate;

    private final String domainName;
    private final String defaultNamingContext;
    private final Dn baseDn;
    private final Entry domainEntry;

    private final String ContainerMicrosoft = "B:32:F4BE92A4C777485E878E9421D53087DB:";                 //NOSONAR CN=Microsoft,CN=Program Data,DC=example,DC=com
    private final String ContainerProgramData = "B:32:09460C08AE1E4A4EA0F64AEE7DAA1E5A:";               //NOSONAR CN=Program Data,DC=example,DC=com
    private final String ContainerForeignSecurityPrincipals = "B:32:22B70C67D56E4EFB91E9300FCA3DC1AA:"; //NOSONAR CN=ForeignSecurityPrincipals,DC=example,DC=com
    private final String ContainerDeletedObjects = "B:32:18E2EA80684F11D2B9AA00C04F79F805:";            //NOSONAR CN=Deleted Objects,DC=example,DC=com
    private final String ContainerInfrastructure = "B:32:2FBAC1870ADE11D297C400C04FD8D5CD:";            //NOSONAR CN=Infrastructure,DC=example,DC=com
    private final String ContainerLostAndFound = "B:32:AB8153B7768811D1ADED00C04FD8D5CD:";              //NOSONAR CN=LostAndFound,DC=example,DC=com
    private final String ContainerSystem = "B:32:AB1D30F3768811D1ADED00C04FD8D5CD:";                    //NOSONAR CN=System,DC=example,DC=com
    private final String ContainerDomainControllers = "B:32:A361B2FFFFD211D1AA4B00C04FD7D83A:";         //NOSONAR OU=Domain Controllers,DC=example,DC=com
    private final String ContainerComputers = "B:32:AA312825768811D1ADED00C04FD8D5CD:";                 //NOSONAR CN=Computers,DC=example,DC=com
    private final String ContainerUsers = "B:32:A9D1CA15768811D1ADED00C04FD8D5CD:";                     //NOSONAR CN=Users,DC=example,DC=com
    private final String ContainerNTDSQuotas = "B:32:6227F0AF1FC2410D8E3BB10615BB5B0F:";                //NOSONAR CN=NTDS Quotas,DC=example,DC=com


    @SneakyThrows
    public LdapService(JwtService jwtService,
                       VaultService vaultService,
                       UserConnectionManager userConnectionManager,
                       ChangeJournalService changeJournalService,
                       LdapRolePolicy rolePolicy,
                       FreeIpaProfile freeIpa,
                       OpenLdapProfile openLdap,
                       @org.springframework.beans.factory.annotation.Value("${directory.provider}") DirectoryProvider provider) {

        this.jwtService = jwtService;
        this.vaultService = vaultService;
        this.userConnectionManager = userConnectionManager;
        this.changeJournalService = changeJournalService;
        this.rolePolicy = rolePolicy;
        this.freeIpa = freeIpa;
        this.openLdap = openLdap;

        if (freeIpa.enabled()) {
            domainEntry = null;
            baseDn = freeIpa.baseDn();
        } else if (provider == DirectoryProvider.AD) {
            GroupPolicyApplyPermissions.registerControl();
            domainEntry = getRootDse();
            baseDn = new Dn(domainEntry.get("rootdomainnamingcontext").get().getString());
        } else {
            domainEntry = null;
            baseDn = new Dn();
        }
        defaultNamingContext = baseDn.getName();
        domainName = defaultNamingContext.toUpperCase().replace("DC=", "").replace(",", ".").toLowerCase();
    }

    public Entry getRootDse() {
        return execute(conn -> {
            Entry root = conn.getRootDse();
            return (root != null) ? root.clone() : null;
        });
    }

    public String getDefaultNamingContext() {
        return defaultNamingContext;
    }

    public String getDomainName() {
        return domainName;
    }

    @SneakyThrows
    public Entry getDomainEntry() {
        return domainEntry;
    }

    public Dn getBaseDn() {
        return baseDn;
    }

    public EntryDto convertEntry(Entry entry) {
        EntryDto entryDto = new EntryDto();

        entryDto.setDn(entry.getDn().getName());
        Map<String, Object> map = new HashMap<>();

        for (Attribute attribute : entry.getAttributes()) {
            List<Object> values = new ArrayList<>();

            for (Value value : attribute) {
                if (value.isHumanReadable()) {
                    values.add(value.getString());
                } else {
                    values.add(value.getBytes());
                }
            }

            if (values.size() == 1) {
                map.put(attribute.getId(), values.get(0));
            } else {
                map.put(attribute.getId(), values);
            }
        }

        entryDto.setAttributes(map);

        return entryDto;
    }

    public List<EntryDto> convertEntryList(List<Entry> entries) {
        List<EntryDto> list = new ArrayList<>();

        for (Entry entry : entries) {
            list.add(convertEntry(entry));
        }

        return list;
    }

    @SneakyThrows
    public Page<Entry> searchPage(String filter, Sort sort, Pageable pageable, String... attributes) {
        return searchPage(baseDn, filter, SearchScope.SUBTREE, pageable, attributes);
    }

    @SneakyThrows
    public List<Entry> search(String filter) {
        return search(baseDn, filter, SearchScope.SUBTREE, null);
    }

    @SneakyThrows
    public List<Entry> search(String filter, SearchScope searchScope) {
        return search(baseDn, filter, searchScope, null);
    }

    @SneakyThrows
    public List<Entry> search(Dn dn, String filter, SearchScope searchScope) {
        return search(dn, filter, searchScope, null);
    }

    @SneakyThrows
    public Long count(String filter) {
        return count(baseDn, filter, SearchScope.SUBTREE);
    }

    @SneakyThrows
    public Long count(Dn dn, String filter, SearchScope searchScope) {
        return executeAsUser(conn -> {
            long totalElements = 0;

            SearchRequest countRequest = new SearchRequestImpl();
            countRequest.setBase(dn);
            countRequest.setFilter(filter);
            countRequest.setScope(searchScope);

            // Оптимизация сетевого трафика:
            countRequest.setTypesOnly(true);
            // Запрашиваем только спец. атрибут "1.1" (означает "без атрибутов")
            countRequest.addAttributes("1.1");

            countRequest.setTimeLimit(0); // Без ограничений по времени (осторожно!)

            try (SearchCursor countCursor = conn.search(countRequest)) {
                while (countCursor.next()) {
                    // Нам не нужно делать .get(), просто считаем наличие следующей записи
                    totalElements++;
                }
            }

            return totalElements;
        });
    }

    @SneakyThrows
    public List<Entry> search(Dn dn, String filter, SearchScope searchScope, Sort sort) {
        return search(dn, filter, searchScope, sort, "*");
    }

    public List<GroupPolicyLinkDto> getGroupPolicyLinks() throws LdapException {
        List<Entry> targets = new ArrayList<>(searchWithAttributes(
                "(&(gPLink=*)(|(objectClass=domainDNS)(objectClass=organizationalUnit)))", "gPLink"));
        var configuration = domainEntry.get("configurationNamingContext");
        if (configuration != null) {
            targets.addAll(searchWithAttributes(new Dn(configuration.getString()),
                    "(&(objectClass=site)(gPLink=*))", SearchScope.SUBTREE, "gPLink"));
        }
        List<GroupPolicyLinkDto> links = new ArrayList<>();
        for (Entry target : targets) {
            if (target.get("gPLink") != null) {
                links.addAll(parseGroupPolicyLinks(target.getDn().getName(), target.get("gPLink").getString()));
            }
        }
        return links;
    }

    void addPasswordPolicy(Entry entry) {
        var request = new AddRequestImpl();
        request.setEntry(entry);
        var response = executeAsUser(conn -> conn.add(request));
        checkPasswordPolicyWrite(response, "created", entry.getDn());
    }

    void updatePasswordPolicy(ModifyRequest request) {
        var response = executeAsUser(conn -> conn.modify(request));
        checkPasswordPolicyWrite(response, "updated", request.getName());
    }

    void deletePasswordPolicy(Dn dn) {
        var request = new DeleteRequestImpl();
        request.setName(dn);
        var response = executeAsUser(conn -> conn.delete(request));
        checkPasswordPolicyWrite(response, "deleted", dn);
    }

    private void checkPasswordPolicyWrite(ResultResponse response, String action, Dn dn) {
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> log.info("Password policy {} by {} on {}", action,
                    SecurityContextHolder.getContext().getAuthentication().getName(), dn);
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AD denied the change");
            case NO_SUCH_OBJECT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Directory entry not found");
            case ENTRY_ALREADY_EXISTS, ATTRIBUTE_OR_VALUE_EXISTS, NO_SUCH_ATTRIBUTE, CONSTRAINT_VIOLATION, UNWILLING_TO_PERFORM ->
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "AD rejected the password policy change");
            default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AD did not confirm the change");
        }
    }

    void modifyPasswordPolicySubject(ModifyRequest request, boolean assigned) {
        var response = executeAsUser(conn -> conn.modify(request));
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> log.info("Password policy assignment changed by {} on {}",
                    SecurityContextHolder.getContext().getAuthentication().getName(), request.getName());
            case ATTRIBUTE_OR_VALUE_EXISTS -> {
                if (!assigned) throw new ResponseStatusException(HttpStatus.CONFLICT, "Assignment conflict");
            }
            case NO_SUCH_ATTRIBUTE -> {
                if (assigned) throw new ResponseStatusException(HttpStatus.CONFLICT, "Assignment conflict");
            }
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AD denied the change");
            case NO_SUCH_OBJECT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Directory entry not found");
            case CONSTRAINT_VIOLATION, UNWILLING_TO_PERFORM ->
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "AD rejected the assignment");
            default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AD did not confirm the change");
        }
    }

    @CacheEvict(value = "containers", allEntries = true)
    public String createOrganizationalUnit(String parentDn, String name, String description) throws LdapException {
        Dn parent = requireOrganizationalUnitParent(parentDn);
        Dn dn = organizationalUnitDn(parent, name);
        var entry = new DefaultEntry(dn, "objectClass: top", "objectClass: organizationalUnit");
        entry.add("ou", name);
        if (description != null && !description.isBlank()) entry.add("description", description);
        var request = new AddRequestImpl();
        request.setEntry(entry);
        var response = executeAsUser(conn -> conn.add(request));
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> changeJournalService.record("Created", null, readEntry(dn.getName()), dn.getName());
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AD denied creating the organizational unit");
            case NO_SUCH_OBJECT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Parent organizational unit not found");
            case ENTRY_ALREADY_EXISTS -> throw new ResponseStatusException(HttpStatus.CONFLICT, "Organizational unit already exists");
            case NAMING_VIOLATION, CONSTRAINT_VIOLATION, OBJECT_CLASS_VIOLATION ->
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "AD rejected the organizational unit");
            default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AD did not confirm the creation");
        }
        return dn.getName();
    }

    @CacheEvict(value = "containers", allEntries = true)
    public String relocateOrganizationalUnit(String distinguishedName, String parentDn, String name) throws LdapException {
        Entry unit = requireLocalOrganizationalUnit(distinguishedName);
        Dn source = unit.getDn();
        Dn parent = requireOrganizationalUnitParent(parentDn);
        if (parent.equals(source) || parent.isDescendantOf(source)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The destination is inside the organizational unit");
        }
        Dn target = organizationalUnitDn(parent, name);
        boolean moving = !source.getParent().equals(parent);
        if (!moving && unit.get("ou") != null && name.equals(unit.get("ou").getString())) return source.getName();

        var request = new ModifyDnRequestImpl();
        request.setName(source);
        request.setNewRdn(target.getRdn());
        request.setDeleteOldRdn(true);
        if (moving) request.setNewSuperior(parent);
        var response = executeAsUser(conn -> conn.modifyDn(request));
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> changeJournalService.record(moving ? "Moved" : "Changed", unit,
                    readEntry(target.getName()), target.getName());
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "AD denied the organizational unit relocation");
            case NO_SUCH_OBJECT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Organizational unit or parent not found");
            case ENTRY_ALREADY_EXISTS, NOT_ALLOWED_ON_NON_LEAF, UNWILLING_TO_PERFORM, OBJECT_CLASS_VIOLATION, CONSTRAINT_VIOLATION ->
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "AD rejected the organizational unit relocation");
            case NAMING_VIOLATION, INVALID_DN_SYNTAX -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Invalid destination DN");
            default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AD did not confirm the relocation");
        }
        return target.getName();
    }

    private Dn requireOrganizationalUnitParent(String parentDn) {
        Dn parent = parsePolicyDn(parentDn);
        if (!parent.equals(baseDn) && !parent.isDescendantOf(baseDn)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Parent DN is outside the domain");
        }
        if (!parent.equals(baseDn) && searchWithAttributes(parent, "(objectClass=organizationalUnit)",
                SearchScope.OBJECT, "objectClass").isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Parent organizational unit not found");
        }
        return parent;
    }

    private static Dn organizationalUnitDn(Dn parent, String name) throws LdapException {
        if (name.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid organizational unit name");
        }
        return new Dn("OU=" + javax.naming.ldap.Rdn.escapeValue(name) + "," + parent.getName());
    }

    public void updateOrganizationalUnitDescription(String distinguishedName, String description) throws LdapException {
        Entry unit = requireLocalOrganizationalUnit(distinguishedName);
        ModifyRequest request = new ModifyRequestImpl();
        request.setName(unit.getDn());
        replaceOptionalText(request, "description", description);
        var response = executeAsUser(conn -> conn.modify(request));
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> changeJournalService.record("Changed", unit,
                    readEntry(distinguishedName), distinguishedName);
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "AD denied the organizational unit update");
            case NO_SUCH_OBJECT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Organizational unit not found");
            case CONSTRAINT_VIOLATION, INVALID_ATTRIBUTE_SYNTAX -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "AD rejected the organizational unit description");
            default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AD did not confirm the update");
        }
    }

    @CacheEvict(value = "containers", allEntries = true)
    public void deleteEmptyOrganizationalUnit(String distinguishedName) {
        Entry unit = requireLocalOrganizationalUnit(distinguishedName);
        var request = new DeleteRequestImpl();
        request.setName(unit.getDn());
        var response = executeAsUser(conn -> conn.delete(request));
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> changeJournalService.record("Deleted", unit, null, unit.getDn().getName());
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "AD denied deleting the organizational unit");
            case NO_SUCH_OBJECT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Organizational unit not found");
            case NOT_ALLOWED_ON_NON_LEAF -> throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "The organizational unit is not empty");
            default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AD did not confirm the deletion");
        }
    }

    private Entry requireLocalOrganizationalUnit(String distinguishedName) {
        Dn unit = parsePolicyDn(distinguishedName);
        if (unit.equals(baseDn) || !unit.isDescendantOf(baseDn)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Organizational unit DN is outside the domain");
        }
        var units = searchWithAttributes(unit, "(objectClass=organizationalUnit)", SearchScope.OBJECT, "*");
        if (units.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Organizational unit not found");
        }
        return units.getFirst();
    }

    void updatePrinterMetadata(String distinguishedName, PrinterMetadata metadata) throws LdapException {
        Dn printer;
        try {
            printer = new Dn(distinguishedName);
        } catch (org.apache.directory.api.ldap.model.exception.LdapInvalidDnException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid printer DN", exception);
        }
        if (!printer.isDescendantOf(baseDn) || printer.equals(baseDn)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Printer DN is outside the domain");
        }
        var printers = searchWithAttributes(printer, "(objectClass=printQueue)",
                SearchScope.OBJECT, "*");
        if (printers.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Printer not found");
        }
        ModifyRequest request = new ModifyRequestImpl();
        request.setName(printer);
        replaceOptionalText(request, "description", metadata.description());
        replaceOptionalText(request, "location", metadata.location());
        if (request.getModifications().isEmpty()) return;

        var response = executeAsUser(conn -> conn.modify(request));
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> changeJournalService.record("Changed", printers.getFirst(), readEntry(distinguishedName), distinguishedName);
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AD denied the printer update");
            case NO_SUCH_OBJECT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Printer not found");
            case CONSTRAINT_VIOLATION, INVALID_ATTRIBUTE_SYNTAX ->
                    throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "AD rejected the printer metadata");
            default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AD did not confirm the printer update");
        }
    }

    private static void replaceOptionalText(ModifyRequest request, String attribute, String value) {
        if (value != null) {
            request.replace(attribute, value.isBlank() ? new String[0] : new String[]{value});
        }
    }

    public void unlockUser(String distinguishedName) throws LdapException {
        Dn user;
        try {
            user = new Dn(distinguishedName);
        } catch (org.apache.directory.api.ldap.model.exception.LdapInvalidDnException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid user DN", exception);
        }
        if (!user.isDescendantOf(baseDn) || user.equals(baseDn)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "User DN is outside the domain");
        }
        var users = searchWithAttributes(user, "(&(objectClass=user)(objectCategory=person))",
                SearchScope.OBJECT, "lockoutTime");
        if (users.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        }
        ModifyRequest request = new ModifyRequestImpl();
        request.setName(user);
        request.replace("lockoutTime", "0");
        var response = executeAsUser(conn -> conn.modify(request));
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> log.info("AD user unlocked by {} for {}",
                    SecurityContextHolder.getContext().getAuthentication().getName(), user);
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AD denied the unlock");
            case NO_SUCH_OBJECT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
            default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AD did not confirm the unlock");
        }
    }

    public void renameGroupPolicy(String policyDn, String displayName) throws LdapException {
        Dn policy = parsePolicyDn(policyDn);
        getLocalGroupPolicy(policy, "name");
        String name = displayName == null ? "" : displayName.strip();
        if (name.isEmpty() || name.length() > 255 || name.chars().anyMatch(Character::isISOControl)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid policy name");
        }
        ModifyRequest request = new ModifyRequestImpl();
        request.setName(policy);
        request.replace("displayName", name);
        var response = executeAsUser(conn -> conn.modify(request));
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> log.info("Group policy renamed by {} for {}",
                    SecurityContextHolder.getContext().getAuthentication().getName(), policy);
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AD denied the rename");
            case NO_SUCH_OBJECT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Policy not found");
            case CONSTRAINT_VIOLATION -> throw new ResponseStatusException(HttpStatus.CONFLICT, "AD rejected the name");
            default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AD rejected the rename");
        }
    }

    public Entry getLocalGroupPolicy(Dn policy, String... attributes) throws LdapException {
        if (policy.isDescendantOf(new Dn("CN=Policies,CN=System," + baseDn.getName()))) {
            var entries = searchWithAttributes(policy, "(objectClass=groupPolicyContainer)", SearchScope.OBJECT, attributes);
            if (!entries.isEmpty()) return entries.getFirst();
        }
        throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Policy not found");
    }

    public void changeGroupPolicySections(String policyDn, GroupPolicyOptionsDto.Sections options) throws LdapException {
        Dn policy = parsePolicyDn(policyDn);
        getLocalGroupPolicy(policy, "name");
        if (options.flags() == null || options.userEnabled() == null || options.computerEnabled() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The original flags and both section states are required");
        }
        int expected = options.flags();
        int updated = updateOptionBit(updateOptionBit(expected, 1, !options.userEnabled()), 2, !options.computerEnabled());
        changeGroupPolicyOption(policy, "flags", expected, updated);
    }

    public void changeGroupPolicyInheritance(String targetDn, GroupPolicyOptionsDto.Inheritance options) throws LdapException {
        var target = getGroupPolicyTarget(targetDn);
        if (!target.supportsInheritance() || options.blocked() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Block inheritance is available for domains and OUs");
        }
        if (!Objects.equals(target.inheritanceOptions(), options.options())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Inheritance options changed. Reload the target.");
        }
        int previous = options.options() == null ? 0 : options.options();
        changeGroupPolicyOption(new Dn(target.targetDn()), "gPOptions", options.options(),
                updateOptionBit(previous, 1, options.blocked()));
    }

    static int updateOptionBit(int options, int bit, boolean set) {
        return set ? options | bit : options & ~bit;
    }

    private void changeGroupPolicyOption(Dn target, String attribute, Integer previous, int updated) {
        if (Objects.equals(previous, updated) || (previous == null && updated == 0)) return;

        ModifyRequest request = new ModifyRequestImpl();
        request.setName(target);
        // Keep the delete and add together so a stale value fails the entire request.
        if (previous != null) request.remove(attribute, previous.toString());
        request.add(attribute, Integer.toString(updated));
        var response = executeAsUser(conn -> conn.modify(request));
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> log.info("Group policy {} changed by {} on {}", attribute,
                    SecurityContextHolder.getContext().getAuthentication().getName(), target);
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AD denied the change");
            case NO_SUCH_ATTRIBUTE, ATTRIBUTE_OR_VALUE_EXISTS, CONSTRAINT_VIOLATION ->
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Policy options changed or AD rejected the value");
            case NO_SUCH_OBJECT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Policy target not found");
            default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AD rejected the change");
        }
    }

    public GroupPolicyTargetDto getGroupPolicyTarget(String targetDn) throws LdapException {
        Dn target = parsePolicyDn(targetDn);
        String configurationDn = domainEntry.get("configurationNamingContext").getString();
        Dn sites = new Dn("CN=Sites," + configurationDn);
        String filter;
        if (target.equals(baseDn) || target.isDescendantOf(baseDn) && !target.isDescendantOf(new Dn(configurationDn))) {
            filter = "(|(objectClass=domainDNS)(objectClass=organizationalUnit))";
        } else if (target.isDescendantOf(sites)) {
            filter = "(objectClass=site)";
        } else {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid policy target");
        }

        List<Entry> entries = searchWithAttributes(target, filter, SearchScope.OBJECT, "gPLink", "gPOptions");
        if (entries.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Policy target not found");
        Entry entry = entries.getFirst();
        String revision = entry.get("gPLink") == null ? "" : entry.get("gPLink").getString();
        var options = entry.get("gPOptions");
        return new GroupPolicyTargetDto(entry.getDn().getName(), revision,
                parseGroupPolicyLinks(entry.getDn().getName(), revision), !filter.equals("(objectClass=site)"),
                options == null ? null : Integer.valueOf(options.getString()));
    }

    public void changeGroupPolicyLink(String targetDn, String revision, String policyDn, boolean remove,
                                      int order, boolean enabled, boolean enforced) throws LdapException {
        GroupPolicyTargetDto target = getGroupPolicyTarget(targetDn);
        if (!target.revision().equals(revision)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Policy links changed. Reload the target.");
        }

        Dn policy = parsePolicyDn(policyDn);
        if (!remove) getLocalGroupPolicy(policy, "name");

        String replacement = changePolicyLinkValue(revision, policy, remove, order, enabled, enforced);
        if (replacement.equals(revision)) return;

        ModifyRequest request = new ModifyRequestImpl();
        request.setName(new Dn(target.targetDn()));
        // LDAP applies both modifications atomically. Deleting the exact previous value checks for concurrent edits.
        if (!revision.isEmpty()) request.remove("gPLink", revision);
        if (!replacement.isEmpty()) request.add("gPLink", replacement);
        var response = executeAsUser(conn -> conn.modify(request));
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> log.info("Group policy link changed by {} on {} for {}",
                    SecurityContextHolder.getContext().getAuthentication().getName(), target.targetDn(), policy);
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AD denied the link change");
            case NO_SUCH_ATTRIBUTE, ATTRIBUTE_OR_VALUE_EXISTS, CONSTRAINT_VIOLATION ->
                    throw new ResponseStatusException(HttpStatus.CONFLICT, "Policy links changed or AD rejected the value");
            case NO_SUCH_OBJECT -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Policy target not found");
            default -> throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "AD rejected the link change");
        }
    }

    static String changePolicyLinkValue(String value, Dn policy, boolean remove, int order,
                                        boolean enabled, boolean enforced) {
        var matcher = GROUP_POLICY_LINK.matcher(value);
        List<String> entries = new ArrayList<>();
        int cursor = 0;
        String existing = null;
        int previousOptions = 0;
        while (matcher.find()) {
            if (matcher.start() != cursor) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Unexpected gPLink format");
            }
            cursor = matcher.end();
            if (parsePolicyDn(matcher.group(1)).equals(policy)) {
                if (existing != null) throw new ResponseStatusException(HttpStatus.CONFLICT, "Duplicate policy link");
                existing = matcher.group(1);
                previousOptions = Integer.parseInt(matcher.group(2));
            } else {
                entries.add(matcher.group());
            }
        }
        if (!value.isBlank() && cursor != value.length()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Unexpected gPLink format");
        }
        if (remove) return existing == null ? value : String.join("", entries);
        if (order < 1 || order > entries.size() + 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid policy link order");
        }
        String dn = existing == null ? policy.getName() : existing;
        if (dn.indexOf('[') >= 0 || dn.indexOf(']') >= 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported policy DN");
        }
        int options = (previousOptions & ~3) | (enabled ? 0 : 1) | (enforced ? 2 : 0);
        entries.add(order - 1, "[LDAP://" + dn + ";" + options + "]");
        return String.join("", entries);
    }

    private static Dn parsePolicyDn(String value) {
        if (value == null || value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A distinguished name is required");
        }
        try {
            return new Dn(value);
        } catch (org.apache.directory.api.ldap.model.exception.LdapInvalidDnException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid distinguished name", exception);
        }
    }

    public GroupPolicyInheritanceReport getGroupPolicyInheritanceReport(
            String targetDn, String siteDn, String computerHost, String userDn, LoopbackMode requestedMode)
            throws LdapException {
        Entry user = resolvePolicyUser(userDn);
        String reportUser = user == null ? null : user.getDn().getName();
        Set<String> userSids = user == null ? Set.of() : policyAccountSids(user);
        PolicyComputer selectedComputer = resolvePolicyComputer(computerHost);
        String computer = selectedComputer == null ? null : selectedComputer.host();
        Dn target = parsePolicyDn(targetDn);
        GroupPolicyTargetDto site = siteDn == null || siteDn.isBlank() ? null : getGroupPolicyTarget(siteDn);
        if (site != null && site.supportsInheritance()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "The site DN must identify an AD site");
        }
        String reportSite = site == null ? null : site.targetDn();
        var targetLinks = collectGroupPolicyInheritance(target, site);
        LoopbackMode mode = resolveLoopbackMode(requestedMode, user, selectedComputer);
        List<ScopedPolicyLink> links;
        if (mode == LoopbackMode.MERGE || mode == LoopbackMode.REPLACE) {
            var userLinks = mode == LoopbackMode.MERGE
                    ? collectGroupPolicyInheritance(user.getDn().getParent(), site, false) : List.<GroupPolicyLinkDto>of();
            var computerLinks = collectGroupPolicyInheritance(selectedComputer.dn().getParent(), site, false);
            links = loopbackLinks(mode, userLinks, computerLinks);
        } else {
            links = reportTargetLinks(targetLinks, selectedComputer != null);
        }
        var rows = new ArrayList<GroupPolicyInheritanceReport.Row>(links.size() + 1);
        if (computer != null) {
            var credentials = policyCredentials();
            var sid = user == null ? null : user.get("objectSid");
            String userSid = sid == null ? null : GroupPolicyApplyPermissions.decodeSid(sid.getBytes());
            rows.add(GroupPolicyLocalRsop.read(computer, credentials.principal(), credentials.password(), user != null, userSid));
        }
        if (links.isEmpty()) {
            return new GroupPolicyInheritanceReport(target.getName(), reportSite, reportUser, computer, mode, rows);
        }

        Map<javax.naming.ldap.LdapName, Entry> policies = new HashMap<>();
        var policyBase = new Dn("CN=Policies,CN=System," + baseDn.getName());
        for (Entry entry : search(policyBase, "(objectClass=groupPolicyContainer)", SearchScope.ONELEVEL,
                null, GroupPolicyApplyPermissions.daclOnly(), "displayName", "flags", "versionNumber",
                "gPCWQLFilter", "gPCUserExtensionNames", "gPCMachineExtensionNames", "nTSecurityDescriptor")) {
            var key = policyDnKey(entry.getDn().getName());
            if (key != null) policies.put(key, entry);
        }
        var filters = new HashMap<String, WmiFilter>();
        for (var scoped : links) {
            var link = scoped.link();
            Entry policy = policies.get(policyDnKey(link.policyDn()));
            var displayName = policy == null ? null : policy.get("displayName");
            Long flags = policyNumber(policy, "flags");
            Long version = policyNumber(policy, "versionNumber");
            Integer userVersion = version == null ? null : (int) (version >>> 16) & 0xffff;
            Integer computerVersion = version == null ? null : (int) (version & 0xffff);
            var userExtensions = policy == null ? null : policy.get("gPCUserExtensionNames");
            var computerExtensions = policy == null ? null : policy.get("gPCMachineExtensionNames");
            var filter = policy == null ? null : policy.get("gPCWQLFilter");
            WmiFilter wmi = reportWmiFilter(filter == null ? null : filter.getString(), filters, computer);
            var descriptor = policy == null ? null : policy.get("nTSecurityDescriptor");
            var permissions = GroupPolicyApplyPermissions.read(descriptor == null ? null : descriptor.getBytes());
            Boolean userEnabled = flags == null ? null : (flags & 1) == 0;
            Boolean computerEnabled = flags == null ? null : (flags & 2) == 0;
            EffectiveApply effective = user == null ? null : GroupPolicyApplyPermissions.effective(permissions, userSids);
            EffectiveApply computerEffective = selectedComputer == null ? null
                    : GroupPolicyApplyPermissions.effective(permissions, selectedComputer.tokenSids());
            Applicability applicability = user == null || selectedComputer == null ? null
                    : mode == LoopbackMode.UNAVAILABLE ? Applicability.UNDETERMINED
                    : evaluateSectionApplicability(userEnabled, userVersion,
                            userExtensions == null ? null : userExtensions.getString(), effective, wmi.status());
            Applicability computerApplicability = selectedComputer == null || scoped.source() == PolicySource.USER
                    ? null : evaluateSectionApplicability(computerEnabled, computerVersion,
                            computerExtensions == null ? null : computerExtensions.getString(), computerEffective, wmi.status());
            rows.add(new GroupPolicyInheritanceReport.Row(link,
                    displayName == null ? null : displayName.getString(),
                    userEnabled,
                    computerEnabled,
                    userVersion,
                    computerVersion, wmi,
                    permissions, effective, applicability, computerEffective, computerApplicability, scoped.source(), null));
        }
        return new GroupPolicyInheritanceReport(target.getName(), reportSite, reportUser, computer, mode, rows);
    }

    static javax.naming.ldap.LdapName policyDnKey(String dn) {
        try {
            return new javax.naming.ldap.LdapName(dn);
        } catch (javax.naming.InvalidNameException exception) {
            return null;
        }
    }

    record ScopedPolicyLink(GroupPolicyLinkDto link, PolicySource source) {}

    static List<ScopedPolicyLink> reportTargetLinks(List<GroupPolicyLinkDto> links, boolean processingOrder) {
        if (!processingOrder) {
            return links.stream().map(link -> new ScopedPolicyLink(link, null)).toList();
        }
        var result = new ArrayList<ScopedPolicyLink>(links.size());
        appendPolicyPass(result, links, null);
        return result;
    }

    static List<ScopedPolicyLink> loopbackLinks(LoopbackMode mode, List<GroupPolicyLinkDto> userLinks,
                                                  List<GroupPolicyLinkDto> computerLinks) {
        var result = new ArrayList<ScopedPolicyLink>();
        if (mode == LoopbackMode.MERGE) appendPolicyPass(result, userLinks, PolicySource.USER);
        appendPolicyPass(result, computerLinks, PolicySource.COMPUTER);
        return result;
    }

    private static void appendPolicyPass(List<ScopedPolicyLink> result, List<GroupPolicyLinkDto> links,
                                         PolicySource source) {
        // The inheritance collector visits the nearest scope first. Each policy pass processes
        // non-enforced links in reverse order, then enforced links in their collected order.
        for (var link : links.reversed()) {
            if (!link.enforced()) result.add(new ScopedPolicyLink(link, source));
        }
        for (var link : links) {
            if (link.enforced()) result.add(new ScopedPolicyLink(link, source));
        }
    }

    private LoopbackMode resolveLoopbackMode(LoopbackMode requested, Entry user, PolicyComputer computer) {
        if (requested == LoopbackMode.UNAVAILABLE || requested != null && (user == null || computer == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Loopback mode requires a user and computer");
        }
        if (user == null || computer == null) return null;
        if (requested != null) return requested;
        var credentials = policyCredentials();
        String value = GroupPolicyWinRm.execute(computer.host(), credentials.principal(), credentials.password(), """
                $ErrorActionPreference = 'Stop'
                $key = [Microsoft.Win32.Registry]::LocalMachine.OpenSubKey('SOFTWARE\\Policies\\Microsoft\\Windows\\System')
                if ($null -eq $key) { '0'; exit 0 }
                try {
                    if ($key.GetValueNames() -notcontains 'UserPolicyMode') { '0'; exit 0 }
                    if ($key.GetValueKind('UserPolicyMode') -eq 'DWord') { $key.GetValue('UserPolicyMode') }
                } finally { $key.Dispose() }
                """);
        return switch (value) {
            case "0" -> LoopbackMode.NORMAL;
            case "1" -> LoopbackMode.MERGE;
            case "2" -> LoopbackMode.REPLACE;
            default -> LoopbackMode.UNAVAILABLE;
        };
    }

    static Applicability evaluateApplicability(Boolean sectionEnabled, EffectiveApply access, WmiFilter.Status wmi) {
        if (Boolean.FALSE.equals(sectionEnabled) || access == EffectiveApply.DENIED || wmi == WmiFilter.Status.NO_MATCH) {
            return Applicability.DOES_NOT_APPLY;
        }
        if (Boolean.TRUE.equals(sectionEnabled) && access == EffectiveApply.ALLOWED
                && (wmi == WmiFilter.Status.MATCH || wmi == WmiFilter.Status.NOT_REPORTED)) {
            return Applicability.APPLIES;
        }
        return Applicability.UNDETERMINED;
    }

    static Applicability evaluateSectionApplicability(Boolean sectionEnabled, Integer version, String extensions,
                                                     EffectiveApply access, WmiFilter.Status wmi) {
        if (extensions == null || extensions.isBlank()) {
            if (version == null) {
                // Without either attribute, the LDAP data does not establish that the section contains settings.
                return evaluateApplicability(Boolean.FALSE.equals(sectionEnabled) ? false : null, access, wmi);
            }
            if (version == 0) return Applicability.DOES_NOT_APPLY;
        }
        // A zero version can result from counter rollover when extensions are still registered.
        return evaluateApplicability(sectionEnabled, access, wmi);
    }

    private Entry resolvePolicyUser(String userDn) throws LdapException {
        if (userDn == null || userDn.isBlank()) return null;
        Dn dn = parsePolicyDn(userDn);
        if (!dn.isDescendantOf(baseDn) || dn.equals(baseDn)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected a user DN in this domain");
        }
        var entries = searchWithAttributes(dn, "(&(objectClass=user)(objectCategory=person))",
                SearchScope.OBJECT, "objectSid", "tokenGroups", "sIDHistory");
        if (entries.isEmpty()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found");
        return entries.getFirst();
    }

    private static Set<String> policyAccountSids(Entry entry) {
        var groups = entry.get("tokenGroups");
        var account = entry.get("objectSid");
        if (groups == null || groups.size() == 0 || account == null) return Set.of();

        var sids = new HashSet<>(Set.of("S-1-1-0", "S-1-5-11"));
        for (var attribute : java.util.Arrays.asList(account, groups, entry.get("sIDHistory"))) {
            if (attribute == null) continue;
            for (var value : attribute) {
                if (value.isHumanReadable()) return Set.of();
                String sid = GroupPolicyApplyPermissions.decodeSid(value.getBytes());
                if (sid == null) return Set.of();
                sids.add(sid);
            }
        }
        return sids;
    }

    private record PolicyComputer(String host, Dn dn, Set<String> tokenSids) {}

    private PolicyComputer resolvePolicyComputer(String computerHost) throws LdapException {
        if (computerHost == null || computerHost.isBlank()) return null;
        String host = computerHost.strip().toLowerCase(Locale.ROOT);
        if (host.length() > 253 || !host.matches("[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?")
                || !host.endsWith("." + domainName.toLowerCase(Locale.ROOT))) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected the DNS name of a computer in this domain");
        }
        String filter = "(&(objectClass=computer)(dNSHostName=" + host + "))";
        var computers = searchWithAttributes(baseDn, filter, SearchScope.SUBTREE, "1.1");
        if (computers.size() != 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Expected the DNS name of a computer in this domain");
        }
        // Active Directory computes tokenGroups for a base-object search.
        var accounts = searchWithAttributes(computers.getFirst().getDn(), filter, SearchScope.OBJECT,
                "objectSid", "tokenGroups", "sIDHistory");
        return new PolicyComputer(host, computers.getFirst().getDn(), accounts.isEmpty() ? Set.of() : policyAccountSids(accounts.getFirst()));
    }

    private WmiFilter reportWmiFilter(String reference, Map<String, WmiFilter> filters, String computer) throws LdapException {
        if (reference == null || reference.isBlank()) return parseWmiFilterReference(reference);
        WmiFilter cached = filters.get(reference);
        if (cached != null) return cached;

        WmiFilter parsed = parseWmiFilterReference(reference);
        WmiFilter result = parsed;
        if (domainName.equalsIgnoreCase(parsed.domain())) {
            String id = parsed.id().toString().toUpperCase(Locale.ROOT);
            Dn dn = new Dn("CN={" + id + "},CN=SOM,CN=WMIPolicy,CN=System," + baseDn.getName());
            var entries = searchWithAttributes(dn, "(objectClass=msWMI-Som)", SearchScope.OBJECT, "msWMI-Name", "msWMI-Parm2");
            if (!entries.isEmpty()) {
                var name = entries.getFirst().get("msWMI-Name");
                var definition = entries.getFirst().get("msWMI-Parm2");
                var status = computer == null ? WmiFilter.Status.CONFIGURED
                        : evaluateWmiFilter(computer, definition == null ? null : definition.getString());
                result = new WmiFilter(status, parsed.domain(), parsed.id(),
                        name == null ? null : name.getString());
            }
        }
        filters.put(reference, result);
        return result;
    }

    private WmiFilter.Status evaluateWmiFilter(String computer, String definition) {
        var credentials = policyCredentials();
        return GroupPolicyWql.evaluate(computer, credentials.principal(), credentials.password(), definition);
    }

    private record PolicyCredentials(String principal, String password) {}

    private PolicyCredentials policyCredentials() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String username = authentication.getName();
        String service = normalizeService(authentication.getDetails() instanceof String details ? details : null);
        String password = vaultService.getPassword(service, username);
        if (password == null && !"legacy".equals(service)) {
            password = vaultService.getPassword(username);
        }
        String principal = username.contains("@") || username.contains("\\")
                ? username : username + "@" + domainName;
        return new PolicyCredentials(principal, password);
    }

    private static final java.util.regex.Pattern WMI_FILTER_REFERENCE = java.util.regex.Pattern.compile(
            "^\\[([A-Za-z0-9.-]{1,253});\\{([0-9A-Fa-f]{8}(?:-[0-9A-Fa-f]{4}){3}-[0-9A-Fa-f]{12})};[^;\\[\\]]*\\]$");

    static WmiFilter parseWmiFilterReference(String reference) {
        if (reference == null || reference.isBlank()) {
            return new WmiFilter(WmiFilter.Status.NOT_REPORTED, null, null, null);
        }
        var match = WMI_FILTER_REFERENCE.matcher(reference.strip());
        if (!match.matches()) return new WmiFilter(WmiFilter.Status.INVALID_REFERENCE, null, null, null);
        return new WmiFilter(WmiFilter.Status.UNRESOLVED, match.group(1).toLowerCase(Locale.ROOT),
                UUID.fromString(match.group(2)), null);
    }

    private static Long policyNumber(Entry policy, String attribute) throws LdapException {
        var value = policy == null ? null : policy.get(attribute);
        if (value == null) return null;
        try {
            long number = Long.parseLong(value.getString());
            return number < Integer.MIN_VALUE || number > 0xffffffffL ? null : number;
        } catch (NumberFormatException exception) {
            return null;
        }
    }

    public List<GroupPolicyLinkDto> getGroupPolicyInheritance(String targetDn) throws LdapException {
        return collectGroupPolicyInheritance(parsePolicyDn(targetDn), null);
    }

    private List<GroupPolicyLinkDto> collectGroupPolicyInheritance(Dn target, GroupPolicyTargetDto site) throws LdapException {
        return collectGroupPolicyInheritance(target, site, true);
    }

    private List<GroupPolicyLinkDto> collectGroupPolicyInheritance(Dn target, GroupPolicyTargetDto site,
                                                                   boolean requireScope) throws LdapException {
        if (!target.equals(baseDn) && !target.isDescendantOf(baseDn)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Target is outside the AD search base");
        }
        List<GroupPolicyLinkDto> result = new ArrayList<>();
        boolean inheritanceBlocked = false;
        for (Dn current = target; current.size() >= baseDn.size(); current = current.getParent()) {
            List<Entry> scopes = searchWithAttributes(current,
                    "(|(objectClass=domainDNS)(objectClass=organizationalUnit))",
                    SearchScope.OBJECT, "gPLink", "gPOptions");
            if (scopes.isEmpty()) {
                if (requireScope && current.equals(target)) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Domain or OU not found");
                }
                continue;
            }

            Entry scope = scopes.getFirst();
            if (scope.get("gPLink") != null) {
                result.addAll(inheritedPolicyLinks(
                        parseGroupPolicyLinks(current.getName(), scope.get("gPLink").getString()), inheritanceBlocked));
            }
            if (scope.get("gPOptions") != null) {
                inheritanceBlocked |= (Integer.parseInt(scope.get("gPOptions").getString()) & 1) != 0;
            }
        }
        if (site != null) result.addAll(inheritedPolicyLinks(site.links(), inheritanceBlocked));
        return result;
    }

    static List<GroupPolicyLinkDto> inheritedPolicyLinks(List<GroupPolicyLinkDto> links, boolean blocked) {
        return links.stream().filter(link -> link.enabled() && (!blocked || link.enforced())).toList();
    }

    private static final java.util.regex.Pattern GROUP_POLICY_LINK = java.util.regex.Pattern.compile("\\[LDAP://([^\\]]+);([0-9]+)\\]",
                java.util.regex.Pattern.CASE_INSENSITIVE);

    static List<GroupPolicyLinkDto> parseGroupPolicyLinks(String targetDn, String value) {
        var matcher = GROUP_POLICY_LINK.matcher(value);
        List<GroupPolicyLinkDto> links = new ArrayList<>();
        while (matcher.find()) {
            int options = Integer.parseInt(matcher.group(2));
            links.add(new GroupPolicyLinkDto(matcher.group(1), targetDn, links.size() + 1,
                    (options & 1) == 0, (options & 2) != 0));
        }
        return links;
    }

    @SneakyThrows
    public List<Entry> searchWithAttributes(String filter, String... attributes) {
        return search(baseDn, filter, SearchScope.SUBTREE, null, attributes);
    }

    @SneakyThrows
    public List<Entry> searchWithAttributes(Dn dn, String filter, SearchScope searchScope, String... attributes) {
        return search(dn, filter, searchScope, null, attributes);
    }

    @SneakyThrows
    public List<Entry> search(Dn dn, String filter, SearchScope searchScope, Sort sort, String... attributes) {
        return search(dn, filter, searchScope, sort, null, attributes);
    }

    private List<Entry> search(Dn dn, String filter, SearchScope searchScope, Sort sort, Control control,
                               String... attributes) {
        return executeAsUser(conn -> {
            List<Entry> list = new ArrayList<>();
            int pageSize = 100;

            SearchRequest searchRequest = new SearchRequestImpl();
            searchRequest.setBase(dn);
            searchRequest.setFilter(filter);
            searchRequest.setScope(searchScope);
            searchRequest.addAttributes(attributes);
            searchRequest.setTimeLimit(0);
            if (control != null) searchRequest.addControl(control);

            // 1. Настройка сортировки
            String sortKey = "cn";
            boolean reverseOrder = false;
            if (sort != null && sort.isSorted()) {
                Sort.Order order = sort.iterator().next();
                sortKey = order.getProperty();
                reverseOrder = order.isDescending();
            }

            SortRequest sortControl = new SortRequestImpl();
            sortControl.addSortKey(new SortKey(sortKey, "2.5.13.1", reverseOrder)); // 2.5.13.1 - стандартное правило сопоставления
            searchRequest.addControl(sortControl);

            // 2. Настройка пагинации
            PagedResults pagedControl = new PagedResultsImpl();
            pagedControl.setSize(pageSize);
            searchRequest.addControl(pagedControl);

            byte[] cookie = null;

            do {
                // ОБЯЗАТЕЛЬНО обновляем куку в контроле перед каждым поиском
                pagedControl.setCookie(cookie);

                try (SearchCursor cursor = conn.search(searchRequest)) {
                    while (cursor.next()) {
                        Response response = cursor.get();
                        if (response instanceof SearchResultEntry) {
                            list.add(((SearchResultEntry) response).getEntry().clone());
                        }
                    }

                    // 3. Получение новой куки из ответа сервера
                    SearchResultDone done = cursor.getSearchResultDone();
                    PagedResults responseControl = (PagedResults) done.getControl(PagedResults.OID);

                    if (responseControl != null) {
                        cookie = responseControl.getCookie();
                    } else {
                        cookie = null;
                    }
                }
            } while (cookie != null && cookie.length > 0);

            return list;
        });
    }

    @SneakyThrows
    public Page<Entry> searchPage(Dn dn, String filter, SearchScope searchScope, Pageable pageable, String... attributes) {
        // 1. Получаем общее количество (Total)
        long totalElements = count(dn, filter, searchScope);

        if (totalElements == 0) {
            return new PageImpl<>(Collections.emptyList(), pageable, 0);
        }

        // 2. Получаем контент страницы
        List<Entry> content = executeAsUser(conn -> {
            List<Entry> pageList = new ArrayList<>();
            int pageSize = pageable.getPageSize();
            int offset = (int) pageable.getOffset();
            int currentCount = 0;

            SearchRequest request = new SearchRequestImpl();
            request.setBase(dn);
            request.setFilter(filter);
            request.setScope(searchScope);
            request.addAttributes(attributes);
            request.setTimeLimit(0);

            // Настройка сортировки (важно для стабильности страниц)
            String sortKey = "cn";
            boolean isDesc = false;
            if (pageable.getSort().isSorted()) {
                Sort.Order order = pageable.getSort().iterator().next();
                sortKey = order.getProperty();
                isDesc = order.isDescending();
            }
            SortRequest sortControl = new SortRequestImpl();
            sortControl.addSortKey(new SortKey(sortKey, "2.5.13.1", isDesc));
            request.addControl(sortControl);

            // Настройка пагинации
            PagedResults pagedControl = new PagedResultsImpl();
            pagedControl.setSize(pageSize);
            request.addControl(pagedControl);

            byte[] cookie = null;

            outerLoop: // Метка для выхода из всех циклов сразу
            do {
                pagedControl.setCookie(cookie);
                request.removeControl(pagedControl);
                pagedControl.setCookie(cookie);
                request.addControl(pagedControl);

                try (SearchCursor cursor = conn.search(request)) {
                    while (cursor.next()) {
                        // Если мы дошли до нужного смещения (offset)
                        if (currentCount >= offset) {
                            Response response = cursor.get();
                            if (response instanceof SearchResultEntry) {
                                Entry entry = ((SearchResultEntry) response).getEntry();
                                pageList.add(entry.clone());
                            }
                        }

                        currentCount++;

                        // Если страница заполнена - ПРЕРЫВАЕМ всё
                        if (pageList.size() >= pageSize) {
                            break outerLoop;
                        }
                    }

                    SearchResultDone done = cursor.getSearchResultDone();
                    PagedResults responseControl = (PagedResults) done.getControl(PagedResults.OID);
                    cookie = (responseControl != null) ? responseControl.getCookie() : null;
                }
            } while (cookie != null && cookie.length > 0);

            return pageList;
        });

        return new PageImpl<>(content, pageable, totalElements);
    }

    @SneakyThrows
    public void add(Entry entry) {
        Entry after = entry.clone();
        var response = executeAsUser(conn -> {
            AddRequest addRequest = new AddRequestImpl();
            addRequest.setEntry(entry);
            addRequest.addControl(new ManageDsaITImpl());
            return conn.add(addRequest);
        });
        if (response == null || response.getLdapResult() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Directory did not confirm creation");
        }
        switch (response.getLdapResult().getResultCode()) {
            case SUCCESS -> { }
            case ENTRY_ALREADY_EXISTS -> throw new ResponseStatusException(HttpStatus.CONFLICT, "Entry already exists");
            case INSUFFICIENT_ACCESS_RIGHTS -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "AD denied creation");
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "AD rejected creation");
        }
        changeJournalService.record("Created", null, after, entry.getDn().getName());
    }

    @SneakyThrows
    public void update(ModifyRequest modifyRequest) {
        Entry before = readEntry(modifyRequest.getName().getName());
        executeAsUser(conn -> {
            conn.modify(modifyRequest);
            return null;
        });
        Entry after = readEntry(modifyRequest.getName().getName());
        changeJournalService.record("Changed", before, after, modifyRequest.getName().getName());
    }

    @SneakyThrows
    public void delete(Entry entry) {
        Entry before = readEntry(entry.getDn().getName());
        executeAsUser(conn -> {
            conn.delete(entry.getDn());
            return null;
        });
        changeJournalService.record("Deleted", before, null, entry.getDn().getName());
    }

    public String getComputersContainer() {
        String result = getWellKnownObjects().stream().filter(c -> c.startsWith(ContainerComputers)).collect(Collectors.toList()).get(0);
        return result.replace(ContainerComputers, "");
    }

    public String getUsersContainer() {
        String result = getWellKnownObjects().stream().filter(c -> c.startsWith(ContainerUsers)).collect(Collectors.toList()).get(0);
        return result.replace(ContainerUsers, "");
    }

    public List<String> getWellKnownObjects() {
        List<String> list = new ArrayList<>();

        List<Entry> result = search("(objectclass=domain)", SearchScope.OBJECT);
        Optional<Entry> entry = result.stream().findFirst();

        if (entry.isPresent()) {
            for (Value v : entry.get().get("wellknownobjects")) {
                list.add(v.toString());
            }
        }

        return list;
    }

    @SneakyThrows
    public void updateProperty(String dn, String name, String value) {
        Entry before = readEntry(dn);
        executeAsUser(conn -> {
            Attribute attribute = new DefaultAttribute(name, value);
            Modification modification = new DefaultModification(ModificationOperation.REPLACE_ATTRIBUTE, attribute);
            conn.modify(dn, modification);
            return null;
        });
        Entry after = readEntry(dn);
        changeJournalService.record("Changed", before, after, dn);
    }

    void updateAdPassword(ModifyRequest request) {
        var response = executeAsUser(conn -> conn.modify(request));
        if (!isSuccessful(response)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "AD rejected the password reset");
        }
    }

    boolean updateAccountControl(Entry before, int current, int next) {
        var request = new ModifyRequestImpl();
        request.setName(before.getDn());
        // Check the previous value in the same LDAP operation as the write.
        request.remove("userAccountControl", Integer.toString(current));
        request.add("userAccountControl", Integer.toString(next));
        var response = executeAsUser(conn -> conn.modify(request));
        if (!isSuccessful(response)) return false;
        String dn = before.getDn().getName();
        changeJournalService.record("Changed", before, readEntry(dn), dn);
        return true;
    }

    Entry requireEntry(Dn dn) {
        return search(dn, "(objectClass=*)", SearchScope.OBJECT).stream()
                .findFirst().orElseThrow(() -> new IllegalStateException("Created entry is not readable"));
    }

    private Entry readEntry(String dn) {
        try {
            List<Entry> entries = search(new Dn(dn), "(objectClass=*)", SearchScope.OBJECT);
            return entries == null || entries.isEmpty() ? null : entries.get(0).clone();
        } catch (Exception exception) {
            return null;
        }
    }

    @Cacheable(value = "containers")
    public Containers getContainers() {
        Containers containers = new Containers();

        List<Entry> list = search("(objectclass=*)", SearchScope.ONELEVEL);
        for (Entry entry : list) {
            if (entry.get("name") != null
                    && (entry.get("showInAdvancedViewOnly") == null
                    || entry.get("showInAdvancedViewOnly").get().getString().equalsIgnoreCase("false"))) {

                Container container = new Container(entry.get("name").get().getString(), entry.get("distinguishedName").get().getString(), null);
                containers.getContainers().add(container);

                getChild(containers, container);
            }
        }

        return containers;
    }

    @SneakyThrows
    private void getChild(Containers containers, Container parent) {

        List<Entry> list = search(new Dn(parent.getDistinguishedName()), "(objectclass=*)", SearchScope.ONELEVEL);
        for (Entry entry : list) {

            boolean organizationalUnit = false;
            for (Value v : entry.get("objectClass")) {
                if (v.getString().equalsIgnoreCase("organizationalUnit"))
                    organizationalUnit = true;
            }

            if (entry.get("name") != null && organizationalUnit) {
                Container container = new Container(entry.get("name").get().getString(), entry.get("distinguishedName").get().getString(), parent);
                containers.getContainers().add(container);
                getChild(containers, container);
            }
        }
    }

    @SneakyThrows
    public PageResponse<AuditDto> getAudit(Pageable pageable, Map<String, String> filters) {
        List<AuditDto> list = getAuditList(filters);

        if (list.isEmpty()) {
            return new PageResponse<>(Collections.emptyList(), pageable.getPageNumber(), pageable.getPageSize(), 0, 0);
        }

        int start = (int) pageable.getOffset();
        int end = Math.min(start + pageable.getPageSize(), list.size());

        if (start >= list.size()) {
            return new PageResponse<>(Collections.emptyList(), pageable.getPageNumber(), pageable.getPageSize(), list.size(), 0);
        }

        List<AuditDto> pageContent = list.subList(start, end);
        int totalPages = (int) Math.ceil((double) list.size() / pageable.getPageSize());
        return new PageResponse<>(pageContent, pageable.getPageNumber(), pageable.getPageSize(), list.size(), totalPages);
    }

    @SneakyThrows
    public List<AuditDto> getAuditList(Map<String, String> filters) {

        LocalDate startDateFilter = filters.get("startDate") != null ? LocalDate.parse(filters.get("startDate")) : LocalDate.now();
        LocalDate endDateFilter = filters.get("endDate") != null ? LocalDate.parse(filters.get("endDate")) : LocalDate.now();

        String startDate = startDateFilter.atStartOfDay(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyyMMdd000000.0Z"));
        String endDate = endDateFilter.atStartOfDay(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyyMMdd235959.0Z"));

        List<Entry> list = search(baseDn, "(&(whenChanged>=" + startDate + ")(whenChanged<=" + endDate + "))", SearchScope.SUBTREE);
        List<AuditDto> content = new ArrayList<>();

        if (!list.isEmpty()) {
            for (Entry entry : list) {
                AuditDto item = new AuditDto();

                item.setName(entry.get("name") != null ? entry.get("name").get().getString() : entry.getDn().getRdn().getName());
                item.setDistinguishedName(entry.getDn().getName());
                if (entry.get("objectclass") != null) {
                    item.setObjectClass(entry.get("objectclass").get().getString());
                }

                Value whenCreatedValue = entry.get("whencreated") != null ? entry.get("whencreated").get() : null;
                Value whenChangedValue = entry.get("whenchanged") != null ? entry.get("whenchanged").get() : null;

                var formatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss'.0Z'");
                if (whenCreatedValue != null) item.setWhenCreated(LocalDateTime.parse(whenCreatedValue.getString(), formatter));
                if (whenChangedValue != null) item.setWhenChanged(LocalDateTime.parse(whenChangedValue.getString(), formatter));
                if (item.getWhenCreated() != null && item.getWhenChanged() != null) {
                    item.setAction(item.getWhenChanged().isAfter(item.getWhenCreated()) ? "Changed" : "Created");
                }
                content.add(item);
            }
        }
        String nameFilter = filters.getOrDefault("name", "");
        String distinguishedNameFilter = filters.getOrDefault("distinguishedName", "");
        String actionFilter = filters.getOrDefault("action", "");
        content.removeIf(item -> (!nameFilter.isBlank()
                        && (item.getName() == null || !item.getName().toLowerCase().contains(nameFilter.toLowerCase())))
                || (!distinguishedNameFilter.isBlank()
                        && (item.getDistinguishedName() == null
                        || !item.getDistinguishedName().toLowerCase().contains(distinguishedNameFilter.toLowerCase())))
                || (!actionFilter.isBlank() && !actionFilter.equalsIgnoreCase("All")
                        && (item.getAction() == null || !item.getAction().equalsIgnoreCase(actionFilter))));
        content.sort(Comparator.comparing(AuditDto::getWhenChanged, Comparator.nullsLast(Comparator.reverseOrder())));
        return content;
    }

    public DomainHealthDto getDomainHealth() {
        LocalDateTime checkedAt = LocalDateTime.now();
        List<DomainHealthDto.DomainHealthCheckDto> checks = new ArrayList<>();
        Entry root = null;

        try {
            root = getRootDse();
            checks.add(check(root != null ? "HEALTHY" : "ERROR", "LDAP",
                    root != null ? "LDAP root DSE is available" : "LDAP root DSE is unavailable"));
        } catch (Exception exception) {
            checks.add(check("ERROR", "LDAP", "LDAP check failed: " + safeMessage(exception)));
        }

        checks.add(checkControllers());
        checks.add(checkReplication());
        checks.add(checkDns());
        checks.add(checkFileServices());
        checks.add(checkTime(root));
        checks.add(checkCertificate());

        String overallStatus = checks.stream().anyMatch(item -> "ERROR".equals(item.getStatus()))
                ? "ERROR" : checks.stream().anyMatch(item -> "WARNING".equals(item.getStatus()))
                ? "WARNING" : "HEALTHY";
        return new DomainHealthDto(overallStatus, checkedAt, checks);
    }

    private DomainHealthDto.DomainHealthCheckDto checkControllers() {
        try {
            List<Entry> controllers = search(new Dn("CN=Sites,CN=Configuration," + defaultNamingContext),
                    "(objectClass=server)", SearchScope.SUBTREE);
            int count = controllers == null ? 0 : controllers.size();
            return check(count > 0 ? "HEALTHY" : "WARNING", "DOMAIN_CONTROLLERS",
                    count > 0 ? count + " domain controller(s) discovered" : "No domain controllers discovered");
        } catch (Exception exception) {
            return check("ERROR", "DOMAIN_CONTROLLERS", "Controller discovery failed: " + safeMessage(exception));
        }
    }

    private DomainHealthDto.DomainHealthCheckDto checkReplication() {
        try {
            List<Entry> namingContexts = searchWithAttributes(new Dn(defaultNamingContext), "(objectClass=*)",
                    SearchScope.OBJECT, "highestCommittedUSN", "replUpToDateVector", "uSNCreated");
            if (namingContexts == null || namingContexts.isEmpty()) {
                return check("ERROR", "REPLICATION", "Domain naming context is unavailable");
            }
            Entry namingContext = namingContexts.get(0);
            boolean hasUsn = namingContext.get("highestCommittedUSN") != null
                    || namingContext.get("uSNCreated") != null;
            boolean hasVector = namingContext.get("replUpToDateVector") != null;
            if (!hasUsn) {
                return check("WARNING", "REPLICATION", "Replication USN metadata is unavailable");
            }
            if (!hasVector) {
                return check("WARNING", "REPLICATION",
                        "Replication metadata is readable, but no up-to-date vector was returned by this controller");
            }
            return check("HEALTHY", "REPLICATION", "Replication metadata and up-to-date vector are available");
        } catch (Exception exception) {
            return check("ERROR", "REPLICATION", "Replication check failed: " + safeMessage(exception));
        }
    }

    private DomainHealthDto.DomainHealthCheckDto checkDns() {
        try {
            InetAddress[] addresses = InetAddress.getAllByName(domainName);
            return check(addresses.length > 0 ? "HEALTHY" : "WARNING", "DNS",
                    addresses.length + " address(es) resolved for " + domainName);
        } catch (Exception exception) {
            return check("ERROR", "DNS", "DNS resolution failed for " + domainName);
        }
    }

    private DomainHealthDto.DomainHealthCheckDto checkFileServices() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(ldapHost, 445), 2000);
            return check("HEALTHY", "SYSVOL_NETLOGON", "SMB is reachable on " + ldapHost + ":445");
        } catch (Exception exception) {
            return check("WARNING", "SYSVOL_NETLOGON",
                    "SMB port 445 is not reachable on " + ldapHost + "; SYSVOL/NETLOGON could not be verified");
        }
    }

    private DomainHealthDto.DomainHealthCheckDto checkTime(Entry root) {
        if (root == null || root.get("currentTime") == null) {
            return check("WARNING", "TIME_SYNC", "LDAP currentTime is unavailable");
        }
        try {
            String value = root.get("currentTime").get().getString();
            Instant ldapTime = LocalDateTime.parse(value,
                    DateTimeFormatter.ofPattern("yyyyMMddHHmmss.SX")).toInstant(ZoneOffset.UTC);
            long driftSeconds = Math.abs(Duration.between(Instant.now(), ldapTime).getSeconds());
            return check(driftSeconds <= 300 ? "HEALTHY" : "WARNING", "TIME_SYNC",
                    "LDAP clock drift: " + driftSeconds + " second(s)");
        } catch (Exception exception) {
            return check("WARNING", "TIME_SYNC", "LDAP currentTime could not be parsed");
        }
    }

    private DomainHealthDto.DomainHealthCheckDto checkCertificate() {
        if (!ldapUseSsl) {
            return check("NOT_CHECKED", "CERTIFICATE", "LDAP SSL is disabled");
        }
        try {
            SSLSocketFactory factory = sslSocketFactory();
            try (SSLSocket socket = (SSLSocket) factory.createSocket()) {
                socket.connect(new InetSocketAddress(ldapHost, ldapPort), 3000);
                socket.startHandshake();
                X509Certificate certificate = (X509Certificate) socket.getSession().getPeerCertificates()[0];
                certificate.checkValidity();
                long days = Duration.between(Instant.now(), certificate.getNotAfter().toInstant()).toDays();
                return check(days <= 30 ? "WARNING" : "HEALTHY", "CERTIFICATE",
                        "Certificate expires in " + days + " day(s)");
            }
        } catch (Exception exception) {
            return check("ERROR", "CERTIFICATE", "Certificate check failed: " + safeMessage(exception));
        }
    }

    private SSLSocketFactory sslSocketFactory() throws Exception {
        if (ldapVerifyCertificate) {
            return (SSLSocketFactory) SSLSocketFactory.getDefault();
        }
        TrustManager[] trustAll = {new X509TrustManager() {
            public X509Certificate[] getAcceptedIssuers() { return new X509Certificate[0]; }
            public void checkClientTrusted(X509Certificate[] chain, String authType) { }
            public void checkServerTrusted(X509Certificate[] chain, String authType) { }
        }};
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(null, trustAll, new java.security.SecureRandom());
        return context.getSocketFactory();
    }

    private DomainHealthDto.DomainHealthCheckDto check(String status, String name, String details) {
        return new DomainHealthDto.DomainHealthCheckDto(name, status, details);
    }

    private String safeMessage(Exception exception) {
        return exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage();
    }

    public boolean deleteMember(String dn, String group) {
        Entry before = readEntry(group);
        return executeAsUser(conn -> {
            Modification removeMember = new DefaultModification(
                    ModificationOperation.REMOVE_ATTRIBUTE, "member", dn
            );

            ModifyRequest modifyRequest = new ModifyRequestImpl();
            modifyRequest.setName(new Dn(group));

            modifyRequest.addModification(removeMember);

            ModifyResponse response = conn.modify(modifyRequest);
            if (!isSuccessful(response)) {
                return false;
            }

            Entry after = readEntry(group);
            changeJournalService.record("Changed", before, after, group);
            return true;
        });
    }

    public boolean addMember(String dn, String group) {
        Entry before = readEntry(group);
        return executeAsUser(conn -> {
            Modification removeMember = new DefaultModification(
                    ModificationOperation.ADD_ATTRIBUTE, "member", dn
            );

            ModifyRequest modifyRequest = new ModifyRequestImpl();
            modifyRequest.setName(new Dn(group));

            modifyRequest.addModification(removeMember);
            ModifyResponse response = conn.modify(modifyRequest);
            if (!isSuccessful(response)) {
                return false;
            }

            Entry after = readEntry(group);
            changeJournalService.record("Changed", before, after, group);
            return true;
        });
    }

    public BulkOperationResult bulkChangeMembers(List<String> memberDistinguishedNames,
                                                 String groupDistinguishedName,
                                                 boolean remove) {
        int updated = 0;
        List<String> failures = new ArrayList<>();
        for (String memberDn : memberDistinguishedNames) {
            try {
                boolean success = remove
                        ? deleteMember(memberDn, groupDistinguishedName)
                        : addMember(memberDn, groupDistinguishedName);
                if (success) {
                    updated++;
                } else {
                    failures.add(memberDn);
                }
            } catch (Exception exception) {
                failures.add(memberDn);
            }
        }
        return new BulkOperationResult(updated, failures);
    }

    public BulkOperationResult bulkMove(List<String> distinguishedNames, String targetContainerDistinguishedName) {
        int updated = 0;
        List<String> failures = new ArrayList<>();
        Entry targetContainer = readEntry(targetContainerDistinguishedName);
        if (!isMovableContainer(targetContainer)) {
            return new BulkOperationResult(0, new ArrayList<>(distinguishedNames));
        }
        for (String distinguishedName : distinguishedNames) {
            try {
                Entry before = readEntry(distinguishedName);
                if (!isMovableObject(before)) {
                    failures.add(distinguishedName);
                    continue;
                }
                Dn sourceDn = before.getDn();
                Dn parent = targetContainer.getDn();
                var request = new ModifyDnRequestImpl();
                request.setName(sourceDn);
                request.setNewRdn(sourceDn.getRdn());
                request.setNewSuperior(parent);
                request.setDeleteOldRdn(true);
                var response = executeAsUser(conn -> conn.modifyDn(request));
                if (response == null || response.getLdapResult() == null
                        || response.getLdapResult().getResultCode() != ResultCodeEnum.SUCCESS) {
                    failures.add(distinguishedName);
                    continue;
                }
                String movedDistinguishedName = sourceDn.getRdn().getName() + "," + parent.getName();
                changeJournalService.record("Changed", before, readEntry(movedDistinguishedName), movedDistinguishedName);
                updated++;
            } catch (Exception exception) {
                failures.add(distinguishedName);
            }
        }
        return new BulkOperationResult(updated, failures);
    }

    private boolean isSuccessful(ModifyResponse response) {
        return response != null && response.getLdapResult() != null
                && ResultCodeEnum.SUCCESS.equals(response.getLdapResult().getResultCode());
    }

    private boolean isMovableObject(Entry entry) {
        return hasObjectClass(entry, "user", "computer", "group", "contact", "printqueue");
    }

    private boolean isMovableContainer(Entry entry) {
        return hasObjectClass(entry, "organizationalunit", "container", "domaindns");
    }

    private boolean hasObjectClass(Entry entry, String... allowedClasses) {
        if (entry == null || entry.get("objectClass") == null) {
            return false;
        }
        Set<String> allowed = new HashSet<>(Arrays.asList(allowedClasses));
        for (Value value : entry.get("objectClass")) {
            try {
                if (allowed.contains(value.getString().toLowerCase(Locale.ROOT))) {
                    return true;
                }
            } catch (Exception ignored) {
                // Binary objectClass values are not valid AD class names.
            }
        }
        return false;
    }

    @SneakyThrows
    public JwtResponse authenticate(String username, String password, String service) {
        String serviceContext = normalizeService(service);
        if (freeIpa.enabled()) return authenticateFreeIpa(username, password, serviceContext);
        if (openLdap.enabled()) return authenticateOpenLdap(username, password, serviceContext);

        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new BadCredentialsException("Missing directory credentials");
        }
        try {
            return withConnection(conn -> {
                bindAccount(conn, userConnectionManager.createBindRequest(username, password));
                Entry account = findBoundAccount(conn, username);
                List<String> groups = memberOf(account);
                List<String> roles = rolePolicy.roles(username, groups, defaultNamingContext);
                vaultService.savePassword(serviceContext, username, password);
                userConnectionManager.retireConnection(serviceContext, username);
                String jwt = jwtService.generateToken(username, roles, serviceContext, groups);
                return new JwtResponse(jwt, username, roles);
            });
        } catch (BadCredentialsException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AuthenticationServiceException("Active Directory authentication service unavailable", ex);
        }
    }

    private JwtResponse authenticateFreeIpa(String login, String password, String service) {
        String username = freeIpa.username(login);
        if (password == null || password.isBlank() || !service.matches("[a-z0-9_-]{1,64}")) {
            throw new BadCredentialsException("Invalid FreeIPA credentials");
        }

        try {
            return withConnection(connection -> {
                Dn dn = freeIpa.userDn(username);
                bindCatalogUser(connection, dn, password);
                Entry account = connection.lookup(dn, "memberOf");
                if (account == null) throw new BadCredentialsException("FreeIPA account is not readable");
                List<String> roles = rolePolicy.freeIpaRoles(memberOf(account),
                        freeIpa.groupDn("sysadminanywhere-admins").getName(), freeIpaReaderGroupDns);
                vaultService.savePassword(service, "freeipa:" + username, password);
                String jwt = jwtService.generateFreeIpaToken(username, roles, service);
                return new JwtResponse(jwt, username, roles);
            });
        } catch (BadCredentialsException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new AuthenticationServiceException("FreeIPA authentication service unavailable", exception);
        }
    }

    @org.springframework.beans.factory.annotation.Value("${directory.openldap.lookup-dn:}")
    private String lookupDn;
    @org.springframework.beans.factory.annotation.Value("${directory.openldap.lookup-password:}")
    private String lookupPassword;

    void checkLookupAccount(Dn dn) throws Exception {
        if (lookupDn != null && !lookupDn.isBlank()
                && new javax.naming.ldap.LdapName(lookupDn).equals(new javax.naming.ldap.LdapName(dn.getName()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The configured lookup account cannot be moved");
        }
    }

    private Dn loginDn(LdapConnection connection, String login) throws Exception {
        Dn direct = openLdap.userDn(login);
        if (!openLdap.nested(false)) return direct;
        if (lookupDn != null && !lookupDn.isBlank()) {
            if (lookupPassword == null || lookupPassword.isBlank()) {
                throw new AuthenticationServiceException("Missing OpenLDAP lookup credentials");
            }
            bindCatalogUser(connection, new Dn(lookupDn), lookupPassword);
        } else {
            connection.anonymousBind();
        }
        try {
            return openLdap.resolve(connection, direct, false);
        } catch (ResponseStatusException ambiguous) {
            throw new BadCredentialsException("OpenLDAP account cannot be uniquely identified");
        }
    }

    private JwtResponse authenticateOpenLdap(String login, String password, String service) {
        if (password == null || password.isBlank() || !service.matches("[a-z0-9_-]{1,64}")) {
            throw new BadCredentialsException("Invalid OpenLDAP credentials");
        }
        try {
            return withConnection(connection -> {
                Dn requestedDn = loginDn(connection, login);
                bindCatalogUser(connection, requestedDn, password);
                Entry account = connection.lookup(requestedDn, "objectClass", "entryUUID");
                String username = openLdap.accountName(account);
                String entryId = openLdapEntryId(account);
                List<String> roles = openLdap.roles(connection, account.getDn());
                vaultService.savePassword(service, openLdapPasswordKey(entryId), password);
                return new JwtResponse(jwtService.generateOpenLdapToken(username, roles, service, entryId), username, roles);
            });
        } catch (BadCredentialsException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new AuthenticationServiceException("OpenLDAP authentication service unavailable", exception);
        }
    }

    private void bindCatalogUser(LdapConnection connection, Dn dn, String password) throws LdapException {
        bindAccount(connection, userConnectionManager.createBindRequest(dn.getName(), password));
    }

    static void bindAccount(LdapConnection connection, BindRequest request) throws LdapException {
        BindResponse response = connection.bind(request);
        ResultCodeEnum result = response.getLdapResult().getResultCode();
        if (result == ResultCodeEnum.INVALID_CREDENTIALS || result == ResultCodeEnum.UNWILLING_TO_PERFORM) {
            throw new BadCredentialsException("Invalid LDAP credentials");
        }
        if (result != ResultCodeEnum.SUCCESS || !connection.isAuthenticated()) {
            throw new AuthenticationServiceException("LDAP bind failed: " + result);
        }
    }

    <T> T executeAsCatalogUser(LdapConnectionOperation<T> operation) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String service = authentication.getDetails() instanceof String details ? details : null;
        String username = authentication.getName();

        try {
            if (openLdap.enabled()) {
                if (!(authentication.getDetails() instanceof JwtService.JwtPrincipal principal) || principal.entryId() == null) {
                    throw new BadCredentialsException("OpenLDAP session has no entry identity");
                }
                String password = catalogPassword(principal.service(), openLdapPasswordKey(principal.entryId()));
                return withConnection(connection -> {
                    Dn dn = loginDn(connection, username);
                    bindCatalogUser(connection, dn, password);
                    Entry account = connection.lookup(dn, "objectClass", "entryUUID");
                    if (!principal.entryId().equals(openLdapEntryId(account))
                            || !openLdap.roles(connection, dn).containsAll(principal.roles())) {
                        throw new BadCredentialsException("OpenLDAP identity or roles changed");
                    }
                    return operation.execute(connection);
                });
            }
            String password = freeIpaPassword(service, username);
            return withConnection(connection -> {
                bindCatalogUser(connection, freeIpa.userDn(username), password);
                return operation.execute(connection);
            });
        } catch (BadCredentialsException exception) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to the directory again", exception);
        } catch (ResponseStatusException exception) {
            throw exception;
        } catch (Exception exception) {
            log.warn("LDAP directory request failed", exception);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "LDAP directory unavailable", exception);
        }
    }

    String freeIpaPassword(String service, String username) {
        return catalogPassword(service, "freeipa:" + username);
    }

    private String catalogPassword(String service, String key) {
        String password = vaultService.getPassword(normalizeService(service), key);
        if (password == null || password.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to the directory again");
        }
        return password;
    }

    private static String openLdapEntryId(Entry account) throws LdapException {
        var id = account == null ? null : account.get("entryUUID");
        if (id == null || id.size() != 1) {
            throw new BadCredentialsException("OpenLDAP entryUUID is unavailable");
        }
        try {
            return UUID.fromString(id.getString()).toString();
        } catch (IllegalArgumentException exception) {
            throw new BadCredentialsException("Invalid OpenLDAP entryUUID", exception);
        }
    }

    private static String openLdapPasswordKey(String entryId) {
        return "openldap:entry:" + entryId;
    }

    private Entry findBoundAccount(LdapConnection connection, String username) throws Exception {
        if (username.contains("=") && username.contains(",")) {
            Entry account = connection.lookup(new Dn(username), "memberOf");
            if (account == null) throw new IllegalStateException("Bound LDAP account was not found");
            return account;
        }

        String accountName = username;
        if (accountName.contains("\\")) accountName = accountName.substring(accountName.lastIndexOf('\\') + 1);
        String attribute = accountName.contains("@") ? "userPrincipalName" : "sAMAccountName";
        SearchRequest request = new SearchRequestImpl();
        request.setBase(baseDn);
        request.setScope(SearchScope.SUBTREE);
        request.setFilter("(&(objectClass=user)(" + attribute + "=" + escapeFilterValue(accountName) + "))");
        request.addAttributes("memberOf");
        request.setTimeLimit(10);
        Entry account = null;
        try (SearchCursor cursor = connection.search(request)) {
            while (cursor.next()) {
                if (cursor.get() instanceof SearchResultEntry result) {
                    if (account != null) throw new IllegalStateException("Ambiguous LDAP account name");
                    account = result.getEntry().clone();
                }
            }
        }
        if (account == null) throw new IllegalStateException("Bound LDAP account was not found");
        return account;
    }

    private List<String> memberOf(Entry account) {
        Attribute attribute = account.get("memberOf");
        if (attribute == null) return List.of();
        List<String> groups = new ArrayList<>();
        for (Value value : attribute) groups.add(value.getString());
        return groups;
    }

    static String escapeFilterValue(String value) {
        return value.replace("\\", "\\5c").replace("*", "\\2a")
                .replace("(", "\\28").replace(")", "\\29").replace("\u0000", "\\00");
    }

    private <T> T execute(LdapConnectionOperation<T> operation) {
        try {
            return withConnection(operation);
        } catch (Exception e) {
            throw new RuntimeException("Could not create connection", e);
        }
    }

    private <T> T withConnection(LdapConnectionOperation<T> operation) throws Exception {
        LdapConnection connection = new LdapNetworkConnection(userConnectionManager.createSpecificConfig());
        try {
            return operation.execute(connection);
        } finally {
            try {
                closeConnection(connection);
            } catch (IOException e) {
                log.error("Failed to close LDAP connection", e);
            }
        }
    }

    private void closeConnection(LdapConnection connection) throws IOException {
        if (connection.isConnected()) {
            try {
                connection.unBind();
            } catch (Exception exception) {
                log.debug("LDAP unbind failed while closing operation session: {}", exception.getMessage());
            }
        }
        connection.close();
    }

    private <T> T executeAsUser(LdapConnectionOperation<T> operation) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        String username = authentication.getName();
        String service = normalizeService(authentication.getDetails() instanceof String ? (String) authentication.getDetails() : null);

        String password = vaultService.getPassword(service, username);
        if (password == null && !"legacy".equals(service)) {
            password = vaultService.getPassword(username);
        }

        LdapConnection connection = null;
        try {
            connection = userConnectionManager.getConnection(service, username, password);
            return operation.execute(connection);
        } catch (Exception e) {
            log.error("LDAP error for service: {}, user: {}", service, username, e);
            throw new RuntimeException(e);
        }
    }

    private String normalizeService(String service) {
        if (service == null || service.isBlank()) {
            return "legacy";
        }
        return service.trim().toLowerCase();
    }
    @FunctionalInterface
    interface LdapConnectionOperation<T> {
        T execute(LdapConnection connection) throws Exception;
    }

}


