package com.sysadminanywhere.directory.controller;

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
    private final FreeIpaAdminService admin;

    public FreeIpaController(FreeIpaAdminService admin) {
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
    @CatalogWrite(resource = "sudo", parameter = "name")
    public void createSudoRule(Authentication actor, @RequestParam String name, @RequestBody FreeIpaSudoDto.Settings settings) {
        admin.saveSudoRule(actor, name, settings, true);
    }

    @PutMapping("/sudo/rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "sudo", parameter = "name")
    public void updateSudoRule(Authentication actor, @RequestParam String name, @RequestBody FreeIpaSudoDto.Settings settings) {
        admin.saveSudoRule(actor, name, settings, false);
    }

    @DeleteMapping("/sudo/rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "sudo", parameter = "name")
    public void deleteSudoRule(Authentication actor, @RequestParam String name) {
        admin.deleteSudoRule(actor, name);
    }

    @PutMapping("/sudo/rules/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "sudo", parameter = "name")
    public void setSudoRuleEnabled(Authentication actor, @RequestParam String name, @RequestParam boolean enabled) {
        admin.setSudoRuleEnabled(actor, name, enabled);
    }

    @PutMapping("/sudo/rules/options")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "sudo", parameter = "name")
    public void changeSudoOption(Authentication actor, @RequestParam String name, @RequestParam boolean add,
                                 @RequestBody SudoOption option) {
        admin.changeSudoOption(actor, name, option.value(), add);
    }

    public record SudoOption(String value) {}

    @PutMapping("/sudo/rules/category")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "sudo", parameter = "name")
    public void setSudoCategory(Authentication actor, @RequestParam String name,
                                @RequestParam FreeIpaSudoDto.Category category, @RequestParam boolean all) {
        admin.setSudoCategory(actor, name, category, all);
    }

    @GetMapping("/sudo/rules/members")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaSudoDto.Assignments sudoAssignments(Authentication actor, @RequestParam String name) {
        return admin.sudoAssignments(actor, name);
    }

    @PutMapping("/sudo/rules/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "sudo", parameter = "name")
    public void changeSudoMember(Authentication actor, @RequestParam String name, @RequestParam FreeIpaSudoDto.Member type,
                                 @RequestParam String value, @RequestParam boolean add) {
        admin.changeSudoMember(actor, name, type, value, add);
    }

    @GetMapping("/sudo/catalog")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaSudoDto.CatalogListing sudoCatalog(Authentication actor, @RequestParam FreeIpaSudoDto.Catalog catalog) {
        return admin.sudoCatalog(actor, catalog);
    }

    @PostMapping("/sudo/catalog")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "sudo", parameter = "name")
    public void createSudoCatalogEntry(Authentication actor, @RequestParam FreeIpaSudoDto.Catalog catalog, @RequestParam String name,
                                     @RequestBody FreeIpaSudoDto.Description settings) {
        admin.saveSudoCatalogEntry(actor, catalog, name, settings, true);
    }

    @PutMapping("/sudo/catalog")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "sudo", parameter = "name")
    public void updateSudoCatalogEntry(Authentication actor, @RequestParam FreeIpaSudoDto.Catalog catalog, @RequestParam String name,
                                     @RequestBody FreeIpaSudoDto.Description settings) {
        admin.saveSudoCatalogEntry(actor, catalog, name, settings, false);
    }

    @DeleteMapping("/sudo/catalog")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "sudo", parameter = "name")
    public void deleteSudoCatalogEntry(Authentication actor, @RequestParam FreeIpaSudoDto.Catalog catalog, @RequestParam String name) {
        admin.deleteSudoCatalogEntry(actor, catalog, name);
    }

    @GetMapping("/sudo/catalog/group-members")
    @PreAuthorize("hasRole('ADMIN')")
    public java.util.List<String> sudoCommandGroupMembers(Authentication actor, @RequestParam String group) {
        return admin.sudoCommandGroupMembers(actor, group);
    }

    @PutMapping("/sudo/catalog/group-members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "sudo", parameter = "group")
    public void changeSudoCommandGroupMember(Authentication actor, @RequestParam String group, @RequestBody SudoCommandMembership request) {
        admin.changeSudoCommandGroupMember(actor, group, request.command(), request.add());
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
    @CatalogWrite(resource = "hbac", parameter = "name")
    public void createHbacRule(Authentication actor, @RequestParam String name, @RequestBody FreeIpaHbacDto.Settings settings) {
        admin.saveHbacRule(actor, name, settings, true);
    }

    @PutMapping("/hbac/rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "hbac", parameter = "name")
    public void updateHbacRule(Authentication actor, @RequestParam String name, @RequestBody FreeIpaHbacDto.Settings settings) {
        admin.saveHbacRule(actor, name, settings, false);
    }

    @DeleteMapping("/hbac/rules")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "hbac", parameter = "name")
    public void deleteHbacRule(Authentication actor, @RequestParam String name) {
        admin.deleteHbacRule(actor, name);
    }

    @PutMapping("/hbac/rules/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "hbac", parameter = "name")
    public void setHbacRuleEnabled(Authentication actor, @RequestParam String name, @RequestParam boolean enabled) {
        admin.setHbacRuleEnabled(actor, name, enabled);
    }

    @PutMapping("/hbac/rules/category")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "hbac", parameter = "name")
    public void setHbacCategory(Authentication actor, @RequestParam String name,
                                @RequestParam FreeIpaHbacDto.Category category, @RequestParam boolean all) {
        admin.setHbacCategory(actor, name, category, all);
    }

    @GetMapping("/hbac/rules/members")
    @PreAuthorize("hasRole('ADMIN')")
    public FreeIpaHbacDto.Assignments hbacAssignments(Authentication actor, @RequestParam String name) {
        return admin.hbacAssignments(actor, name);
    }

    @PutMapping("/hbac/rules/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "hbac", parameter = "name")
    public void changeHbacMember(Authentication actor, @RequestParam String name, @RequestParam FreeIpaHbacDto.Member type,
                                 @RequestParam String value, @RequestParam boolean add) {
        admin.changeHbacMember(actor, name, type, value, add);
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
    @CatalogWrite(resource = "kerberos-policy", parameter = "username")
    public void saveKerberosPolicy(Authentication actor, @RequestParam(required = false) String username,
                                   @RequestBody FreeIpaKerberosPolicyDto policy) {
        admin.saveKerberosPolicy(actor, username, policy);
    }

    @DeleteMapping("/kerberos-policy/user")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "kerberos-policy", parameter = "username")
    public void resetUserKerberosPolicy(Authentication actor, @RequestParam String username) {
        admin.resetUserKerberosPolicy(actor, username);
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
    @CatalogWrite(resource = "password-policies", parameter = "name")
    public void createPasswordPolicy(Authentication actor, @RequestParam String name,
                                     @RequestBody Map<String, Integer> settings) {
        admin.savePasswordPolicy(actor, name, settings, true);
    }

    @PutMapping("/password-policies")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "password-policies", parameter = "name")
    public void updatePasswordPolicy(Authentication actor, @RequestParam String name,
                                     @RequestBody Map<String, Integer> settings) {
        admin.savePasswordPolicy(actor, name, settings, false);
    }

    @DeleteMapping("/password-policies")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "password-policies", parameter = "name")
    public void deletePasswordPolicy(Authentication actor, @RequestParam String name) {
        admin.deletePasswordPolicy(actor, name);
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "users", parameter = "name")
    public void createUser(Authentication actor, @RequestParam String name, @RequestBody NewUser user) {
        admin.createUser(actor, name, user.firstName(), user.lastName());
    }

    @PutMapping("/users/attributes")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "users", parameter = "name")
    public void updateUserAttributes(Authentication actor, @RequestParam String name,
                                     @RequestBody Map<String, String> attributes) {
        admin.updateUserAttributes(actor, name, attributes);
    }

    @PutMapping("/users/email")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "users", parameter = "name")
    public void updateEmail(Authentication actor, @RequestParam String name, @RequestBody Email request) {
        admin.updateEmail(actor, name, request.email());
    }

    @PutMapping("/users/password")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "users", parameter = "name")
    public void resetPassword(Authentication actor, @RequestParam String name, @RequestBody Password request) {
        admin.resetPassword(actor, name, request.password());
    }

    @PutMapping("/users/preserve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "users", parameter = "name")
    public void preserveUser(Authentication actor, @RequestParam String name) {
        admin.preserveUser(actor, name);
    }

    @PutMapping("/users/restore")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "users", parameter = "name")
    public void restoreUser(Authentication actor, @RequestParam String name) {
        admin.restoreUser(actor, name);
    }

    @DeleteMapping("/users")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "users", parameter = "name")
    public void deleteUser(Authentication actor, @RequestParam String name) {
        admin.deleteUser(actor, name);
    }

    @PostMapping("/groups")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "groups", parameter = "name")
    public void createGroup(Authentication actor, @RequestParam String name, @RequestBody FreeIpaGroupSettings request) {
        admin.saveGroup(actor, name, request, true);
    }

    @PutMapping("/groups/member-managers")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "groups", parameter = "name")
    public void changeMemberManager(Authentication actor, @RequestParam String name, @RequestParam String manager,
                                    @RequestParam boolean managerGroup, @RequestParam boolean add) {
        admin.changeMemberManager(actor, name, manager, managerGroup, add);
    }

    @PutMapping("/groups")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "groups", parameter = "name")
    public void updateGroup(Authentication actor, @RequestParam String name, @RequestBody FreeIpaGroupSettings request) {
        admin.saveGroup(actor, name, request, false);
    }

    @DeleteMapping("/groups")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "groups", parameter = "name")
    public void deleteGroup(Authentication actor, @RequestParam String name) {
        admin.deleteGroup(actor, name);
    }

    public record NewUser(@com.fasterxml.jackson.annotation.JsonProperty(required = true) String firstName,
                          @com.fasterxml.jackson.annotation.JsonProperty(required = true) String lastName) {}
    public record Email(@com.fasterxml.jackson.annotation.JsonProperty(required = true) String email) {}
    public record Password(@com.fasterxml.jackson.annotation.JsonProperty(required = true) String password) {}

    @PutMapping("/users/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "users", parameter = "username")
    public void setDisabled(Authentication actor, @RequestParam String username, @RequestParam boolean disabled) {
        admin.setDisabled(actor, username, disabled);
    }

    @PutMapping("/groups/user-members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "groups", parameter = "group")
    public void changeUserMember(Authentication actor, @RequestParam String group, @RequestParam String login,
                                 @RequestParam boolean add) {
        admin.changeUserMember(actor, group, login, add);
    }

    @PutMapping("/groups/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "groups", parameter = "group")
    public void addMember(Authentication actor, @RequestParam String group, @RequestParam String member,
                          @RequestParam(defaultValue = "false") boolean nestedGroup) {
        admin.addMember(actor, group, member, nestedGroup);
    }

    @DeleteMapping("/groups/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    @CatalogWrite(resource = "groups", parameter = "group")
    public void removeMember(Authentication actor, @RequestParam String group, @RequestParam String memberDn) {
        admin.removeMember(actor, group, memberDn);
    }
}
