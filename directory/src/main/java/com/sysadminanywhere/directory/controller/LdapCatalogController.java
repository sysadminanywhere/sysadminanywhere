package com.sysadminanywhere.directory.controller;

import com.sysadminanywhere.directory.service.ChangeJournalService;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import com.sysadminanywhere.common.directory.dto.OpenLdapCapabilities;
import com.sysadminanywhere.common.directory.dto.OpenLdapDescriptionDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapMembershipDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapOuDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapPasswordChangeDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapPasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import com.sysadminanywhere.directory.service.LdapCatalogService;
import com.sysadminanywhere.directory.service.OpenLdapMembershipService;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import jakarta.servlet.http.HttpServletRequest;

import java.util.Map;
import java.util.List;

@RestController
public class LdapCatalogController {
    private final ChangeJournalService journal;
    private final LdapCatalogService directory;

    private final OpenLdapMembershipService membership;

    public LdapCatalogController(LdapCatalogService directory, OpenLdapMembershipService membership, ChangeJournalService journal) {
        this.journal = journal;
        this.directory = directory;
        this.membership = membership;
    }

    @GetMapping({"/api/freeipa/users", "/api/openldap/users"})
    public DirectorySearchResult users(@RequestParam(defaultValue = "") String query,
                                       @RequestParam(defaultValue = "100") int limit) {
        return directory.users(query, limit);
    }

    @GetMapping({"/api/freeipa/groups", "/api/openldap/groups"})
    public DirectorySearchResult groups(@RequestParam(defaultValue = "") String query,
                                       @RequestParam(defaultValue = "100") int limit) {
        return directory.groups(query, limit);
    }

    @GetMapping({"/api/freeipa/groups/members", "/api/openldap/groups/members"})
    public List<String> members(@RequestParam String group) {
        return directory.groupMembers(group);
    }

    @GetMapping("/api/openldap/groups/effective-members")
    public OpenLdapMembershipDto effectiveOpenLdapMembers(@RequestParam String group) throws LdapException {
        return membership.effectiveMembers(group);
    }

    @GetMapping("/api/openldap/capabilities")
    public OpenLdapCapabilities openLdapCapabilities(HttpServletRequest request) {
        return directory.openLdapCapabilities(request.isUserInRole("ADMIN"));
    }

    @GetMapping("/api/openldap/users/profile")
    public OpenLdapUserDto.Profile openLdapUserProfile() {
        return directory.openLdapUserProfile();
    }

    @GetMapping("/api/openldap/password-policies")
    public OpenLdapPasswordPolicyDto.Listing openLdapPasswordPolicies() throws LdapException {
        return directory.openLdapPasswordPolicies();
    }

    @PutMapping("/api/openldap/users/password-policy")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void assignOpenLdapPasswordPolicy(@RequestParam String login, @RequestBody OpenLdapPasswordPolicyDto.Assignment request)
            throws LdapException {
        directory.assignOpenLdapPasswordPolicy(login, request);
        journal.recordCatalog(login, "users", "assignOpenLdapPasswordPolicy");
    }

    @PutMapping("/api/openldap/users/password/change")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeOpenLdapPassword(@RequestBody OpenLdapPasswordChangeDto.Change request) {
        directory.changeOpenLdapPassword(request.currentPassword(), request.newPassword());
        journal.recordCatalog(null, "users", "changeOpenLdapPassword");
    }

    @PutMapping("/api/openldap/users/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void resetOpenLdapPassword(@RequestParam String login, @RequestBody OpenLdapPasswordChangeDto.Reset request)
            throws LdapException {
        directory.resetOpenLdapPassword(login, request.newPassword());
        journal.recordCatalog(login, "users", "resetOpenLdapPassword");
    }

    @PutMapping("/api/openldap/users/account-lock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeOpenLdapAccountLock(@RequestParam String login,
                                         @RequestParam OpenLdapPasswordPolicyDto.AccountAction action) throws LdapException {
        directory.changeOpenLdapAccountLock(login, action);
        journal.recordCatalog(login, "users", "changeOpenLdapAccountLock");
    }

    @GetMapping("/api/openldap/users/password-policy")
    public OpenLdapPasswordPolicyDto openLdapUserPasswordPolicy(@RequestParam String login) throws LdapException {
        return directory.openLdapUserPasswordPolicy(login);
    }

    @GetMapping("/api/openldap/card")
    public Map<String, List<String>> card(@RequestParam String name, @RequestParam boolean group) throws LdapException {
        return directory.openLdapCard(name, group);
    }

    @GetMapping("/api/openldap/users/attributes")
    public OpenLdapUserDto.Details openLdapUserDetails(@RequestParam String login) throws LdapException {
        return directory.openLdapUserDetails(login);
    }

    @PutMapping("/api/openldap/users/login")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void renameOpenLdapUser(@RequestParam String login, @RequestBody OpenLdapUserDto.Rename request)
            throws LdapException {
        directory.renameOpenLdapUser(login, request.login());
        journal.recordCatalog(login, "users", "renameOpenLdapUser");
    }

    @DeleteMapping("/api/openldap/users")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOpenLdapUser(@RequestParam String login) throws LdapException {
        directory.deleteOpenLdapUser(login);
        journal.recordCatalog(login, "users", "deleteOpenLdapUser");
    }

    @PutMapping("/api/openldap/users/attributes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateOpenLdapUserAttributes(@RequestParam String login, @RequestBody OpenLdapUserDto.Attributes request)
            throws LdapException {
        directory.updateOpenLdapUserAttributes(login, request);
        journal.recordCatalog(login, "users", "updateOpenLdapUserAttributes");
    }

    @PostMapping("/api/openldap/users")
    @ResponseStatus(HttpStatus.CREATED)
    public void createOpenLdapUser(@RequestBody OpenLdapUserDto request) throws LdapException {
        directory.createOpenLdapUser(request);
        journal.recordCatalog(request.login(), "users", "createOpenLdapUser");
    }

    @GetMapping("/api/openldap/organizational-units")
    public OpenLdapOuDto.Listing openLdapOrganizationalUnits(@RequestParam(required = false) String parentDn)
            throws LdapException {
        return directory.openLdapOrganizationalUnits(parentDn);
    }

    @GetMapping("/api/openldap/organizational-units/scope")
    public OpenLdapOuDto.Scope openLdapOuScope() {
        return directory.openLdapOuScope();
    }

    @PostMapping("/api/openldap/organizational-units")
    @ResponseStatus(HttpStatus.CREATED)
    public void createOpenLdapOu(@RequestBody OpenLdapOuDto request) throws LdapException {
        directory.createOpenLdapOu(request);
        journal.recordCatalog(request.name(), "organizational-units", "createOpenLdapOu");
    }

    @PostMapping("/api/openldap/groups")
    @ResponseStatus(HttpStatus.CREATED)
    public void createOpenLdapGroup(@RequestBody OpenLdapGroupDto request) throws LdapException {
        directory.createOpenLdapGroup(request);
        journal.recordCatalog(request.name(), "groups", "createOpenLdapGroup");
    }

    @DeleteMapping("/api/openldap/organizational-units")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOpenLdapOu(@RequestParam String dn) throws LdapException {
        directory.deleteOpenLdapOu(dn);
        journal.recordCatalog(dn, "organizational-units", "deleteOpenLdapOu");
    }

    @PutMapping("/api/openldap/organizational-units/location")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void relocateOpenLdapOu(@RequestParam String dn, @RequestBody OpenLdapOuDto.Relocation request)
            throws LdapException {
        directory.relocateOpenLdapOu(dn, request);
        journal.recordCatalog(dn, "organizational-units", "relocateOpenLdapOu");
    }

    @PutMapping("/api/openldap/organizational-units/description")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateOpenLdapOuDescription(@RequestParam String dn, @RequestBody OpenLdapDescriptionDto request)
            throws LdapException {
        directory.updateOpenLdapOuDescription(dn, request.description());
        journal.recordCatalog(dn, "organizational-units", "updateOpenLdapOuDescription");
    }

    @PutMapping("/api/openldap/groups/name")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void renameOpenLdapGroup(@RequestParam String group, @RequestBody OpenLdapGroupDto.Rename request)
            throws LdapException {
        directory.renameOpenLdapGroup(group, request.name());
        journal.recordCatalog(group, "groups", "renameOpenLdapGroup");
    }

    @DeleteMapping("/api/openldap/groups")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteOpenLdapGroup(@RequestParam String group) throws LdapException {
        directory.deleteOpenLdapGroup(group);
        journal.recordCatalog(group, "groups", "deleteOpenLdapGroup");
    }

    @PutMapping("/api/openldap/groups/description")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void updateOpenLdapGroupDescription(@RequestParam String group, @RequestBody OpenLdapDescriptionDto request)
            throws LdapException {
        directory.updateOpenLdapGroupDescription(group, request.description());
        journal.recordCatalog(group, "groups", "updateOpenLdapGroupDescription");
    }

    @PutMapping("/api/openldap/groups/user-members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeUserMember(@RequestParam String group, @RequestParam String login, @RequestParam boolean add) {
        directory.changeOpenLdapUserMember(group, login, add);
        journal.recordCatalog(group, "groups", "changeUserMember");
    }

    @PutMapping("/api/openldap/groups/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeOpenLdapGroupMember(@RequestParam String group, @RequestParam boolean add,
                                         @RequestBody MembershipChange change) {
        directory.changeOpenLdapGroupMember(group, change.member(), add);
        journal.recordCatalog(group, "groups", "changeOpenLdapGroupMember");
    }

    public record MembershipChange(String member) {}

    @GetMapping({"/api/freeipa/change-history", "/api/openldap/change-history"})
    public List<com.sysadminanywhere.common.directory.dto.ChangeJournalDto> history(
            @RequestParam Map<String, String> filters, jakarta.servlet.http.HttpServletRequest request) {
        return journal.catalogHistory(filters, request.isUserInRole("ADMIN"));
    }
}
