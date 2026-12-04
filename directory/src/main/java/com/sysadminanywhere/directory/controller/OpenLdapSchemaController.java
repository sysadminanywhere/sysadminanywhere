package com.sysadminanywhere.directory.controller;

import com.sysadminanywhere.common.directory.dto.OpenLdapSchemaDto;
import com.sysadminanywhere.directory.service.LdapCatalogService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class OpenLdapSchemaController {
    private final LdapCatalogService directory;

    public OpenLdapSchemaController(LdapCatalogService directory) {
        this.directory = directory;
    }

    @GetMapping("/api/openldap/schema")
    public OpenLdapSchemaDto schema() {
        return directory.openLdapSchema();
    }
}
