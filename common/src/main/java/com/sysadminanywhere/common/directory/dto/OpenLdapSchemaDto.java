package com.sysadminanywhere.common.directory.dto;

import java.util.List;

public record OpenLdapSchemaDto(String dn, List<String> objectClasses, List<String> attributeTypes) {}
