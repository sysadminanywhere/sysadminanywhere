package com.sysadminanywhere.client.directory;

import com.sysadminanywhere.common.directory.dto.CatalogMembershipReport;
import com.sysadminanywhere.common.directory.dto.FreeIpaGroupSettings;
import com.sysadminanywhere.common.directory.dto.FreeIpaSudoDto;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import com.sysadminanywhere.common.directory.dto.OpenLdapDescriptionDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapMembershipDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapOuDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapCapabilities;
import com.sysadminanywhere.common.directory.dto.OpenLdapPasswordChangeDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapPasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapSchemaDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaPasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaKerberosPolicyDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaHbacDto;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.DeleteExchange;
import org.springframework.web.service.annotation.PutExchange;

import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;
import java.util.Map;

public interface LdapCatalogClient {
    @GetExchange("/api/{provider}/change-history")
    List<com.sysadminanywhere.common.directory.dto.ChangeJournalDto> changes(
            @PathVariable String provider, @RequestParam java.util.Map<String, String> filters);

    @GetExchange("/api/openldap/schema")
    OpenLdapSchemaDto openLdapSchema();

    @GetExchange("/api/{provider}/groups/membership-report")
    CatalogMembershipReport membershipReport(@PathVariable String provider);

    @GetExchange("/api/openldap/groups/effective-members")
    OpenLdapMembershipDto effectiveOpenLdapMembers(@RequestParam String group);

    @GetExchange("/api/openldap/users/profile")
    OpenLdapUserDto.Profile openLdapUserProfile();

    @GetExchange("/api/openldap/password-policies")
    OpenLdapPasswordPolicyDto.Listing openLdapPasswordPolicies();

    @PutExchange("/api/openldap/users/password-policy")
    void assignOpenLdapPasswordPolicy(@RequestParam String login, @RequestBody OpenLdapPasswordPolicyDto.Assignment change);

    @PutExchange("/api/openldap/users/password/change")
    void changeOpenLdapPassword(@RequestBody OpenLdapPasswordChangeDto.Change request);

    @PutExchange("/api/openldap/users/password/reset")
    void resetOpenLdapPassword(@RequestParam String login, @RequestBody OpenLdapPasswordChangeDto.Reset request);

    @PutExchange("/api/openldap/users/account-lock")
    void changeOpenLdapAccountLock(@RequestParam String login, @RequestParam OpenLdapPasswordPolicyDto.AccountAction action);

    @GetExchange("/api/openldap/users/password-policy")
    OpenLdapPasswordPolicyDto openLdapUserPasswordPolicy(@RequestParam String login);

    @GetExchange("/api/openldap/card")
    Map<String, List<String>> openLdapCard(@RequestParam String name, @RequestParam boolean group);

    @GetExchange("/api/openldap/users/attributes")
    OpenLdapUserDto.Details openLdapUserDetails(@RequestParam String login);

    @PutExchange("/api/openldap/users/location")
    void moveOpenLdapUser(@RequestParam String login, @RequestBody OpenLdapOuDto.Move move);

    @PutExchange("/api/openldap/groups/location")
    void moveOpenLdapGroup(@RequestParam String group, @RequestBody OpenLdapOuDto.Move move);

    @PutExchange("/api/openldap/users/login")
    void renameOpenLdapUser(@RequestParam String login, @RequestBody OpenLdapUserDto.Rename request);

    @DeleteExchange("/api/openldap/users")
    void deleteOpenLdapUser(@RequestParam String login);

    @PutExchange("/api/openldap/users/attributes")
    void updateOpenLdapUserAttributes(@RequestParam String login, @RequestBody OpenLdapUserDto.Update attributes);

    @PostExchange("/api/openldap/users")
    void createOpenLdapUser(@RequestBody OpenLdapUserDto user);

    @GetExchange("/api/openldap/organizational-units")
    OpenLdapOuDto.Listing openLdapOrganizationalUnits(@RequestParam String parentDn);

    @GetExchange("/api/openldap/organizational-units/scope")
    OpenLdapOuDto.Scope openLdapOuScope();

    @GetExchange("/api/openldap/capabilities")
    OpenLdapCapabilities openLdapCapabilities();

    @PostExchange("/api/openldap/organizational-units")
    void createOpenLdapOu(@RequestBody OpenLdapOuDto unit);

    @PostExchange("/api/openldap/groups")
    void createOpenLdapGroup(@RequestBody OpenLdapGroupDto group);

    @DeleteExchange("/api/openldap/organizational-units")
    void deleteOpenLdapOu(@RequestParam String dn);

    @PutExchange("/api/openldap/organizational-units/location")
    void relocateOpenLdapOu(@RequestParam String dn, @RequestBody OpenLdapOuDto.Relocation location);

    @PutExchange("/api/openldap/organizational-units/description")
    void updateOpenLdapOuDescription(@RequestParam String dn, @RequestBody OpenLdapDescriptionDto request);

    @PutExchange("/api/openldap/groups/name")
    void renameOpenLdapGroup(@RequestParam String group, @RequestBody OpenLdapGroupDto.Rename request);

    @DeleteExchange("/api/openldap/groups")
    void deleteOpenLdapGroup(@RequestParam String group);

    @PutExchange("/api/openldap/groups/description")
    void updateOpenLdapGroupDescription(@RequestParam String group, @RequestBody OpenLdapDescriptionDto request);

    @PutExchange("/api/openldap/groups/members")
    void changeOpenLdapGroupMember(@RequestParam String group, @RequestParam boolean add,
                                  @RequestBody Map<String, String> change);

    @PostExchange("/api/freeipa/sudo/rules")
    void createSudoRule(@RequestParam String name, @RequestBody FreeIpaSudoDto.Settings settings);

    @PutExchange("/api/freeipa/sudo/rules")
    void updateSudoRule(@RequestParam String name, @RequestBody FreeIpaSudoDto.Settings settings);

    @DeleteExchange("/api/freeipa/sudo/rules")
    void deleteSudoRule(@RequestParam String name);

    @PutExchange("/api/freeipa/sudo/rules/status")
    void setSudoRuleEnabled(@RequestParam String name, @RequestParam boolean enabled);

    @PutExchange("/api/freeipa/sudo/rules/options")
    void changeSudoOption(@RequestParam String name, @RequestParam boolean add, @RequestBody Map<String, String> option);

    @PutExchange("/api/freeipa/sudo/rules/category")
    void setSudoCategory(@RequestParam String name, @RequestParam FreeIpaSudoDto.Category category,
                         @RequestParam boolean all);

    @GetExchange("/api/freeipa/sudo/rules/members")
    FreeIpaSudoDto.Assignments sudoAssignments(@RequestParam String name);

    @PutExchange("/api/freeipa/sudo/rules/members")
    void changeSudoMember(@RequestParam String name, @RequestParam FreeIpaSudoDto.Member type,
                                 @RequestParam String value, @RequestParam boolean add);

    @GetExchange("/api/freeipa/sudo/catalog")
    FreeIpaSudoDto.CatalogListing sudoCatalog(@RequestParam FreeIpaSudoDto.Catalog catalog);

    @PostExchange("/api/freeipa/sudo/catalog")
    void createSudoCatalogEntry(@RequestParam FreeIpaSudoDto.Catalog catalog, @RequestParam String name,
                                     @RequestBody FreeIpaSudoDto.Description settings);

    @PutExchange("/api/freeipa/sudo/catalog")
    void updateSudoCatalogEntry(@RequestParam FreeIpaSudoDto.Catalog catalog, @RequestParam String name,
                                     @RequestBody FreeIpaSudoDto.Description settings);

    @DeleteExchange("/api/freeipa/sudo/catalog")
    void deleteSudoCatalogEntry(@RequestParam FreeIpaSudoDto.Catalog catalog, @RequestParam String name);

    @GetExchange("/api/freeipa/sudo/catalog/group-members")
    java.util.List<String> sudoCommandGroupMembers(@RequestParam String group);

    @PutExchange("/api/freeipa/sudo/catalog/group-members")
    void changeSudoCommandGroupMember(@RequestParam String group, @RequestBody Map<String, Object> request);

    @GetExchange("/api/freeipa/sudo/rules")
    FreeIpaSudoDto.Listing sudoRules();

    @GetExchange("/api/freeipa/hbac/rules")
    FreeIpaHbacDto.Listing hbacRules();

    @PostExchange("/api/freeipa/hbac/rules")
    void createHbacRule(@RequestParam String name, @RequestBody FreeIpaHbacDto.Settings settings);

    @PutExchange("/api/freeipa/hbac/rules")
    void updateHbacRule(@RequestParam String name, @RequestBody FreeIpaHbacDto.Settings settings);

    @DeleteExchange("/api/freeipa/hbac/rules")
    void deleteHbacRule(@RequestParam String name);

    @PutExchange("/api/freeipa/hbac/rules/status")
    void setHbacRuleEnabled(@RequestParam String name, @RequestParam boolean enabled);

    @PutExchange("/api/freeipa/hbac/rules/category")
    void setHbacCategory(@RequestParam String name, @RequestParam FreeIpaHbacDto.Category category,
                         @RequestParam boolean all);

    @GetExchange("/api/freeipa/hbac/rules/members")
    FreeIpaHbacDto.Assignments hbacAssignments(@RequestParam String name);

    @PutExchange("/api/freeipa/hbac/rules/members")
    void changeHbacMember(@RequestParam String name, @RequestParam FreeIpaHbacDto.Member type,
                          @RequestParam String value, @RequestParam boolean add);

    @PostExchange("/api/freeipa/hbac/test")
    FreeIpaHbacDto.Result testHbac(@RequestBody FreeIpaHbacDto.Simulation simulation);

    @GetExchange("/api/freeipa/kerberos-policy")
    FreeIpaKerberosPolicyDto kerberosPolicy(@RequestParam String username);

    @PutExchange("/api/freeipa/kerberos-policy")
    void saveKerberosPolicy(@RequestParam String username, @RequestBody FreeIpaKerberosPolicyDto policy);

    @DeleteExchange("/api/freeipa/kerberos-policy/user")
    void resetUserKerberosPolicy(@RequestParam String username);

    @GetExchange("/api/freeipa/password-policies")
    FreeIpaPasswordPolicyDto.Listing passwordPolicies();

    @GetExchange("/api/freeipa/password-policies/effective")
    FreeIpaPasswordPolicyDto effectivePasswordPolicy(@RequestParam String username);

    @PostExchange("/api/freeipa/password-policies")
    void createPasswordPolicy(@RequestParam String name, @RequestBody Map<String, Integer> settings);

    @PutExchange("/api/freeipa/password-policies")
    void updatePasswordPolicy(@RequestParam String name, @RequestBody Map<String, Integer> settings);

    @DeleteExchange("/api/freeipa/password-policies")
    void deletePasswordPolicy(@RequestParam String name);

    @GetExchange("/api/{provider}/users")
    DirectorySearchResult users(@PathVariable String provider, @RequestParam String query, @RequestParam int limit);

    @GetExchange("/api/{provider}/groups")
    DirectorySearchResult groups(@PathVariable String provider, @RequestParam String query, @RequestParam int limit);

    @GetExchange("/api/{provider}/groups/members")
    List<String> members(@PathVariable String provider, @RequestParam String group);

    @PostExchange("/api/freeipa/{collection}")
    void create(@PathVariable String collection, @RequestParam String name, @RequestBody Map<String, String> fields);

    @GetExchange("/api/freeipa/users/details")
    Map<String, List<String>> freeIpaUserDetails(@RequestParam String name);

    @GetExchange("/api/freeipa/groups/details")
    Map<String, List<String>> freeIpaGroupDetails(@RequestParam String name);

    @PostExchange("/api/freeipa/groups")
    void createFreeIpaGroup(@RequestParam String name, @RequestBody FreeIpaGroupSettings settings);

    @PutExchange("/api/freeipa/groups/member-managers")
    void changeFreeIpaMemberManager(@RequestParam String name, @RequestParam String manager,
                                    @RequestParam boolean managerGroup, @RequestParam boolean add);

    @PutExchange("/api/freeipa/groups")
    void updateGroup(@RequestParam String name, @RequestBody FreeIpaGroupSettings settings);

    @PutExchange("/api/freeipa/users/{field}")
    void updateUser(@PathVariable String field, @RequestParam String name, @RequestBody Map<String, String> fields);

    @PutExchange("/api/freeipa/users/preserve")
    void preserveFreeIpaUser(@RequestParam String name);

    @PutExchange("/api/freeipa/users/restore")
    void restoreFreeIpaUser(@RequestParam String name);

    @DeleteExchange("/api/freeipa/{collection}")
    void delete(@PathVariable String collection, @RequestParam String name);

    @PutExchange("/api/freeipa/users/status")
    void setDisabled(@RequestParam String username, @RequestParam boolean disabled);

    @PutExchange("/api/freeipa/users/status")
    void setDisabled(@RequestParam String username, @RequestParam boolean disabled,
                          @RequestHeader("X-Catalog-Batch") String batch);

    @PutExchange("/api/{provider}/groups/user-members")
    void changeUserMember(@PathVariable String provider, @RequestParam String group,
                          @RequestParam String login, @RequestParam boolean add);

    @PutExchange("/api/{provider}/groups/user-members")
    void changeUserMember(@PathVariable String provider, @RequestParam String group,
                          @RequestParam String login, @RequestParam boolean add,
                          @RequestHeader("X-Catalog-Batch") String batch);

    @PutExchange("/api/freeipa/groups/members")
    void addMember(@RequestParam String group, @RequestParam String member, @RequestParam boolean nestedGroup);

    @DeleteExchange("/api/freeipa/groups/members")
    void removeMember(@RequestParam String group, @RequestParam String memberDn);
}
