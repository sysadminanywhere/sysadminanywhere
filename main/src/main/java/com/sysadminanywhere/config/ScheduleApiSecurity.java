package com.sysadminanywhere.config;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class ScheduleApiSecurity {
    @Bean
    @Order(1)
    SecurityFilterChain scheduleApi(HttpSecurity http,
            @Value("${app.directory.provider}") DirectoryProvider provider) throws Exception {
        return http.securityMatcher("/api/reports/schedules", "/api/reports/schedules/**")
                .authorizeHttpRequests(auth -> {
                    switch (provider) {
                        case AD, FREEIPA, OPENLDAP -> auth.anyRequest().hasRole("ADMIN");
                        default -> auth.anyRequest().denyAll();
                    }
                })
                .requestCache(cache -> cache.disable())
                .exceptionHandling(errors -> errors
                        .authenticationEntryPoint((request, response, ex) -> response.setStatus(401))
                        .accessDeniedHandler((request, response, ex) -> response.setStatus(403)))
                .build();
    }
}
