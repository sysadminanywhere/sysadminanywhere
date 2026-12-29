package com.sysadminanywhere.views.login;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.JwtResponse;
import com.sysadminanywhere.config.LoginRestrictionConfiguration;
import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.service.AuthService;
import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.views.management.users.UsersView;
import com.vaadin.flow.component.login.LoginI18n;
import com.vaadin.flow.component.login.LoginOverlay;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.server.auth.AnonymousAllowed;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.client.HttpServerErrorException;
import org.springframework.web.client.ResourceAccessException;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.util.Collection;
import java.util.List;
import java.util.stream.Collectors;

@AnonymousAllowed
@Route(value = "login")
public class LoginView extends LoginOverlay implements BeforeEnterObserver, HasDynamicTitle {

    @Value("${app.jwt.secret}")
    private String secret;

    private final AuthenticatedUser authenticatedUser;
    private final MessageSource messageSource;
    private final LocaleService localeService;
    private final LoginRestrictionConfiguration loginRestrictionConfig;
    private final String homeRoute;

    public LoginView(AuthenticatedUser authenticatedUser, AuthService authService, MessageSource messageSource,
                     LocaleService localeService, LoginRestrictionConfiguration loginRestrictionConfig,
                     @Value("${app.directory.provider}") DirectoryProvider directoryProvider) {
        this.authenticatedUser = authenticatedUser;
        this.messageSource = messageSource;
        this.localeService = localeService;
        this.loginRestrictionConfig = loginRestrictionConfig;
        String ldapMessages = switch (directoryProvider) {
            case FREEIPA -> "freeipa";
            case OPENLDAP -> "openldap";
            default -> null;
        };
        homeRoute = switch (directoryProvider) {
            case FREEIPA, OPENLDAP -> UsersView.ROUTE;
            default -> "";
        };

        LoginI18n i18n = LoginI18n.createDefault();
        i18n.setHeader(new LoginI18n.Header());
        i18n.getHeader().setTitle(getMessage("login_view.title"));
        i18n.getHeader().setDescription(getMessage(ldapMessages == null ? "login_view.description" : ldapMessages + ".login_description"));
        i18n.setAdditionalInformation(null);
        setI18n(i18n);

        setForgotPasswordButtonVisible(false);
        setOpened(true);

        addLoginListener(event -> {
            if (ldapMessages != null) {
                setLoginError(i18n, ldapMessages + ".login_invalid");
            }
            try {
                JwtResponse response = authService.authenticate(event.getUsername(), event.getPassword());

                if (response.token() != null) {
                    List<String> userGroups = extractGroups(response.token());
                    
                    if (!loginRestrictionConfig.isUserAllowed(response.username(), userGroups)) {
                        setError(true);
                        return;
                    }

                    UsernamePasswordAuthenticationToken auth = new UsernamePasswordAuthenticationToken(
                            response.username(), null, extractAuthorities(response.token())
                    );

                    SecurityContextHolder.getContext().setAuthentication(auth);

                    VaadinSession.getCurrent().getSession().setAttribute(
                            "SPRING_SECURITY_CONTEXT", SecurityContextHolder.getContext()
                    );

                    VaadinSession.getCurrent().setAttribute("jwt_token", response.token());

                    VaadinSession.getCurrent().getSession().setAttribute("scheduleDirectoryToken", response.token());
                    authenticatedUser.save(response.username());

                    getUI().ifPresent(ui -> ui.navigate(homeRoute));
                } else {
                    setError(true);
                }
            } catch (HttpServerErrorException.ServiceUnavailable | ResourceAccessException e) {
                if (ldapMessages != null) setLoginError(i18n, ldapMessages + ".login_unavailable");
                setError(true);
            } catch (Exception e) {
                setError(true);
            }
        });
    }

    private void setLoginError(LoginI18n i18n, String key) {
        i18n.getErrorMessage().setTitle(getMessage("freeipa.login_error"));
        i18n.getErrorMessage().setMessage(getMessage(key));
        setI18n(i18n);
    }

    private String getMessage(String key) {
        return messageSource.getMessage(key, null, localeService.getCurrentLocale());
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        if (authenticatedUser.get().isPresent()) {
            // Already logged in
            setOpened(false);
            event.forwardTo(homeRoute);
        }

        setError(event.getLocation().getQueryParameters().getParameters().containsKey("error"));
    }

    private Collection<? extends GrantedAuthority> extractAuthorities(String token) {
        Key key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));

        Claims claims = Jwts.parser()
                .verifyWith((SecretKey) key)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        List<String> roles = claims.get("roles", List.class);

        if (roles == null) {
            return List.of();
        }

        return roles.stream()
                .map(SimpleGrantedAuthority::new)
                .toList();
    }

    private List<String> extractGroups(String token) {
        Key key = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));

        Claims claims = Jwts.parser()
                .verifyWith((SecretKey) key)
                .build()
                .parseSignedClaims(token)
                .getPayload();

        List<String> groups = claims.get("groups", List.class);

        List<String> roles = claims.get("roles", List.class);
        return java.util.stream.Stream.concat(
                groups == null ? java.util.stream.Stream.<String>empty() : groups.stream(),
                roles == null ? java.util.stream.Stream.<String>empty() : roles.stream())
                .distinct().toList();
    }

    public String getPageTitle() {
        return getMessage("login_view.title");
    }

}
