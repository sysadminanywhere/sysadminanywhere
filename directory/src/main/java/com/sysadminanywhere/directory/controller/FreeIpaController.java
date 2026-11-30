package com.sysadminanywhere.directory.controller;

import com.sysadminanywhere.directory.service.FreeIpaAdminService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PutMapping;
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

    @PutMapping("/users/status")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void setDisabled(Authentication actor, @RequestParam String username, @RequestParam boolean disabled) {
        admin.setDisabled(actor, username, disabled);
    }

    @PutMapping("/groups/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void addMember(Authentication actor, @RequestParam String group, @RequestParam String member,
                          @RequestParam(defaultValue = "false") boolean nestedGroup) {
        admin.addMember(actor, group, member, nestedGroup);
    }

    @DeleteMapping("/groups/members")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasRole('ADMIN')")
    public void removeMember(Authentication actor, @RequestParam String group, @RequestParam String memberDn) {
        admin.removeMember(actor, group, memberDn);
    }
}
