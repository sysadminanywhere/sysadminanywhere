package com.sysadminanywhere.views.settings;

import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.control.ThemeSwitcher;
import com.sysadminanywhere.model.DisplayNamePattern;
import com.sysadminanywhere.model.LoginPattern;
import com.sysadminanywhere.model.Settings;
import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.security.UiAuthorization;
import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.service.InventoryService;
import com.sysadminanywhere.service.SettingsService;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.PageTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.card.Card;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.core.oidc.user.OidcUser;

import java.util.Arrays;
import java.util.Locale;
import java.util.stream.Collectors;

@RolesAllowed({"ADMIN", "READER"})
@Route(value = "settings/settings")
public class SettingsView extends VerticalLayout implements HasDynamicTitle {

    private final SettingsService settingsService;
    private final MessageSource messageSource;
    private final LocaleService localeService;
    private final InventoryService inventoryService;

    private Settings settings;

    public SettingsView(SettingsService settingsService,
                        MessageSource messageSource,
                        LocaleService localeService,
                        InventoryService inventoryService, AuthenticatedUser authenticatedUser,
                        @Value("${app.directory.provider}") DirectoryProvider provider) {

        this.settingsService = settingsService;
        this.messageSource = messageSource;
        this.localeService = localeService;
        this.inventoryService = inventoryService;

        var authentication = SecurityContextHolder.getContext().getAuthentication();
        if (provider == DirectoryProvider.ENTRA_ID && authentication != null
                && authentication.getPrincipal() instanceof OidcUser entraUser) {
            authenticatedUser.save(entraUser.getName());
        }
        settings = settingsService.getSettings();
        if (settings == null) settings = new Settings();

        Button saveButton = new Button(getMessage("common.save"), e -> {
            settingsService.setSettings(settings);

            Notification notification = Notification.show(getMessage("common.settings_saved"));
            notification.addThemeVariants(NotificationVariant.LUMO_SUCCESS);
        });

        add(getColorMode());
        boolean adAdmin = provider == DirectoryProvider.AD && UiAuthorization.isAdmin();
        if (adAdmin) add(getUserPatterns());
        add(getLanguageSelector());
        if (adAdmin) add(getInventorySchedule());
        add(saveButton);
    }

    private String getMessage(String key) {
        return messageSource.getMessage(key, null, localeService.getCurrentLocale());
    }

    public String getPageTitle() {
        return getMessage("settings_view.title");
    }

    private Card getColorMode() {
        Card card = new Card();
        card.setTitle(getMessage("settings_view.theme"));
        card.setWidthFull();

        card.add(new ThemeSwitcher());

        return card;
    }

    private Card getUserPatterns() {
        Card card = new Card();
        card.setTitle(getMessage("settings_view.user_patterns"));
        card.setWidthFull();

        ComboBox<String> cmbDisplayNamePattern = new ComboBox<>(getMessage("settings_view.display_name_pattern"));
        cmbDisplayNamePattern.setMinWidth("400px");
        cmbDisplayNamePattern.setItems(Arrays.stream(DisplayNamePattern.values()).map(DisplayNamePattern::getTitle).collect(Collectors.toList()));

        ComboBox<String> cmbLoginPattern = new ComboBox<>(getMessage("settings_view.user_account_name_pattern"));
        cmbLoginPattern.setMinWidth("400px");
        cmbLoginPattern.setItems(Arrays.stream(LoginPattern.values()).map(LoginPattern::getTitle).collect(Collectors.toList()));

        TextField txtDefaultPassword = new TextField(getMessage("settings_view.set_default_password"));
        txtDefaultPassword.setMinWidth("400px");

        cmbDisplayNamePattern.setValue(DisplayNamePattern.valueOf(settings.getDisplayNamePattern()).getTitle());
        cmbLoginPattern.setValue(LoginPattern.valueOf(settings.getLoginPattern()).getTitle());
        txtDefaultPassword.setValue(settings.getDefaultPassword());

        cmbDisplayNamePattern.addValueChangeListener(event -> {
            String displayNamePattern = DisplayNamePattern.NONE.name();
            for (DisplayNamePattern pattern : DisplayNamePattern.values()) {
                if (pattern.getTitle().equalsIgnoreCase(cmbDisplayNamePattern.getValue()))
                    displayNamePattern = pattern.name();
            }
            settings.setDisplayNamePattern(displayNamePattern);
        });

        cmbLoginPattern.addValueChangeListener(event -> {
            String loginPattern = LoginPattern.NONE.name();
            for (LoginPattern pattern : LoginPattern.values()) {
                if (pattern.getTitle().equalsIgnoreCase(cmbLoginPattern.getValue()))
                    loginPattern = pattern.name();
            }
            settings.setLoginPattern(loginPattern);
        });

        txtDefaultPassword.addValueChangeListener(event -> {
            String defaultPassword = txtDefaultPassword.getValue();
            settings.setDefaultPassword(defaultPassword);
        });

        card.add(new VerticalLayout(cmbDisplayNamePattern, cmbLoginPattern, txtDefaultPassword));
        return card;
    }

    private Card getLanguageSelector() {
        Card card = new Card();
        card.setTitle(getMessage("settings_view.language"));
        card.setWidthFull();

        ComboBox<String> cmbLanguage = new ComboBox<>(getMessage("settings_view.select_language"));
        cmbLanguage.setMinWidth("400px");
        cmbLanguage.setItems("en", "ru", "de", "fr", "es", "pt", "zh", "ja", "it");
        cmbLanguage.setItemLabelGenerator(lang -> {
            switch (lang) {
                case "en":
                    return getMessage("settings_view.english");
                case "ru":
                    return getMessage("settings_view.russian");
                case "de":
                    return getMessage("settings_view.german");
                case "fr":
                    return getMessage("settings_view.french");
                case "es":
                    return getMessage("settings_view.spanish");
                case "pt":
                    return getMessage("settings_view.portuguese");
                case "zh":
                    return getMessage("settings_view.chinese");
                case "ja":
                    return getMessage("settings_view.japanese");
                case "it":
                    return getMessage("settings_view.italian");
                default:
                    return lang;
            }
        });

        cmbLanguage.setValue(settings.getLanguage());

        cmbLanguage.addValueChangeListener(event -> {
            settings.setLanguage(cmbLanguage.getValue());
        });

        card.add(new VerticalLayout(cmbLanguage));
        return card;
    }

    private Card getInventorySchedule() {
        Card card = new Card();
        card.setTitle(getMessage("settings_view.inventory_schedule"));
        card.setWidthFull();
        TextField cron = new TextField(getMessage("settings_view.inventory_cron"));
        cron.setWidthFull();
        cron.setMaxWidth("420px");
        com.vaadin.flow.component.checkbox.Checkbox enabled = new com.vaadin.flow.component.checkbox.Checkbox(getMessage("settings_view.inventory_enabled"));
        var current = inventoryService.getSchedule();
        cron.setValue(current == null ? "0 0 0 * * *" : current.cron());
        enabled.setValue(current == null || current.enabled());
        var nextRun = new com.vaadin.flow.component.html.Span(formatNextInventoryRun(current));
        nextRun.getElement().setAttribute("role", "status");
        Button apply = new Button(getMessage("common.save"), event -> {
            var saved = inventoryService.updateSchedule(cron.getValue(), enabled.getValue());
            if (saved == null) {
                Notification notification = Notification.show(getMessage("settings_view.inventory_schedule_error"));
                notification.addThemeVariants(NotificationVariant.LUMO_ERROR);
            } else {
                cron.setValue(saved.cron());
                enabled.setValue(saved.enabled());
                nextRun.setText(formatNextInventoryRun(saved));
                Notification notification = Notification.show(getMessage("settings_view.inventory_schedule_saved"));
                notification.addThemeVariants(NotificationVariant.LUMO_SUCCESS);
            }
        });
        card.add(new VerticalLayout(cron, enabled, nextRun, apply));
        return card;
    }

    private String formatNextInventoryRun(com.sysadminanywhere.common.inventory.model.InventorySchedule schedule) {
        if (schedule == null || schedule.nextRun() == null || schedule.zoneId() == null) {
            return getMessage("settings_view.inventory_no_next_run");
        }
        var time = schedule.nextRun().atZone(java.time.ZoneId.of(schedule.zoneId()));
        var formatter = java.time.format.DateTimeFormatter
                .ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM)
                .withLocale(localeService.getCurrentLocale());
        return messageSource.getMessage("settings_view.inventory_next_run",
                new Object[]{formatter.format(time), schedule.zoneId()}, localeService.getCurrentLocale());
    }

}
