package com.sysadminanywhere.directory.controller;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Only explicit identifiers may enter the audit log. Never serialize arguments or request bodies. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface CatalogWrite {
    String TARGET = "catalog.audit.target";
    String resource();
    String parameter();
}
