package com.sysadminanywhere.security;

import com.sysadminanywhere.entity.User;
import com.sysadminanywhere.repository.UserRepository;
import com.vaadin.flow.spring.security.AuthenticationContext;
import java.util.Optional;

import lombok.extern.slf4j.Slf4j;
import org.springframework.security.core.AuthenticatedPrincipal;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Component
public class AuthenticatedUser {

    private final UserRepository userRepository;
    private final AuthenticationContext authenticationContext;

    public AuthenticatedUser(AuthenticationContext authenticationContext, UserRepository userRepository) {
        this.userRepository = userRepository;
        this.authenticationContext = authenticationContext;
    }

    public void save(String username) {
        if (userRepository.findByUsername(username).isEmpty()) {
            userRepository.createIfAbsent(username);
        }
    }

    @Transactional
    public Optional<User> get() {
        return authenticationContext.getAuthenticatedUser(Object.class)
                .map(principal -> switch (principal) {
                    case String username -> username;
                    case AuthenticatedPrincipal user -> user.getName();
                    default -> null;
                })
                .flatMap(userRepository::findByUsername);
    }

    public void logout() {
        authenticationContext.logout();
    }

}
