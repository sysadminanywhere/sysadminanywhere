package com.sysadminanywhere.directory.controller;

import com.sysadminanywhere.common.directory.dto.PasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.PasswordPolicySettingsDto;
import com.sysadminanywhere.directory.service.PasswordPolicyService;
import java.util.List;
import org.apache.directory.api.ldap.model.exception.LdapException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/ldap/password-policies")
@PreAuthorize("hasRole('ADMIN')")
public class PasswordPolicyController {
    private final PasswordPolicyService policies;

    public PasswordPolicyController(PasswordPolicyService policies) {
        this.policies = policies;
    }

    @GetMapping("/domain")
    public PasswordPolicyDto domain() throws LdapException {
        return policies.domainPolicy();
    }

    @GetMapping
    public List<PasswordPolicyDto> fineGrained() throws LdapException {
        return policies.policies();
    }

    @GetMapping("/resultant")
    public ResponseEntity<PasswordPolicyDto> resultant(@RequestParam String userDn) throws LdapException {
        var policy = policies.resultantPolicy(userDn);
        return policy.isPresent() ? ResponseEntity.ok(policy.get()) : ResponseEntity.noContent().build();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public PasswordPolicyDto create(@RequestParam String name, @RequestBody PasswordPolicySettingsDto settings)
            throws LdapException {
        return policies.create(name, settings);
    }

    @PutMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void update(@RequestParam String policyDn, @RequestBody PasswordPolicySettingsDto.Update request) throws LdapException {
        policies.update(policyDn, request.expected(), request.settings());
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@RequestParam String policyDn) throws LdapException {
        policies.delete(policyDn);
    }

    @PutMapping("/subjects")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void changeSubject(@RequestParam String policyDn, @RequestParam String subjectDn,
                              @RequestParam boolean assigned) throws LdapException {
        policies.changeSubject(policyDn, subjectDn, assigned);
    }
}
