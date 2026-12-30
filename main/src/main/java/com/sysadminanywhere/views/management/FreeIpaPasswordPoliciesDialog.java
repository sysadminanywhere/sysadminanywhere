package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.dto.FreeIpaPasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.FreeIpaKerberosPolicyDto;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

final class FreeIpaPasswordPoliciesDialog extends Dialog {
    private final LdapCatalogClient directory;
    private final Function<String, String> translate;
    private final Grid<FreeIpaPasswordPolicyDto> policies = new Grid<>();
    private final Span status = new Span();

    FreeIpaPasswordPoliciesDialog(LdapCatalogClient directory, Function<String, String> translate) {
        this.directory = directory;
        this.translate = translate;
        setHeaderTitle(text("policies"));
        setWidth("min(62rem, 95vw)");
        policies.setHeight("18rem");
        policies.addColumn(this::name).setHeader(text("name"));
        for (String field : FreeIpaPasswordPolicyDto.FIELDS) {
            policies.addColumn(policy -> policy.settings().get(field)).setHeader(text("policy_" + field))
                    .setAutoWidth(true).setFlexGrow(0);
        }

        Button edit = new Button(text("edit"), event -> edit(policies.asSingleSelect().getValue()));
        Button remove = new Button(text("delete"), event -> delete(policies.asSingleSelect().getValue()));
        edit.setEnabled(false);
        remove.setEnabled(false);
        policies.asSingleSelect().addValueChangeListener(event -> {
            var selected = event.getValue();
            edit.setEnabled(selected != null);
            remove.setEnabled(selected != null && !global(selected));
        });
        status.getElement().setAttribute("role", "status");
        add(new VerticalLayout(new HorizontalLayout(new Button(text("create"), event -> edit(null)), edit, remove,
                new Button(text("effective_policy"), event -> effective()),
                new Button(text("kerberos_policy"), event -> kerberos())), policies, status));
        getFooter().add(new Button(text("cancel"), event -> close()));
        refresh();
    }

    private void refresh() {
        policies.deselectAll();
        policies.setItems();
        try {
            var listing = directory.passwordPolicies();
            policies.setItems(listing.policies());
            status.setText(listing.truncated() ? text("limit") : "");
        } catch (RestClientException exception) {
            status.setText(readError(exception));
        }
    }

    private void edit(FreeIpaPasswordPolicyDto policy) {
        boolean create = policy == null;
        var editor = new Dialog();
        editor.setHeaderTitle(text(create ? "create" : "edit"));
        TextField group = new TextField(text("policy_group"));
        group.setMaxLength(255);
        group.setRequired(create);
        if (!create) group.setValue(name(policy));
        group.setReadOnly(!create);
        FormLayout form = new FormLayout(group);
        Map<String, IntegerField> fields = new LinkedHashMap<>();
        for (String key : FreeIpaPasswordPolicyDto.FIELDS) {
            if (!create && global(policy) && key.equals("cospriority")) continue;
            IntegerField field = new IntegerField(text("policy_" + key));
            field.setMin(0);
            if (!create) field.setValue(policy.settings().get(key));
            field.setRequired(create && key.equals("cospriority"));
            fields.put(key, field);
            form.add(field);
        }
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        editor.add(new VerticalLayout(form, result));
        editor.getFooter().add(new Button(text("cancel"), event -> editor.close()), new Button(text("save"), event -> {
            Map<String, Integer> values = new LinkedHashMap<>();
            fields.forEach((key, field) -> {
                Integer value = field.getValue();
                if (value != null && (create || !value.equals(policy.settings().get(key)))) values.put(key, value);
            });
            if (group.getValue().isBlank() || (create && !values.containsKey("cospriority"))
                    || values.values().stream().anyMatch(value -> value < 0)) {
                result.setText(text("policy_invalid"));
                return;
            }
            if (!create && values.isEmpty()) {
                editor.close();
                return;
            }
            if (updatePasswordPolicy(result, () -> {
                if (create) directory.createPasswordPolicy(group.getValue().strip(), values);
                else directory.updatePasswordPolicy(policy.name(), values);
            })) editor.close();
        }));
        editor.open();
    }

    private void delete(FreeIpaPasswordPolicyDto policy) {
        if (policy == null || global(policy)) return;
        var confirm = new ConfirmDialog();
        confirm.setHeader(text("delete"));
        confirm.setText(name(policy));
        confirm.setCancelable(true);
        confirm.setCancelText(text("cancel"));
        confirm.setConfirmText(text("delete"));
        confirm.addConfirmListener(event -> updatePasswordPolicy(status, () -> directory.deletePasswordPolicy(policy.name())));
        confirm.open();
    }

    private void effective() {
        var dialog = new Dialog();
        dialog.setHeaderTitle(text("effective_policy"));
        TextField username = new TextField(text("name"));
        username.setRequired(true);
        VerticalLayout values = new VerticalLayout();
        values.setPadding(false);
        Button load = new Button(text("search"), event -> {
            values.removeAll();
            if (username.getValue().isBlank()) {
                username.setInvalid(true);
                return;
            }
            username.setInvalid(false);
            try {
                var policy = directory.effectivePasswordPolicy(username.getValue().strip());
                values.add(new Span(name(policy)));
                FreeIpaPasswordPolicyDto.FIELDS.forEach(key -> {
                    Integer value = policy.settings().get(key);
                    if (value != null) values.add(new Span(text("policy_" + key) + ": " + value));
                });
            } catch (RestClientException exception) {
                values.add(new Span(readError(exception)));
            }
        });
        dialog.add(new HorizontalLayout(username, load), values);
        dialog.getFooter().add(new Button(text("cancel"), event -> dialog.close()));
        dialog.open();
        username.focus();
    }

    private void kerberos() {
        var dialog = new Dialog();
        dialog.setHeaderTitle(text("kerberos_policy"));
        TextField username = new TextField(text("policy_user_optional"));
        VerticalLayout editor = new VerticalLayout();
        editor.setPadding(false);
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        username.addValueChangeListener(event -> {
            editor.removeAll();
            result.setText("");
        });
        Button load = new Button(text("search"));
        load.addClickListener(event -> {
            editor.removeAll();
            String user = username.getValue().strip();
            try {
                var policy = directory.kerberosPolicy(user);
                IntegerField life = new IntegerField(text("ticket_lifetime"));
                life.setMin(0);
                life.setValue(policy.lifetimeSeconds());
                IntegerField renew = new IntegerField(text("ticket_renewable"));
                renew.setMin(0);
                renew.setValue(policy.renewableSeconds());
                Button save = new Button(text("save"), saveEvent -> {
                    Integer newLife = life.getValue();
                    Integer newRenew = renew.getValue();
                    if ((newLife != null && newLife < 0) || (newRenew != null && newRenew < 0)) {
                        result.setText(text("policy_invalid"));
                        return;
                    }
                    var changes = new FreeIpaKerberosPolicyDto(
                            java.util.Objects.equals(newLife, policy.lifetimeSeconds()) ? null : newLife,
                            java.util.Objects.equals(newRenew, policy.renewableSeconds()) ? null : newRenew);
                    if (changes.lifetimeSeconds() == null && changes.renewableSeconds() == null) return;
                    updateKerberos(result, () -> directory.saveKerberosPolicy(user, changes), load::click);
                });
                editor.add(new HorizontalLayout(life, renew), save);
                if (!user.isEmpty()) {
                    editor.add(new Button(text("ticket_reset"), resetEvent -> {
                        ConfirmDialog confirmation = new ConfirmDialog();
                        confirmation.setHeader(text("ticket_reset"));
                        confirmation.setText(user);
                        confirmation.setCancelable(true);
                        confirmation.setCancelText(text("cancel"));
                        confirmation.setConfirmText(text("ticket_reset"));
                        confirmation.addConfirmListener(confirmEvent -> {
                            updateKerberos(result, () -> directory.resetUserKerberosPolicy(user), load::click);
                        });
                        confirmation.open();
                    }));
                }
                result.setText("");
            } catch (RestClientException exception) {
                result.setText(readError(exception));
            }
        });
        dialog.add(new HorizontalLayout(username, load), editor, result);
        dialog.getFooter().add(new Button(text("cancel"), event -> dialog.close()));
        dialog.open();
        load.click();
    }

    private String readError(RestClientException exception) {
        return text(exception instanceof HttpClientErrorException.Forbidden ? "policy_read_denied" : "read_error");
    }

    private boolean updatePasswordPolicy(Span result, Runnable operation) {
        if (!update(result, operation)) return false;
        refresh();
        return true;
    }

    void updateKerberos(Span result, Runnable operation, Runnable reload) {
        if (!update(result, operation)) return;
        result.setText("");
        reload.run();
        if (result.getText().isEmpty()) result.setText(text("write_done"));
    }

    private boolean update(Span result, Runnable operation) {
        try {
            operation.run();
        } catch (HttpClientErrorException.BadRequest exception) {
            result.setText(text("policy_invalid"));
            return false;
        } catch (HttpClientErrorException.Forbidden exception) {
            result.setText(text("write_denied"));
            return false;
        } catch (HttpClientErrorException.Conflict exception) {
            result.setText(text("write_rejected"));
            return false;
        } catch (RestClientException exception) {
            result.setText(text("write_error"));
            return false;
        }
        return true;
    }

    private boolean global(FreeIpaPasswordPolicyDto policy) {
        return FreeIpaPasswordPolicyDto.GLOBAL.equalsIgnoreCase(policy.name());
    }

    private String name(FreeIpaPasswordPolicyDto policy) {
        return global(policy) ? text("global_policy") : policy.name();
    }

    private String text(String key) {
        return translate.apply("freeipa." + key);
    }
}
