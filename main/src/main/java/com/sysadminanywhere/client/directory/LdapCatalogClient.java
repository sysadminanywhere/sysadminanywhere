package com.sysadminanywhere.client.directory;

import com.sysadminanywhere.common.directory.dto.FreeIpaSudoDto;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapSchemaDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaPasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaKerberosPolicyDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaHbacDto;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.DeleteExchange;
import org.springframework.web.service.annotation.PutExchange;

import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;
import java.util.Map;

public interface LdapCatalogClient {
    @GetExchange("/api/openldap/schema")
    OpenLdapSchemaDto openLdapSchema();

    @GetExchange("/api/openldap/users/profile")
    OpenLdapUserDto.Profile openLdapUserProfile();

    @PostExchange("/api/openldap/users")
    void createOpenLdapUser(@RequestBody OpenLdapUserDto user);

    @PostExchange("/api/openldap/groups")
    void createOpenLdapGroup(@RequestBody OpenLdapGroupDto group);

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
    DirectorySearchResult users(@PathVariable String provider, @RequestParam String query);

    @GetExchange("/api/{provider}/groups")
    DirectorySearchResult groups(@PathVariable String provider, @RequestParam String query);

    @GetExchange("/api/{provider}/groups/members")
    List<String> members(@PathVariable String provider, @RequestParam String group);

    @PostExchange("/api/freeipa/{collection}")
    void create(@PathVariable String collection, @RequestParam String name, @RequestBody Map<String, String> fields);

    @PutExchange("/api/freeipa/groups")
    void updateGroup(@RequestParam String name, @RequestBody Map<String, String> fields);

    @PutExchange("/api/freeipa/users/{field}")
    void updateUser(@PathVariable String field, @RequestParam String name, @RequestBody Map<String, String> fields);

    @DeleteExchange("/api/freeipa/{collection}")
    void delete(@PathVariable String collection, @RequestParam String name);

    @PutExchange("/api/freeipa/users/status")
    void setDisabled(@RequestParam String username, @RequestParam boolean disabled);

    @PutExchange("/api/freeipa/groups/members")
    void addMember(@RequestParam String group, @RequestParam String member, @RequestParam boolean nestedGroup);

    @DeleteExchange("/api/freeipa/groups/members")
    void removeMember(@RequestParam String group, @RequestParam String memberDn);
}
