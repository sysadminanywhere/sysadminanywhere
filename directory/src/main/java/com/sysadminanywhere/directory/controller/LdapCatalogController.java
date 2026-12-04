package com.sysadminanywhere.directory.controller;

import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import com.sysadminanywhere.directory.service.LdapCatalogService;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class LdapCatalogController {
    private final LdapCatalogService directory;

    public LdapCatalogController(LdapCatalogService directory) {
        this.directory = directory;
    }

    @GetMapping({"/api/freeipa/users", "/api/openldap/users"})
    public DirectorySearchResult users(@RequestParam(defaultValue = "") String query) {
        return directory.users(query);
    }

    @GetMapping({"/api/freeipa/groups", "/api/openldap/groups"})
    public DirectorySearchResult groups(@RequestParam(defaultValue = "") String query) {
        return directory.groups(query);
    }

    @GetMapping({"/api/freeipa/groups/members", "/api/openldap/groups/members"})
    public List<String> members(@RequestParam String group) {
        return directory.groupMembers(group);
    }

    @GetMapping("/api/openldap/users/profile")
    public OpenLdapUserDto.Profile openLdapUserProfile() {
        return directory.openLdapUserProfile();
    }

    @PostMapping("/api/openldap/users")
    @ResponseStatus(HttpStatus.CREATED)
    public void createOpenLdapUser(@RequestBody OpenLdapUserDto request) throws LdapException {
        directory.createOpenLdapUser(request);
    }

    @PostMapping("/api/openldap/groups")
    @ResponseStatus(HttpStatus.CREATED)
    public void createOpenLdapGroup(@RequestBody OpenLdapGroupDto request) throws LdapException {
        directory.createOpenLdapGroup(request);
    }

    @PutMapping("/api/openldap/groups/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeOpenLdapGroupMember(@RequestParam String group, @RequestParam boolean add,
                                         @RequestBody MembershipChange change) {
        directory.changeOpenLdapGroupMember(group, change.member(), add);
    }

    public record MembershipChange(String member) {}
}
