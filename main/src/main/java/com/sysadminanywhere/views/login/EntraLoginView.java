package com.sysadminanywhere.views.login;

import com.sysadminanywhere.config.EntraSecurityConfiguration;
import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.views.management.users.UsersView;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import org.springframework.context.MessageSource;
import org.springframework.security.core.context.SecurityContextHolder;

@Route("entra-login")
@AnonymousAllowed
public class EntraLoginView extends VerticalLayout implements BeforeEnterObserver {
    private final Span error;

    public EntraLoginView(MessageSource messages, LocaleService locale) {
        var language = locale.getCurrentLocale();
        error = new Span(messages.getMessage("entra.login_error", null, language));
        error.getElement().setAttribute("role", "alert");
        error.setVisible(false);
        Anchor signIn = new Anchor(EntraSecurityConfiguration.AUTHORIZATION_PATH.substring(1),
                messages.getMessage("entra.sign_in", null, language));
        signIn.getElement().setAttribute("router-ignore", true);
        add(new H2("SysadminAnywhere"), error, signIn);
        setAlignItems(Alignment.CENTER);
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        var auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getAuthorities().stream().anyMatch(role -> "ROLE_READER".equals(role.getAuthority()))) {
            event.forwardTo(UsersView.class);
            return;
        }
        error.setVisible(event.getLocation().getQueryParameters().getParameters().containsKey("error"));
    }
}
