package com.sysadminanywhere.directory.controller;

import com.sysadminanywhere.common.directory.dto.GroupPolicySysvolDto;
import com.sysadminanywhere.directory.service.GroupPolicySysvolService;
import com.sysadminanywhere.directory.service.LdapService;
import java.util.UUID;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.apache.directory.api.ldap.model.exception.LdapInvalidDnException;
import org.apache.directory.api.ldap.model.name.Dn;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class GroupPolicySysvolController {
    private final LdapService ldap;
    private final GroupPolicySysvolService sysvol;

    public GroupPolicySysvolController(LdapService ldap, GroupPolicySysvolService sysvol) {
        this.ldap = ldap;
        this.sysvol = sysvol;
    }

    @GetMapping("/api/ldap/group-policies/sysvol")
    @PreAuthorize("hasRole('ADMIN')")
    public GroupPolicySysvolDto inspect(@RequestParam String policyDn) throws LdapException {
        Dn dn;
        try {
            dn = new Dn(policyDn);
        } catch (LdapInvalidDnException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid policy DN", exception);
        }
        var entry = ldap.getLocalGroupPolicy(dn, "name", "versionNumber");
        var name = entry.get("name");
        UUID policyId;
        Long directoryVersion;
        try {
            String value = name == null ? "" : name.getString();
            if (value.length() != 38 || !value.startsWith("{") || !value.endsWith("}")) {
                throw new IllegalArgumentException();
            }
            policyId = UUID.fromString(value.substring(1, 37));
            var version = entry.get("versionNumber");
            directoryVersion = version == null ? null : Integer.toUnsignedLong((int) Long.parseLong(version.getString()));
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Invalid GPO metadata");
        }
        return sysvol.inspect(policyId, directoryVersion);
    }
}
