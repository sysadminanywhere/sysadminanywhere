package com.sysadminanywhere.security;

import com.sysadminanywhere.entity.User;
import com.sysadminanywhere.repository.UserRepository;
import com.vaadin.flow.spring.security.AuthenticationContext;
import org.junit.jupiter.api.Test;
import org.springframework.security.core.AuthenticatedPrincipal;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AuthenticatedUserTest {
    @Test
    void resolvesSettingsUserForBothLdapAndSpringSecurityPrincipals() {
        var context = mock(AuthenticationContext.class);
        var repository = mock(UserRepository.class);
        var authenticatedUser = new AuthenticatedUser(context, repository);
        var user = new User();
        when(repository.findByUsername("test-user")).thenReturn(Optional.of(user));

        when(context.getAuthenticatedUser(Object.class)).thenReturn(Optional.of("test-user"));
        assertSame(user, authenticatedUser.get().orElseThrow());

        AuthenticatedPrincipal principal = () -> "test-user";
        when(context.getAuthenticatedUser(Object.class)).thenReturn(Optional.of(principal));
        assertSame(user, authenticatedUser.get().orElseThrow());
    }
}
