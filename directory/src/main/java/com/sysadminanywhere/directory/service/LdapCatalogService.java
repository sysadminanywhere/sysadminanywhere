package com.sysadminanywhere.directory.service;

import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import org.apache.directory.api.ldap.model.entry.Attribute;
import org.apache.directory.api.ldap.model.entry.Entry;
import org.apache.directory.api.ldap.model.entry.Value;
import org.apache.directory.api.ldap.model.exception.LdapException;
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

    public DirectorySearchResult users(String query) {
        String term = searchTerm(query);
        String objectClass = openLdap.enabled() ? "inetOrgPerson" : "posixAccount";
        String login = openLdap.enabled() ? openLdap.loginAttribute() : "uid";
        String filter = "(&(objectClass=" + objectClass + ")(|(" + login + "=" + term + ")(cn=" + term
                + ")(mail=" + term + ")))";
        return search(openLdap.enabled() ? openLdap.usersDn() : freeIpa.usersDn(), filter, login, "cn", "mail",
                freeIpa.enabled());
    }

    public DirectorySearchResult groups(String query) {
        String term = searchTerm(query);
        String filter = "(&(objectClass=groupOfNames)(|(cn=" + term + ")(description=" + term + ")))";
        return search(openLdap.enabled() ? openLdap.groupsDn() : freeIpa.groupsDn(), filter,
                "cn", "cn", "description", false);
    }

    public List<String> groupMembers(String group) {
        return ldapService.executeAsCatalogUser(connection -> {
            Dn dn = openLdap.enabled() ? openLdap.groupDn(group) : freeIpa.groupDn(group);
            Entry entry = connection.lookup(dn, "member", "objectClass");
            if (entry == null || (openLdap.enabled() && !OpenLdapProfile.objectClass(entry, "groupOfNames"))) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "LDAP group not found");
            }
            Attribute members = entry.get("member");
            if (members == null) return List.of();

            List<String> result = new ArrayList<>();
            for (Value member : members) {
                result.add(member.getString());
            }
            result.sort(String.CASE_INSENSITIVE_ORDER);
            return result;
        });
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

    private static String searchTerm(String query) {
        return query.isBlank() ? "*" : "*" + LdapService.escapeFilterValue(query.strip()) + "*";
    }

    private String text(Entry entry, String attribute) throws LdapException {
        Attribute value = entry.get(attribute);
        return value == null ? "" : value.getString();
    }
}
