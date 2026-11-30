package com.sysadminanywhere.directory.controller;

import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import com.sysadminanywhere.directory.service.LdapCatalogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping({"/api/freeipa", "/api/openldap"})
public class LdapCatalogController {
    private final LdapCatalogService directory;

    public LdapCatalogController(LdapCatalogService directory) {
        this.directory = directory;
    }

    @GetMapping("/users")
    public DirectorySearchResult users(@RequestParam(defaultValue = "") String query) {
        return directory.users(query);
    }

    @GetMapping("/groups")
    public DirectorySearchResult groups(@RequestParam(defaultValue = "") String query) {
        return directory.groups(query);
    }

    @GetMapping("/groups/members")
    public List<String> members(@RequestParam String group) {
        return directory.groupMembers(group);
    }
}
