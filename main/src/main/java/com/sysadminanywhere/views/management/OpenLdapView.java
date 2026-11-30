package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.context.MessageSource;

@Route(OpenLdapView.ROUTE)
@RolesAllowed({"ADMIN", "READER"})
public class OpenLdapView extends LdapCatalogView {
    public static final String ROUTE = "management/openldap";

    public OpenLdapView(LdapCatalogClient directory, MessageSource messages, LocaleService locale, AuthenticatedUser user) {
        super(directory, messages, locale, user, false);
    }
}
