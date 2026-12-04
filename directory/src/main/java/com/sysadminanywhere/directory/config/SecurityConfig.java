package com.sysadminanywhere.directory.config;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.directory.service.JwtService;
import com.sysadminanywhere.directory.service.ApiTokenService;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityScheme;
import jakarta.servlet.DispatcherType;
import org.springframework.context.annotation.Bean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@OpenAPIDefinition(security = @SecurityRequirement(name = "bearerAuth"))
@SecurityScheme(name = "bearerAuth", type = SecuritySchemeType.HTTP, scheme = "bearer", bearerFormat = "JWT")
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http,
                                                   JwtService jwtService,
                                                   ApiTokenService apiTokenService,
                                                   @Value("${directory.provider}") DirectoryProvider provider) throws Exception {

        http
                .csrf(csrf -> csrf.disable())
                .authorizeHttpRequests(auth -> {
                    if (provider == DirectoryProvider.ENTRA_ID) {
                        auth.anyRequest().denyAll();
                        return;
                    }
                    auth.requestMatchers("/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html").permitAll()
                            .requestMatchers("/api/ldap/authenticate").permitAll();
                    if (provider == DirectoryProvider.FREEIPA) {
                        auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                                .requestMatchers("/api/freeipa/**").hasRole("READER")
                                .anyRequest().denyAll();
                    } else if (provider == DirectoryProvider.OPENLDAP) {
                        auth.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                                .requestMatchers(HttpMethod.POST, "/api/openldap/groups", "/api/openldap/users").hasRole("ADMIN")
                                .requestMatchers(HttpMethod.PUT, "/api/openldap/groups/members").hasRole("ADMIN")
                                .requestMatchers(HttpMethod.GET, "/api/openldap/**").hasRole("READER")
                                .anyRequest().denyAll();
                    } else {
                        auth.requestMatchers("/api/freeipa/**", "/api/openldap/**").denyAll()
                                .requestMatchers("/api/api-tokens/introspect").permitAll()
                                .anyRequest().authenticated();
                    }
                })
                .addFilterBefore(
                        new JwtAuthenticationFilter(jwtService, apiTokenService, provider),
                        UsernamePasswordAuthenticationFilter.class
                )
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS)
                );

        return http.build();
    }

}
