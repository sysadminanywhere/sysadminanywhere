package com.sysadminanywhere.directory.controller;

import com.sysadminanywhere.common.directory.dto.AdOrganizationalUnitRequest;
import com.sysadminanywhere.common.directory.dto.AdOrganizationalUnitDescription;
import org.apache.directory.api.ldap.model.exception.LdapException;

import com.sysadminanywhere.common.PageResponse;
import com.sysadminanywhere.common.directory.dto.*;
import com.sysadminanywhere.directory.service.LdapService;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.directory.api.ldap.model.message.SearchScope;
import org.apache.directory.api.ldap.model.name.Dn;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.authentication.AuthenticationServiceException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/ldap")
@RequiredArgsConstructor
public class LdapController {

    private final LdapService ldapService;
    private final com.sysadminanywhere.directory.service.ChangeJournalService changeJournalService;

    @PutMapping("/group-policies/name")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void renameGroupPolicy(@RequestParam String policyDn, @RequestBody PolicyName request)
            throws org.apache.directory.api.ldap.model.exception.LdapException {
        ldapService.renameGroupPolicy(policyDn, request.displayName());
    }

    public record PolicyName(String displayName) {}

    @PutMapping("/group-policies/sections")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void changeGroupPolicySections(@RequestParam String policyDn, @RequestBody GroupPolicyOptionsDto.Sections options)
            throws org.apache.directory.api.ldap.model.exception.LdapException {
        ldapService.changeGroupPolicySections(policyDn, options);
    }

    @PutMapping("/group-policies/target/inheritance")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void changeGroupPolicyInheritance(@RequestParam String targetDn,
                                             @RequestBody GroupPolicyOptionsDto.Inheritance options)
            throws org.apache.directory.api.ldap.model.exception.LdapException {
        ldapService.changeGroupPolicyInheritance(targetDn, options);
    }

    @GetMapping("/group-policies/target")
    @PreAuthorize("hasRole('ADMIN')")
    public GroupPolicyTargetDto getGroupPolicyTarget(@RequestParam String targetDn)
            throws org.apache.directory.api.ldap.model.exception.LdapException {
        return ldapService.getGroupPolicyTarget(targetDn);
    }

    @PutMapping("/group-policies/target/link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void changeGroupPolicyLink(@RequestParam String targetDn, @RequestParam String policyDn,
                                      @RequestParam boolean remove, @RequestParam int order,
                                      @RequestParam boolean enabled, @RequestParam boolean enforced,
                                      @RequestBody PolicyLinkRevision request)
            throws org.apache.directory.api.ldap.model.exception.LdapException {
        ldapService.changeGroupPolicyLink(targetDn, request.revision(), policyDn, remove, order, enabled, enforced);
    }

    public record PolicyLinkRevision(String revision) {}

    @GetMapping("/group-policies/inheritance/report")
    @PreAuthorize("hasRole('ADMIN')")
    public GroupPolicyInheritanceReport getGroupPolicyInheritanceReport(@RequestParam @NotBlank String targetDn,
            @RequestParam(required = false) String siteDn, @RequestParam(required = false) String computerHost,
            @RequestParam(required = false) String userDn,
            @RequestParam(required = false) GroupPolicyInheritanceReport.LoopbackMode loopbackMode)
            throws LdapException {
        return ldapService.getGroupPolicyInheritanceReport(targetDn, siteDn, computerHost, userDn, loopbackMode);
    }

    @GetMapping("/group-policies/inheritance")
    @PreAuthorize("hasRole('ADMIN')")
    public List<GroupPolicyLinkDto> getGroupPolicyInheritance(@RequestParam @NotBlank String targetDn)
            throws org.apache.directory.api.ldap.model.exception.LdapException {
        return ldapService.getGroupPolicyInheritance(targetDn);
    }

    @GetMapping("/group-policies/links")
    @PreAuthorize("hasRole('ADMIN')")
    public List<GroupPolicyLinkDto> getGroupPolicyLinks() throws org.apache.directory.api.ldap.model.exception.LdapException {
        return ldapService.getGroupPolicyLinks();
    }

    @GetMapping("/group-policies")
    @PreAuthorize("hasRole('ADMIN')")
    public List<EntryDto> getGroupPolicies() {
        return ldapService.convertEntryList(ldapService.searchWithAttributes(
                "(objectClass=groupPolicyContainer)", "displayName", "name", "flags", "versionNumber",
                "gPCFileSysPath", "whenChanged"));
    }

    /**
     * Получение логов аудита с постраничным выводом
     */
    @GetMapping("/audit")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<PageResponse<AuditDto>> getAudit(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(defaultValue = "") String sort,
            @RequestParam Map<String, String> filters) {

        try {
            Pageable pageable = Pageable.ofSize(size).withPage(page);
            PageResponse<AuditDto> result = ldapService.getAudit(pageable, filters);
            log.info("Retrieved audit logs");

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException e) {
            log.warn("Invalid audit filters: {}", e.getMessage());
            return ResponseEntity.badRequest().build();

        } catch (Exception e) {
            log.error("Error retrieving audit logs", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Получение списка логов аудита без постраничного вывода
     */
    @GetMapping("/audit/list")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<List<AuditDto>> getAuditList(@RequestParam Map<String, String> filters) {
        try {
            List<AuditDto> result = ldapService.getAuditList(filters);
            log.info("Retrieved audit logs list");

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException e) {
            log.warn("Invalid audit filters: {}", e.getMessage());
            return ResponseEntity.badRequest().build();

        } catch (Exception e) {
            log.error("Error retrieving audit logs list", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Поиск записей в LDAP с фильтром
     */
    @PostMapping("/search")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<List<EntryDto>> search(@Valid @RequestBody SearchDto searchDto) {
        try {
            validateSearchDto(searchDto);

            Dn dn = new Dn(searchDto.getDistinguishedName());
            String filter = searchDto.getFilter();
            SearchScope searchScope = SearchScope.getSearchScope(searchDto.getSearchScope());

            String[] attributes = searchDto.getAttributes() != null ?
                    searchDto.getAttributes() : new String[]{"*"};

            List<EntryDto> result = ldapService.convertEntryList(
                    ldapService.searchWithAttributes(dn, filter, searchScope, attributes));

            log.info("LDAP search executed");

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException e) {
            log.warn("Invalid search parameters: {}", e.getMessage());
            return ResponseEntity.badRequest().build();

        } catch (Exception e) {
            log.error("Error executing LDAP search", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Подсчет записей по фильтру
     */
    @PostMapping("/count")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<Long> count(@Valid @RequestBody SearchDto searchDto) {
        try {
            validateSearchDto(searchDto);

            Dn dn = new Dn(searchDto.getDistinguishedName());
            String filter = searchDto.getFilter();
            SearchScope searchScope = SearchScope.getSearchScope(searchDto.getSearchScope());

            Long result = ldapService.count(dn, filter, searchScope);
            log.info("LDAP count executed, result: {}", result);

            return ResponseEntity.ok(result);

        } catch (IllegalArgumentException e) {
            log.warn("Invalid count parameters: {}", e.getMessage());
            return ResponseEntity.badRequest().build();

        } catch (Exception e) {
            log.error("Error executing LDAP count", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Получение корневого DSE записи
     */
    @PostMapping("/organizational-units")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<String> createOrganizationalUnit(
            @Valid @RequestBody AdOrganizationalUnitRequest request)
            throws LdapException {
        String dn = ldapService.createOrganizationalUnit(request.parentDn(), request.name(), request.description());
        return ResponseEntity.status(HttpStatus.CREATED).body(dn);
    }

    @PutMapping("/organizational-units/description")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> updateOrganizationalUnitDescription(@RequestParam @NotBlank String distinguishedName,
            @Valid @RequestBody AdOrganizationalUnitDescription request) throws LdapException {
        ldapService.updateOrganizationalUnitDescription(distinguishedName, request.description());
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/organizational-units/location")
    @PreAuthorize("hasRole('ADMIN')")
    public String relocateOrganizationalUnit(@RequestParam @NotBlank String distinguishedName,
            @Valid @RequestBody AdOrganizationalUnitLocation request) throws LdapException {
        return ldapService.relocateOrganizationalUnit(distinguishedName, request.parentDn(), request.name());
    }

    @DeleteMapping("/organizational-units")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Void> deleteEmptyOrganizationalUnit(@RequestParam @NotBlank String distinguishedName) {
        ldapService.deleteEmptyOrganizationalUnit(distinguishedName);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/rootdse")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<EntryDto> getRootDse() {
        try {
            EntryDto result = ldapService.convertEntry(ldapService.getDomainEntry());
            log.info("Retrieved root DSE");

            return ResponseEntity.ok(result);

        } catch (Exception e) {
            log.error("Error retrieving root DSE", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).build();
        }
    }

    /**
     * Добавление члена в группу
     */
    @PostMapping("/members")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<?> addMember(
            @RequestParam @NotBlank(message = "DN cannot be empty") String dn,
            @RequestParam @NotBlank(message = "Group cannot be empty") String group) {

        try {
            validateDn(dn);
            validateDn(group);

            boolean result = ldapService.addMember(dn, group);
            log.info("Member added to group: {}", group);

            return ResponseEntity.ok(Map.of("success", result));

        } catch (IllegalArgumentException e) {
            log.warn("Invalid DN format: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage()));

        } catch (Exception e) {
            log.error("Error adding member to group", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Failed to add member"));
        }
    }

    /**
     * Удаление члена из группы
     */
    @DeleteMapping("/members")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<?> deleteMember(
            @RequestParam @NotBlank(message = "DN cannot be empty") String dn,
            @RequestParam @NotBlank(message = "Group cannot be empty") String group) {

        try {
            validateDn(dn);
            validateDn(group);

            boolean result = ldapService.deleteMember(dn, group);
            log.info("Member removed from group: {}", group);

            return ResponseEntity.ok(Map.of("success", result));

        } catch (IllegalArgumentException e) {
            log.warn("Invalid DN format: {}", e.getMessage());
            return ResponseEntity.badRequest()
                    .body(Map.of("error", e.getMessage()));

        } catch (Exception e) {
            log.error("Error removing member from group", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Failed to remove member"));
        }
    }

    @GetMapping("/change-history")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<List<ChangeJournalDto>> getChangeHistory(@RequestParam Map<String, String> filters) {
        return ResponseEntity.ok(changeJournalService.find(filters));
    }

    @GetMapping("/domain-health")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<DomainHealthDto> getDomainHealth() {
        return ResponseEntity.ok(ldapService.getDomainHealth());
    }

    @PostMapping("/members/bulk")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<BulkOperationResult> bulkChangeMembers(
            @Valid @RequestBody BulkGroupMembershipDto request) {
        try {
            if (request == null || request.getMemberDistinguishedNames() == null
                    || request.getMemberDistinguishedNames().isEmpty()
                    || request.getGroupDistinguishedName() == null
                    || request.getGroupDistinguishedName().isBlank()) {
                return ResponseEntity.badRequest().build();
            }
            validateDn(request.getGroupDistinguishedName());
            request.getMemberDistinguishedNames().forEach(this::validateDn);
            return ResponseEntity.ok(ldapService.bulkChangeMembers(
                    request.getMemberDistinguishedNames(), request.getGroupDistinguishedName(), request.isRemove()));
        } catch (IllegalArgumentException exception) {
            log.warn("Invalid bulk membership request: {}", exception.getMessage());
            return ResponseEntity.badRequest().build();
        }
    }

    @PostMapping("/move/bulk")
    @PreAuthorize("hasRole('ADMIN') or @apiTokenAuthorization.isAllowed()")
    public ResponseEntity<BulkOperationResult> bulkMove(@Valid @RequestBody BulkMoveDto request) {
        try {
            if (request == null || request.getDistinguishedNames() == null
                    || request.getDistinguishedNames().isEmpty()
                    || request.getTargetContainerDistinguishedName() == null
                    || request.getTargetContainerDistinguishedName().isBlank()) {
                return ResponseEntity.badRequest().build();
            }
            validateDn(request.getTargetContainerDistinguishedName());
            request.getDistinguishedNames().forEach(this::validateDn);
            return ResponseEntity.ok(ldapService.bulkMove(
                    request.getDistinguishedNames(), request.getTargetContainerDistinguishedName()));
        } catch (IllegalArgumentException exception) {
            log.warn("Invalid bulk move request: {}", exception.getMessage());
            return ResponseEntity.badRequest().build();
        }
    }

    /**
     * Аутентификация пользователя
     */
    @PostMapping("/authenticate")
    @Operation(security = {})
    public ResponseEntity<?> authenticate(@Valid @RequestBody LoginRequest loginRequest) {
        try {
            if (loginRequest == null || loginRequest.getUsername() == null || loginRequest.getUsername().isBlank() ||
                loginRequest.getPassword() == null || loginRequest.getPassword().isBlank()) {

                log.warn("Authentication attempt with empty credentials");
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Invalid username or password"));
            }

            JwtResponse response = ldapService.authenticate(loginRequest.getUsername(), loginRequest.getPassword(), loginRequest.getService());

            if (response == null) {
                log.warn("Authentication failed for user: {}", loginRequest.getUsername());
                return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                        .body(Map.of("error", "Invalid username or password"));
            }

            log.info("User authenticated successfully: {}", loginRequest.getUsername());
            return ResponseEntity.ok(response);

        } catch (BadCredentialsException e) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("error", "Invalid username or password"));
        } catch (AuthenticationServiceException e) {
            log.warn("Directory authentication service unavailable", e);
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("error", "Directory service unavailable"));
        } catch (Exception e) {
            log.error("Error during authentication", e);
            return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                    .body(Map.of("error", "Authentication failed"));
        }
    }

    /**
     * Валидация SearchDto
     */
    private void validateSearchDto(SearchDto searchDto) {
        if (searchDto.getFilter() == null || searchDto.getFilter().isBlank()) {
            throw new IllegalArgumentException("Filter cannot be empty");
        }

        if (searchDto.getSearchScope() < 0 || searchDto.getSearchScope() > 2) {
            throw new IllegalArgumentException("Invalid search scope");
        }
    }

    /**
     * Валидация DN
     */
    private void validateDn(String dn) {
        if (dn == null || dn.isBlank()) {
            throw new IllegalArgumentException("DN cannot be empty");
        }

        try {
            new Dn(dn);
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid DN format: " + e.getMessage());
        }
    }

}
