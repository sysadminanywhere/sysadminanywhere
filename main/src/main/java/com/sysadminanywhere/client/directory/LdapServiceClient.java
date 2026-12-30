package com.sysadminanywhere.client.directory;

import com.sysadminanywhere.common.PageResponse;
import com.sysadminanywhere.common.directory.dto.AuditDto;
import com.sysadminanywhere.common.directory.dto.AdOrganizationalUnitRequest;
import com.sysadminanywhere.common.directory.dto.AdOrganizationalUnitDescription;
import com.sysadminanywhere.common.directory.dto.AdOrganizationalUnitLocation;
import com.sysadminanywhere.common.directory.dto.EntryDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyLinkDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport;
import com.sysadminanywhere.common.directory.dto.PasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.PasswordPolicySettingsDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyTargetDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicySysvolDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyOptionsDto;
import org.springframework.web.service.annotation.PutExchange;
import com.sysadminanywhere.common.directory.dto.SearchDto;
import com.sysadminanywhere.common.directory.dto.BulkGroupMembershipDto;
import com.sysadminanywhere.common.directory.dto.BulkOperationResult;
import com.sysadminanywhere.common.directory.dto.BulkMoveDto;
import com.sysadminanywhere.common.directory.dto.ChangeJournalDto;
import com.sysadminanywhere.common.directory.dto.DomainHealthDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.service.annotation.DeleteExchange;
import org.springframework.web.service.annotation.GetExchange;
import org.springframework.web.service.annotation.PostExchange;

import java.util.List;
import java.util.Map;

public interface LdapServiceClient {

    @GetExchange("/api/ldap/password-policies/domain")
    PasswordPolicyDto getDomainPasswordPolicy();

    @GetExchange("/api/ldap/password-policies")
    List<PasswordPolicyDto> getFineGrainedPasswordPolicies();

    @GetExchange("/api/ldap/password-policies/resultant")
    ResponseEntity<PasswordPolicyDto> getResultantPasswordPolicy(@RequestParam String userDn);

    @PostExchange("/api/ldap/password-policies")
    PasswordPolicyDto createPasswordPolicy(@RequestParam String name, @RequestBody PasswordPolicySettingsDto settings);

    @PutExchange("/api/ldap/password-policies")
    void updatePasswordPolicy(@RequestParam String policyDn, @RequestBody PasswordPolicySettingsDto.Update request);

    @DeleteExchange("/api/ldap/password-policies")
    void deletePasswordPolicy(@RequestParam String policyDn);

    @PutExchange("/api/ldap/password-policies/subjects")
    void changePasswordPolicySubject(@RequestParam String policyDn, @RequestParam String subjectDn,
                                     @RequestParam boolean assigned);

    @GetExchange("/api/ldap/group-policies")
    List<EntryDto> getGroupPolicies();

    @GetExchange("/api/ldap/group-policies/links")
    List<GroupPolicyLinkDto> getGroupPolicyLinks();

    @PutExchange("/api/ldap/group-policies/name")
    void renameGroupPolicy(@RequestParam String policyDn, @RequestBody Map<String, String> name);

    @PutExchange("/api/ldap/group-policies/sections")
    void changeGroupPolicySections(@RequestParam String policyDn, @RequestBody GroupPolicyOptionsDto.Sections options);

    @PutExchange("/api/ldap/group-policies/target/inheritance")
    void changeGroupPolicyInheritance(@RequestParam String targetDn, @RequestBody GroupPolicyOptionsDto.Inheritance options);

    @GetExchange("/api/ldap/group-policies/sysvol")
    GroupPolicySysvolDto inspectGroupPolicySysvol(@RequestParam String policyDn);

    @GetExchange("/api/ldap/group-policies/target")
    GroupPolicyTargetDto getGroupPolicyTarget(@RequestParam String targetDn);

    @PutExchange("/api/ldap/group-policies/target/link")
    void changeGroupPolicyLink(@RequestParam String targetDn, @RequestParam String policyDn,
                               @RequestParam boolean remove, @RequestParam int order, @RequestParam boolean enabled,
                               @RequestParam boolean enforced, @RequestBody Map<String, String> revision);

    @GetExchange("/api/ldap/group-policies/inheritance")
    List<GroupPolicyLinkDto> getGroupPolicyInheritance(@RequestParam String targetDn);

    @GetExchange("/api/ldap/group-policies/inheritance/report")
    GroupPolicyInheritanceReport getGroupPolicyInheritanceReport(@RequestParam String targetDn,
            @RequestParam(required = false) String siteDn, @RequestParam(required = false) String computerHost,
            @RequestParam(required = false) String userDn,
            @RequestParam(required = false) GroupPolicyInheritanceReport.LoopbackMode loopbackMode);

    @GetExchange("/api/ldap/audit")
    ResponseEntity<PageResponse<AuditDto>> getAudit(@RequestParam int page, @RequestParam int size, @RequestParam String sort, @RequestParam Map<String, String> filters);

    @GetExchange("/api/ldap/audit/list")
    ResponseEntity<List<AuditDto>> getAuditList(@RequestParam Map<String, String> filters);

    @GetExchange("/api/ldap/change-history")
    ResponseEntity<List<ChangeJournalDto>> getChangeHistory(@RequestParam Map<String, String> filters);

    @GetExchange("/api/ldap/domain-health")
    ResponseEntity<DomainHealthDto> getDomainHealth();

    @PostExchange("/api/ldap/search")
    ResponseEntity<List<EntryDto>> getSearch(@RequestBody SearchDto searchDto);

    @PostExchange("/api/ldap/count")
    ResponseEntity<Long> count(@RequestBody SearchDto searchDto);

    @GetExchange("/api/ldap/rootdse")
    ResponseEntity<EntryDto> getRootDse();

    @PostExchange("/api/ldap/members")
    ResponseEntity<?> addMember(@RequestParam String dn, @RequestParam String group);

    @DeleteExchange("/api/ldap/members")
    ResponseEntity<?> deleteMember(@RequestParam String dn, @RequestParam String group);

    @PostExchange("/api/ldap/members/bulk")
    BulkOperationResult bulkChangeMembers(@RequestBody BulkGroupMembershipDto request);

    @PostExchange("/api/ldap/organizational-units")
    String createOrganizationalUnit(@RequestBody AdOrganizationalUnitRequest request);

    @PutExchange("/api/ldap/organizational-units/description")
    void updateOrganizationalUnitDescription(@RequestParam String distinguishedName,
                                            @RequestBody AdOrganizationalUnitDescription request);

    @PutExchange("/api/ldap/organizational-units/location")
    String relocateOrganizationalUnit(@RequestParam String distinguishedName,
                                     @RequestBody AdOrganizationalUnitLocation request);

    @DeleteExchange("/api/ldap/organizational-units")
    void deleteEmptyOrganizationalUnit(@RequestParam String distinguishedName);

    @PostExchange("/api/ldap/move/bulk")
    BulkOperationResult bulkMove(@RequestBody BulkMoveDto request);

}
