package com.sysadminanywhere.views.domain;

import com.sysadminanywhere.client.directory.LdapServiceClient;
import com.sysadminanywhere.common.directory.dto.PasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.PasswordPolicySettingsDto;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.springframework.context.MessageSource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

@Route("domain/password-policies")
@RolesAllowed("ADMIN")
public class PasswordPoliciesView extends VerticalLayout implements HasDynamicTitle {
    private final LdapServiceClient directory;
    private final MessageSource messages;
    private final LocaleService locale;
    private final Grid<PasswordPolicyDto> policies = new Grid<>();
    private final Grid<String> subjects = new Grid<>();
    private final VerticalLayout assignments = new VerticalLayout();
    private final Span status = new Span();

    public PasswordPoliciesView(LdapServiceClient directory, MessageSource messages, LocaleService locale) {
        this.directory = directory;
        this.messages = messages;
        this.locale = locale;

        policies.addColumn(PasswordPolicyDto::name).setHeader(text("name"));
        policies.addColumn(policy -> text(policy.fineGrained() ? "fine_grained" : "domain")).setHeader(text("type"));
        policies.addColumn(PasswordPolicyDto::precedence).setHeader(text("precedence"));
        policies.addColumn(PasswordPolicyDto::minimumLength).setHeader(text("minimum_length"));
        policies.setHeight("18rem");
        policies.asSingleSelect().addValueChangeListener(event -> showSubjects(event.getValue()));

        subjects.addColumn(dn -> dn).setHeader(text("subject_dn"));
        subjects.setHeight("12rem");
        assignments.setPadding(false);
        Button add = new Button(text("assign"), event -> assignSubject());
        Button remove = new Button(text("unassign"), event -> unassignSubject());
        remove.setEnabled(false);
        subjects.asSingleSelect().addValueChangeListener(event -> remove.setEnabled(event.getValue() != null));
        assignments.add(new H3(text("subjects")), subjects, new HorizontalLayout(add, remove));
        assignments.setVisible(false);

        status.getElement().setAttribute("role", "status");
        Button details = new Button(text("details"), event -> showDetails(policies.asSingleSelect().getValue()));
        details.setEnabled(false);
        Button edit = new Button(text("edit"), event -> editPolicy(policies.asSingleSelect().getValue()));
        Button delete = new Button(text("delete"), event -> deletePolicy(policies.asSingleSelect().getValue()));
        edit.setEnabled(false);
        delete.setEnabled(false);
        policies.asSingleSelect().addValueChangeListener(event -> {
            var selected = event.getValue();
            details.setEnabled(selected != null);
            edit.setEnabled(selected != null && selected.fineGrained());
            delete.setEnabled(selected != null && selected.fineGrained());
        });
        add(new HorizontalLayout(new Button(text("refresh"), event -> refresh(null)),
                new Button(text("resultant"), event -> showResultant()), details,
                new Button(text("create"), event -> editPolicy(null)), edit, delete), status, policies, assignments);
        addAttachListener(event -> refresh(null));
    }

    private void editPolicy(PasswordPolicyDto policy) {
        boolean create = policy == null;
        var dialog = new Dialog();
        dialog.setHeaderTitle(text(create ? "create" : "edit"));
        TextField name = new TextField(text("name"));
        name.setMaxLength(64);
        name.setRequired(create);
        if (!create) name.setValue(policy.name());
        name.setReadOnly(!create);
        TextField precedence = number("precedence", create ? null : policy.precedence(), true);
        TextField length = number("minimum_length", create ? null : policy.minimumLength(), true);
        TextField history = number("history", create ? null : policy.historyLength(), true);
        TextField minAge = number("minimum_age", create ? null : policy.minimumAgeSeconds(), true);
        TextField maxAge = number("maximum_age", create ? null : policy.maximumAgeSeconds(), false);
        maxAge.setHelperText(text("no_maximum"));
        TextField threshold = number("threshold", create ? null : policy.lockoutThreshold(), true);
        TextField duration = number("duration", create ? null : policy.lockoutDurationSeconds(), true);
        TextField window = number("window", create ? null : policy.lockoutWindowSeconds(), true);
        Checkbox complexity = new Checkbox(text("complexity"), create || Boolean.TRUE.equals(policy.complexity()));
        Checkbox reversible = new Checkbox(text("reversible"), !create && Boolean.TRUE.equals(policy.reversibleEncryption()));
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        var fields = new FormLayout(name, precedence, length, history, minAge, maxAge, threshold, duration,
                window, complexity, reversible);
        dialog.add(new VerticalLayout(fields, result));
        dialog.getFooter().add(new Button(text("close"), event -> dialog.close()), new Button(text("save"), event -> {
            if (name.getValue().isBlank()) {
                name.setInvalid(true);
                return;
            }
            try {
                var settings = new PasswordPolicySettingsDto(Integer.valueOf(precedence.getValue().strip()),
                        Integer.valueOf(length.getValue().strip()), Integer.valueOf(history.getValue().strip()),
                        complexity.getValue(), reversible.getValue(), Long.valueOf(minAge.getValue().strip()),
                        maxAge.getValue().isBlank() ? null : Long.valueOf(maxAge.getValue().strip()),
                        Integer.valueOf(threshold.getValue().strip()), Long.valueOf(duration.getValue().strip()),
                        Long.valueOf(window.getValue().strip()));
                String dn;
                if (create) dn = directory.createPasswordPolicy(name.getValue().strip(), settings).dn();
                else {
                    directory.updatePasswordPolicy(policy.dn(), new PasswordPolicySettingsDto.Update(
                            PasswordPolicySettingsDto.from(policy), settings));
                    dn = policy.dn();
                }
                dialog.close();
                refresh(dn);
            } catch (NumberFormatException exception) {
                result.setText(text("invalid_settings"));
            } catch (HttpClientErrorException.BadRequest exception) {
                result.setText(text("invalid_settings"));
            } catch (HttpClientErrorException.Conflict exception) {
                result.setText(text("settings_conflict"));
            } catch (HttpClientErrorException.Forbidden exception) {
                result.setText(text("write_denied"));
            } catch (RestClientException exception) {
                result.setText(text("settings_error"));
            }
        }));
        dialog.open();
    }

    private TextField number(String key, Number value, boolean required) {
        TextField field = new TextField(text(key));
        field.setAllowedCharPattern("[0-9]");
        field.setRequired(required);
        if (value != null) field.setValue(value.toString());
        return field;
    }

    private void deletePolicy(PasswordPolicyDto policy) {
        if (policy == null || !policy.fineGrained()) return;
        var confirm = new ConfirmDialog();
        confirm.setHeader(text("delete"));
        confirm.setText(policy.dn());
        confirm.setCancelable(true);
        confirm.setConfirmText(text("delete"));
        confirm.setCancelText(text("close"));
        confirm.addConfirmListener(event -> {
            try {
                directory.deletePasswordPolicy(policy.dn());
                refresh(null);
            } catch (HttpClientErrorException.Forbidden exception) {
                status.setText(text("write_denied"));
            } catch (RestClientException exception) {
                status.setText(text("settings_error"));
            }
        });
        confirm.open();
    }

    private void refresh(String selectedDn) {
        policies.deselectAll();
        policies.setItems();
        status.setText("");
        List<PasswordPolicyDto> entries = new ArrayList<>();
        try {
            entries.add(directory.getDomainPasswordPolicy());
            entries.addAll(directory.getFineGrainedPasswordPolicies());
        } catch (RestClientException exception) {
            status.setText(text("read_error"));
        }
        policies.setItems(entries);
        entries.stream().filter(policy -> Objects.equals(policy.dn(), selectedDn)).findFirst().ifPresent(policies::select);
    }

    private void showSubjects(PasswordPolicyDto policy) {
        subjects.deselectAll();
        boolean visible = policy != null && policy.fineGrained();
        assignments.setVisible(visible);
        subjects.setItems(visible ? policy.subjects() : List.of());
    }

    private void assignSubject() {
        var policy = policies.asSingleSelect().getValue();
        if (policy == null || !policy.fineGrained()) return;
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("assign"));
        TextField dn = new TextField(text("subject_dn"));
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        dialog.add(new VerticalLayout(dn, result));
        dialog.getFooter().add(new Button(text("close"), event -> dialog.close()), new Button(text("assign"), event -> {
            dn.setInvalid(dn.getValue().isBlank());
            if (!dn.isInvalid() && changeSubject(policy, dn.getValue().strip(), true, result)) dialog.close();
        }));
        dialog.open();
        dn.focus();
    }

    private void unassignSubject() {
        var policy = policies.asSingleSelect().getValue();
        String dn = subjects.asSingleSelect().getValue();
        if (policy == null || !policy.fineGrained() || dn == null) return;
        var confirm = new ConfirmDialog();
        confirm.setHeader(text("unassign"));
        confirm.setText(dn);
        confirm.setCancelable(true);
        confirm.setConfirmText(text("unassign"));
        confirm.setCancelText(text("close"));
        confirm.addConfirmListener(event -> changeSubject(policy, dn, false, status));
        confirm.open();
    }

    private boolean changeSubject(PasswordPolicyDto policy, String dn, boolean assigned, Span result) {
        try {
            directory.changePasswordPolicySubject(policy.dn(), dn, assigned);
        } catch (HttpClientErrorException.Forbidden exception) {
            result.setText(text("write_denied"));
            return false;
        } catch (RestClientException exception) {
            result.setText(text("write_error"));
            return false;
        }
        refresh(policy.dn());
        return true;
    }

    private void showResultant() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("resultant"));
        TextField dn = new TextField(text("user_dn"));
        Span status = new Span();
        status.getElement().setAttribute("role", "status");
        VerticalLayout result = new VerticalLayout();
        result.setPadding(false);
        Button load = new Button(text("load"), event -> {
            result.removeAll();
            status.setText("");
            dn.setInvalid(dn.getValue().isBlank());
            if (dn.isInvalid()) return;
            try {
                var policy = directory.getResultantPasswordPolicy(dn.getValue().strip()).getBody();
                if (policy == null) {
                    status.setText(text("no_resultant"));
                    policy = directory.getDomainPasswordPolicy();
                }
                result.add(details(policy));
            } catch (RestClientException exception) {
                status.setText(text("read_error"));
            }
        });
        dialog.add(new VerticalLayout(dn, load, status, result));
        dialog.getFooter().add(new Button(text("close"), event -> dialog.close()));
        dialog.open();
        dn.focus();
    }

    private void showDetails(PasswordPolicyDto policy) {
        if (policy == null) return;
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("details"));
        dialog.add(details(policy));
        dialog.getFooter().add(new Button(text("close"), event -> dialog.close()));
        dialog.open();
    }

    private VerticalLayout details(PasswordPolicyDto policy) {
        var layout = new VerticalLayout(new H3(policy.name()), new Span(policy.dn()),
                row("minimum_length", policy.minimumLength()), row("history", policy.historyLength()),
                row("complexity", policy.complexity()), row("reversible", policy.reversibleEncryption()),
                row("minimum_age", policy.minimumAgeSeconds()), row("maximum_age", policy.maximumAgeSeconds()),
                row("threshold", policy.lockoutThreshold()), row("duration", policy.lockoutDurationSeconds()),
                row("window", policy.lockoutWindowSeconds()));
        if (!policy.fineGrained()) {
            layout.addComponentAtIndex(2, new Span(text("domain_policy_source")));
        }
        return layout;
    }

    private Span row(String key, Object value) {
        String display = switch (value) {
            case null -> text("unavailable");
            case Boolean enabled -> text(enabled ? "yes" : "no");
            default -> value.toString();
        };
        return new Span(text(key) + ": " + display);
    }

    private String text(String key) {
        return messages.getMessage("password_policies." + key, null, locale.getCurrentLocale());
    }

    @Override
    public String getPageTitle() {
        return text("title");
    }
}
