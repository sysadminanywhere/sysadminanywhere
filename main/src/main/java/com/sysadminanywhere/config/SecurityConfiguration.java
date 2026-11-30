package com.sysadminanywhere.config;

import com.sysadminanywhere.views.login.LoginView;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

import static com.vaadin.flow.spring.security.VaadinSecurityConfigurer.vaadin;

@EnableWebSecurity
@Configuration
public class SecurityConfiguration {

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    public SecurityFilterChain vaadinSecurityFilterChain(HttpSecurity http,
                                                        ObjectProvider<EntraSecurityConfiguration> entraConfiguration)
            throws Exception {

        http.authorizeHttpRequests(authorize -> authorize.requestMatchers("/images/*.png", "/icons/*.svg", "/icons/*.png", "/*.css").permitAll());

        // Icons from the line-awesome addon
        http.authorizeHttpRequests(authorize -> authorize.requestMatchers("/line-awesome/**").permitAll());

        EntraSecurityConfiguration entra = entraConfiguration.getIfAvailable();
        if (entra == null) {
            http.with(vaadin(), vaadin -> vaadin.loginView(LoginView.class));
        } else {
            entra.configure(http);
            http.with(vaadin(), vaadin -> vaadin.oauth2LoginPage(EntraSecurityConfiguration.LOGIN_PAGE,
                    "{baseUrl}" + EntraSecurityConfiguration.LOGIN_PAGE));
        }

        return http.build();
    }

}
