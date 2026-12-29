package com.sysadminanywhere.directory.controller;

import com.sysadminanywhere.directory.service.ChangeJournalService;
import com.sysadminanywhere.common.directory.dto.FreeIpaSudoDto;
import com.sysadminanywhere.directory.service.FreeIpaAdminService;
import com.sysadminanywhere.common.directory.dto.FreeIpaPasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaKerberosPolicyDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaHbacDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaGroupSettings;
import java.util.List;
import java.util.Map;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/freeipa")
public class FreeIpaController {
    private final ChangeJournalService journal;
    private final FreeIpaAdminService admin;

    public FreeIpaController(FreeIpaAdminService admin, ChangeJournalService journal) {
        this.journal = journal;
        this.admin = admin;
    }

    @GetMapping("/users/details")
    @PreAuthorize("hasRole('READER')")
    public Map<String, List<String>> userDetails(Authentication actor, @RequestParam String name) {
        return admin.userDetails(actor, name);
    }

    @GetMapping("/groups/details")
    @PreAuthorize("hasRole('READER')")
    public Map<String, List<String>> groupDetails(Authentication actor, @RequestParam String name) {
        return admin.groupDetails(actor, name);
    }

    @PostMapping("/sudo/rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void createSudoRule(Authentication actor, @RequestParam String name, @RequestBody FreeIpaSudoDto.Settings settings) {
        admin.saveSudoRule(actor, name, settings, true);
        journal.recordCatalog(name, "sudo", "createSudoRule");
    }

    @PutMapping("/sudo/rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void updateSudoRule(Authentication actor, @RequestParam String name, @RequestBody FreeIpaSudoDto.Settings settings) {
        admin.saveSudoRule(actor, name, settings, false);
        journal.recordCatalog(name, "sudo", "updateSudoRule");
    }

    @DeleteMapping("/sudo/rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void deleteSudoRule(Authentication actor, @RequestParam String name) {
        admin.deleteSudoRule(actor, name);
        journal.recordCatalog(name, "sudo", "deleteSudoRule");
    }

    @PutMapping("/sudo/rules/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void setSudoRuleEnabled(Authentication actor, @RequestParam String name, @RequestParam boolean enabled) {
        admin.setSudoRuleEnabled(actor, name, enabled);
        journal.recordCatalog(name, "sudo", "setSudoRuleEnabled");
    }

    @PutMapping("/sudo/rules/options")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void changeSudoOption(Authentication actor, @RequestParam String name, @RequestParam boolean add,
                                 @RequestBody SudoOption option) {
        admin.changeSudoOption(actor, name, option.value(), add);
        journal.recordCatalog(name, "sudo", "changeSudoOption");
    }

    public record SudoOption(String value) {}

    @PutMapping("/sudo/rules/category")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void setSudoCategory(Authentication actor, @RequestParam String name,
                                @RequestParam FreeIpaSudoDto.Category category, @RequestParam boolean all) {
        admin.setSudoCategory(actor, name, category, all);
        journal.recordCatalog(name, "sudo", "setSudoCategory");
    }

    @GetMapping("/sudo/rules/members")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaSudoDto.Assignments sudoAssignments(Authentication actor, @RequestParam String name) {
        return admin.sudoAssignments(actor, name);
    }

    @PutMapping("/sudo/rules/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void changeSudoMember(Authentication actor, @RequestParam String name, @RequestParam FreeIpaSudoDto.Member type,
                                 @RequestParam String value, @RequestParam boolean add) {
        admin.changeSudoMember(actor, name, type, value, add);
        journal.recordCatalog(name, "sudo", "changeSudoMember");
    }

    @GetMapping("/sudo/catalog")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaSudoDto.CatalogListing sudoCatalog(Authentication actor, @RequestParam FreeIpaSudoDto.Catalog catalog) {
        return admin.sudoCatalog(actor, catalog);
    }

    @PostMapping("/sudo/catalog")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void createSudoCatalogEntry(Authentication actor, @RequestParam FreeIpaSudoDto.Catalog catalog, @RequestParam String name,
                                     @RequestBody FreeIpaSudoDto.Description settings) {
        admin.saveSudoCatalogEntry(actor, catalog, name, settings, true);
        journal.recordCatalog(name, "sudo", "createSudoCatalogEntry");
    }

    @PutMapping("/sudo/catalog")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void updateSudoCatalogEntry(Authentication actor, @RequestParam FreeIpaSudoDto.Catalog catalog, @RequestParam String name,
                                     @RequestBody FreeIpaSudoDto.Description settings) {
        admin.saveSudoCatalogEntry(actor, catalog, name, settings, false);
        journal.recordCatalog(name, "sudo", "updateSudoCatalogEntry");
    }

    @DeleteMapping("/sudo/catalog")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void deleteSudoCatalogEntry(Authentication actor, @RequestParam FreeIpaSudoDto.Catalog catalog, @RequestParam String name) {
        admin.deleteSudoCatalogEntry(actor, catalog, name);
        journal.recordCatalog(name, "sudo", "deleteSudoCatalogEntry");
    }

    @GetMapping("/sudo/catalog/group-members")
    @PreAuthorize("hasRole('ADMIN')")
    public java.util.List<String> sudoCommandGroupMembers(Authentication actor, @RequestParam String group) {
        return admin.sudoCommandGroupMembers(actor, group);
    }

    @PutMapping("/sudo/catalog/group-members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void changeSudoCommandGroupMember(Authentication actor, @RequestParam String group, @RequestBody SudoCommandMembership request) {
        admin.changeSudoCommandGroupMember(actor, group, request.command(), request.add());
        journal.recordCatalog(group, "sudo", "changeSudoCommandGroupMember");
    }

    public record SudoCommandMembership(String command, boolean add) {}

    @GetMapping("/sudo/rules")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaSudoDto.Listing sudoRules(Authentication actor) {
        return admin.sudoRules(actor);
    }

    @GetMapping("/hbac/rules")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaHbacDto.Listing hbacRules(Authentication actor) {
        return admin.hbacRules(actor);
    }

    @PostMapping("/hbac/rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void createHbacRule(Authentication actor, @RequestParam String name, @RequestBody FreeIpaHbacDto.Settings settings) {
        admin.saveHbacRule(actor, name, settings, true);
        journal.recordCatalog(name, "hbac", "createHbacRule");
    }

    @PutMapping("/hbac/rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void updateHbacRule(Authentication actor, @RequestParam String name, @RequestBody FreeIpaHbacDto.Settings settings) {
        admin.saveHbacRule(actor, name, settings, false);
        journal.recordCatalog(name, "hbac", "updateHbacRule");
    }

    @DeleteMapping("/hbac/rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void deleteHbacRule(Authentication actor, @RequestParam String name) {
        admin.deleteHbacRule(actor, name);
        journal.recordCatalog(name, "hbac", "deleteHbacRule");
    }

    @PutMapping("/hbac/rules/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void setHbacRuleEnabled(Authentication actor, @RequestParam String name, @RequestParam boolean enabled) {
        admin.setHbacRuleEnabled(actor, name, enabled);
        journal.recordCatalog(name, "hbac", "setHbacRuleEnabled");
    }

    @PutMapping("/hbac/rules/category")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void setHbacCategory(Authentication actor, @RequestParam String name,
                                @RequestParam FreeIpaHbacDto.Category category, @RequestParam boolean all) {
        admin.setHbacCategory(actor, name, category, all);
        journal.recordCatalog(name, "hbac", "setHbacCategory");
    }

    @GetMapping("/hbac/rules/members")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaHbacDto.Assignments hbacAssignments(Authentication actor, @RequestParam String name) {
        return admin.hbacAssignments(actor, name);
    }

    @PutMapping("/hbac/rules/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void changeHbacMember(Authentication actor, @RequestParam String name, @RequestParam FreeIpaHbacDto.Member type,
                                 @RequestParam String value, @RequestParam boolean add) {
        admin.changeHbacMember(actor, name, type, value, add);
        journal.recordCatalog(name, "hbac", "changeHbacMember");
    }

    @PostMapping("/hbac/test")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaHbacDto.Result testHbac(Authentication actor, @RequestBody FreeIpaHbacDto.Simulation simulation) {
        return admin.testHbac(actor, simulation);
    }

    @GetMapping("/kerberos-policy")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaKerberosPolicyDto kerberosPolicy(Authentication actor, @RequestParam(required = false) String username) {
        return admin.kerberosPolicy(actor, username);
    }

    @PutMapping("/kerberos-policy")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void saveKerberosPolicy(Authentication actor, @RequestParam(required = false) String username,
                                   @RequestBody FreeIpaKerberosPolicyDto policy) {
        admin.saveKerberosPolicy(actor, username, policy);
        journal.recordCatalog(username == null ? "global" : username, "kerberos-policy", "saveKerberosPolicy");
    }

    @DeleteMapping("/kerberos-policy/user")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void resetUserKerberosPolicy(Authentication actor, @RequestParam String username) {
        admin.resetUserKerberosPolicy(actor, username);
        journal.recordCatalog(username, "kerberos-policy", "resetUserKerberosPolicy");
    }

    @GetMapping("/password-policies")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaPasswordPolicyDto.Listing passwordPolicies(Authentication actor) {
        return admin.passwordPolicies(actor);
    }

    @GetMapping("/password-policies/effective")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaPasswordPolicyDto effectivePasswordPolicy(Authentication actor, @RequestParam String username) {
        return admin.effectivePasswordPolicy(actor, username);
    }

    @PostMapping("/password-policies")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void createPasswordPolicy(Authentication actor, @RequestParam String name,
                                     @RequestBody Map<String, Integer> settings) {
        admin.savePasswordPolicy(actor, name, settings, true);
        journal.recordCatalog(name, "password-policies", "createPasswordPolicy");
    }

    @PutMapping("/password-policies")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void updatePasswordPolicy(Authentication actor, @RequestParam String name,
                                     @RequestBody Map<String, Integer> settings) {
        admin.savePasswordPolicy(actor, name, settings, false);
        journal.recordCatalog(name, "password-policies", "updatePasswordPolicy");
    }

    @DeleteMapping("/password-policies")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void deletePasswordPolicy(Authentication actor, @RequestParam String name) {
        admin.deletePasswordPolicy(actor, name);
        journal.recordCatalog(name, "password-policies", "deletePasswordPolicy");
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void createUser(Authentication actor, @RequestParam String name, @RequestBody NewUser user) {
        admin.createUser(actor, name, user.firstName(), user.lastName());
        journal.recordCatalog(name, "users", "createUser");
    }

    @PutMapping("/users/attributes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void updateUserAttributes(Authentication actor, @RequestParam String name,
                                     @RequestBody Map<String, String> attributes) {
        admin.updateUserAttributes(actor, name, attributes);
        journal.recordCatalog(name, "users", "updateUserAttributes");
    }

    @PutMapping("/users/email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void updateEmail(Authentication actor, @RequestParam String name, @RequestBody Email request) {
        admin.updateEmail(actor, name, request.email());
        journal.recordCatalog(name, "users", "updateEmail");
    }

    @PutMapping("/users/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void resetPassword(Authentication actor, @RequestParam String name, @RequestBody Password request) {
        admin.resetPassword(actor, name, request.password());
        journal.recordCatalog(name, "users", "resetPassword");
    }

    @PutMapping("/users/preserve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void preserveUser(Authentication actor, @RequestParam String name) {
        admin.preserveUser(actor, name);
        journal.recordCatalog(name, "users", "preserveUser");
    }

    @PutMapping("/users/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void restoreUser(Authentication actor, @RequestParam String name) {
        admin.restoreUser(actor, name);
        journal.recordCatalog(name, "users", "restoreUser");
    }

    @DeleteMapping("/users")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void deleteUser(Authentication actor, @RequestParam String name) {
        admin.deleteUser(actor, name);
        journal.recordCatalog(name, "users", "deleteUser");
    }

    @PostMapping("/groups")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void createGroup(Authentication actor, @RequestParam String name, @RequestBody FreeIpaGroupSettings request) {
        admin.saveGroup(actor, name, request, true);
        journal.recordCatalog(name, "groups", "createGroup");
    }

    @PutMapping("/groups/member-managers")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void changeMemberManager(Authentication actor, @RequestParam String name, @RequestParam String manager,
                                    @RequestParam boolean managerGroup, @RequestParam boolean add) {
        admin.changeMemberManager(actor, name, manager, managerGroup, add);
        journal.recordCatalog(name, "groups", "changeMemberManager");
    }

    @PutMapping("/groups")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void updateGroup(Authentication actor, @RequestParam String name, @RequestBody FreeIpaGroupSettings request) {
        admin.saveGroup(actor, name, request, false);
        journal.recordCatalog(name, "groups", "updateGroup");
    }

    @DeleteMapping("/groups")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void deleteGroup(Authentication actor, @RequestParam String name) {
        admin.deleteGroup(actor, name);
        journal.recordCatalog(name, "groups", "deleteGroup");
    }

    public record NewUser(@com.fasterxml.jackson.annotation.JsonProperty(required = true) String firstName,
                          @com.fasterxml.jackson.annotation.JsonProperty(required = true) String lastName) {}
    public record Email(@com.fasterxml.jackson.annotation.JsonProperty(required = true) String email) {}
    public record Password(@com.fasterxml.jackson.annotation.JsonProperty(required = true) String password) {}

    @PutMapping("/users/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void setDisabled(Authentication actor, @RequestParam String username, @RequestParam boolean disabled) {
        admin.setDisabled(actor, username, disabled);
        journal.recordCatalog(username, "users", "setDisabled");
    }

    @PutMapping("/groups/user-members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void changeUserMember(Authentication actor, @RequestParam String group, @RequestParam String login,
                                 @RequestParam boolean add) {
        admin.changeUserMember(actor, group, login, add);
        journal.recordCatalog(group, "groups", "changeUserMember");
    }

    @PutMapping("/groups/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void addMember(Authentication actor, @RequestParam String group, @RequestParam String member,
                          @RequestParam(defaultValue = "false") boolean nestedGroup) {
        admin.addMember(actor, group, member, nestedGroup);
        journal.recordCatalog(group, "groups", "addMember");
    }

    @DeleteMapping("/groups/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void removeMember(Authentication actor, @RequestParam String group, @RequestParam String memberDn) {
        admin.removeMember(actor, group, memberDn);
        journal.recordCatalog(group, "groups", "removeMember");
    }
}
