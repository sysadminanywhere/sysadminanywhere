package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.context.MessageSource;

@Route(FreeIpaView.ROUTE)
@RolesAllowed({"ADMIN", "READER"})
public class FreeIpaView extends LdapCatalogView {
    public static final String ROUTE = "management/freeipa";

    public FreeIpaView(LdapCatalogClient directory, MessageSource messages, LocaleService locale, AuthenticatedUser user) {
        super(directory, messages, locale, user, true);
    }
}
