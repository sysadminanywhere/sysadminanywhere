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
    private final com.sysadminanywhere.directory.service.CatalogMembershipService reports;

    private final OpenLdapMembershipService membership;

    public LdapCatalogController(LdapCatalogService directory, OpenLdapMembershipService membership, ChangeJournalService journal,
                                 com.sysadminanywhere.directory.service.CatalogMembershipService reports) {
        this.reports = reports;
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

    @GetMapping({"/api/openldap/groups/membership-report", "/api/freeipa/groups/membership-report"})
    public com.sysadminanywhere.common.directory.dto.CatalogMembershipReport membershipReport() {
        return reports.report();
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
    @CatalogWrite(resource = "users", parameter = "login")
    public void assignOpenLdapPasswordPolicy(@RequestParam String login, @RequestBody OpenLdapPasswordPolicyDto.Assignment request)
            throws LdapException {
        directory.assignOpenLdapPasswordPolicy(login, request);
    }

    @PutMapping("/api/openldap/users/password/change")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "users", parameter = "")
    public void changeOpenLdapPassword(@RequestBody OpenLdapPasswordChangeDto.Change request) {
        directory.changeOpenLdapPassword(request.currentPassword(), request.newPassword());
    }

    @PutMapping("/api/openldap/users/password/reset")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "users", parameter = "login")
    public void resetOpenLdapPassword(@RequestParam String login, @RequestBody OpenLdapPasswordChangeDto.Reset request)
            throws LdapException {
        directory.resetOpenLdapPassword(login, request.newPassword());
    }

    @PutMapping("/api/openldap/users/account-lock")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "users", parameter = "login")
    public void changeOpenLdapAccountLock(@RequestParam String login,
                                         @RequestParam OpenLdapPasswordPolicyDto.AccountAction action) throws LdapException {
        directory.changeOpenLdapAccountLock(login, action);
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

    @PutMapping("/api/openldap/users/location")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "users", parameter = "login")
    public void moveOpenLdapUser(@RequestParam String login, @RequestBody OpenLdapOuDto.Move move) throws LdapException {
        directory.moveOpenLdapEntry(login, false, move);
    }

    @PutMapping("/api/openldap/groups/location")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "groups", parameter = "group")
    public void moveOpenLdapGroup(@RequestParam String group, @RequestBody OpenLdapOuDto.Move move) throws LdapException {
        directory.moveOpenLdapEntry(group, true, move);
    }

    @PutMapping("/api/openldap/users/login")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "users", parameter = "login")
    public void renameOpenLdapUser(@RequestParam String login, @RequestBody OpenLdapUserDto.Rename request)
            throws LdapException {
        directory.renameOpenLdapUser(login, request.login());
    }

    @DeleteMapping("/api/openldap/users")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "users", parameter = "login")
    public void deleteOpenLdapUser(@RequestParam String login) throws LdapException {
        directory.deleteOpenLdapUser(login);
    }

    @PutMapping("/api/openldap/users/attributes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "users", parameter = "login")
    public void updateOpenLdapUserAttributes(@RequestParam String login, @RequestBody OpenLdapUserDto.Update request)
            throws LdapException {
        directory.updateOpenLdapUserAttributes(login, request);
    }

    @PostMapping("/api/openldap/users")
    @ResponseStatus(HttpStatus.CREATED)
    @CatalogWrite(resource = "users", parameter = "")
    public void createOpenLdapUser(@RequestBody OpenLdapUserDto request, jakarta.servlet.http.HttpServletRequest http) throws LdapException {
        http.setAttribute(CatalogWrite.TARGET, request.login());
        directory.createOpenLdapUser(request);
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
    @CatalogWrite(resource = "organizational-units", parameter = "")
    public void createOpenLdapOu(@RequestBody OpenLdapOuDto request, jakarta.servlet.http.HttpServletRequest http) throws LdapException {
        http.setAttribute(CatalogWrite.TARGET, request.name());
        directory.createOpenLdapOu(request);
    }

    @PostMapping("/api/openldap/groups")
    @ResponseStatus(HttpStatus.CREATED)
    @CatalogWrite(resource = "groups", parameter = "")
    public void createOpenLdapGroup(@RequestBody OpenLdapGroupDto request, jakarta.servlet.http.HttpServletRequest http) throws LdapException {
        http.setAttribute(CatalogWrite.TARGET, request.name());
        directory.createOpenLdapGroup(request);
    }

    @DeleteMapping("/api/openldap/organizational-units")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "organizational-units", parameter = "dn")
    public void deleteOpenLdapOu(@RequestParam String dn) throws LdapException {
        directory.deleteOpenLdapOu(dn);
    }

    @PutMapping("/api/openldap/organizational-units/location")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "organizational-units", parameter = "dn")
    public void relocateOpenLdapOu(@RequestParam String dn, @RequestBody OpenLdapOuDto.Relocation request)
            throws LdapException {
        directory.relocateOpenLdapOu(dn, request);
    }

    @PutMapping("/api/openldap/organizational-units/description")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "organizational-units", parameter = "dn")
    public void updateOpenLdapOuDescription(@RequestParam String dn, @RequestBody OpenLdapDescriptionDto request)
            throws LdapException {
        directory.updateOpenLdapOuDescription(dn, request.description());
    }

    @PutMapping("/api/openldap/groups/name")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "groups", parameter = "group")
    public void renameOpenLdapGroup(@RequestParam String group, @RequestBody OpenLdapGroupDto.Rename request)
            throws LdapException {
        directory.renameOpenLdapGroup(group, request.name());
    }

    @DeleteMapping("/api/openldap/groups")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "groups", parameter = "group")
    public void deleteOpenLdapGroup(@RequestParam String group) throws LdapException {
        directory.deleteOpenLdapGroup(group);
    }

    @PutMapping("/api/openldap/groups/description")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "groups", parameter = "group")
    public void updateOpenLdapGroupDescription(@RequestParam String group, @RequestBody OpenLdapDescriptionDto request)
            throws LdapException {
        directory.updateOpenLdapGroupDescription(group, request.description(), request.expected());
    }

    @PutMapping("/api/openldap/groups/user-members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "groups", parameter = "group")
    public void changeUserMember(@RequestParam String group, @RequestParam String login, @RequestParam boolean add) {
        directory.changeOpenLdapUserMember(group, login, add);
    }

    @PutMapping("/api/openldap/groups/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @CatalogWrite(resource = "groups", parameter = "group")
    public void changeOpenLdapGroupMember(@RequestParam String group, @RequestParam boolean add,
                                         @RequestBody MembershipChange change) {
        directory.changeOpenLdapGroupMember(group, change.member(), add);
    }

    public record MembershipChange(String member) {}

    @GetMapping({"/api/freeipa/change-history", "/api/openldap/change-history"})
    public List<com.sysadminanywhere.common.directory.dto.ChangeJournalDto> history(
            @RequestParam Map<String, String> filters, jakarta.servlet.http.HttpServletRequest request) {
        return journal.catalogHistory(filters, request.isUserInRole("ADMIN"));
    }
}
