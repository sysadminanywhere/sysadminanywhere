package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.dto.FreeIpaHbacDto;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import java.util.List;
import java.util.function.Function;
import org.springframework.web.client.RestClientException;

final class FreeIpaHbacDialog extends Dialog {
    private final LdapCatalogClient directory;
    private final Function<String, String> translate;
    private final Grid<FreeIpaHbacDto.Rule> rules = new Grid<>();
    private final Span status = new Span();

    FreeIpaHbacDialog(LdapCatalogClient directory, Function<String, String> translate) {
        this.directory = directory;
        this.translate = translate;
        setHeaderTitle(text("hbac"));
        setWidth("min(55rem, 95vw)");
        rules.addColumn(FreeIpaHbacDto.Rule::name).setHeader(text("name"));
        rules.addColumn(FreeIpaHbacDto.Rule::description).setHeader(text("description"));
        rules.addColumn(rule -> rule.enabled() == null ? "" : text(rule.enabled() ? "enabled" : "disabled"))
                .setHeader(text("account_status"));
        rules.setHeight("14rem");
        status.getElement().setAttribute("role", "status");
        refresh();
        Button edit = new Button(text("edit"), event -> editRule(rules.asSingleSelect().getValue()));
        Button remove = new Button(text("delete"), event -> {
            var rule = rules.asSingleSelect().getValue();
            if (rule != null) confirm("delete", rule.name(), () -> directory.deleteHbacRule(rule.name()));
        });
        Button toggle = new Button();
        toggle.addClickListener(event -> {
            var rule = rules.asSingleSelect().getValue();
            if (rule != null && rule.enabled() != null) {
                boolean enabled = !rule.enabled();
                confirm(enabled ? "hbac_enable" : "hbac_disable", rule.name(), () -> directory.setHbacRuleEnabled(rule.name(), enabled));
            }
        });
        Button members = new Button(text("hbac_members"), event -> editMember(rules.asSingleSelect().getValue()));
        Button categories = new Button(text("hbac_categories"), event -> editCategories(rules.asSingleSelect().getValue()));
        var actions = new HorizontalLayout(edit, remove, toggle, members, categories);
        actions.setVisible(false);
        rules.asSingleSelect().addValueChangeListener(event -> {
            var selected = event.getValue();
            actions.setVisible(selected != null);
            toggle.setVisible(selected != null && selected.enabled() != null);
            if (selected != null) toggle.setText(text(Boolean.TRUE.equals(selected.enabled()) ? "hbac_disable" : "hbac_enable"));
        });

        TextField username = new TextField(text("hbac_user"));
        TextField host = new TextField(text("hbac_host"));
        TextField service = new TextField(text("hbac_service"));
        VerticalLayout result = new VerticalLayout();
        result.setPadding(false);
        result.getElement().setAttribute("role", "status");
        Button test = new Button(text("hbac_test"), event -> {
            result.removeAll();
            for (var field : List.of(username, host, service)) field.setInvalid(field.getValue().isBlank());
            if (username.isInvalid() || host.isInvalid() || service.isInvalid()) return;
            try {
                var response = directory.testHbac(new FreeIpaHbacDto.Simulation(
                        username.getValue().strip(), host.getValue().strip(), service.getValue().strip()));
                result.add(new Span(text(response.allowed() ? "hbac_allowed" : "hbac_denied")));
                showList(result, "hbac_matched", response.matched());
                showList(result, "hbac_unmatched", response.unmatched());
                showList(result, "hbac_warnings", response.warnings());
                showList(result, "hbac_errors", response.errors());
            } catch (RestClientException exception) {
                result.add(new Span(text("read_error")));
            }
        });
        add(new VerticalLayout(new Button(text("create"), event -> editRule(null)), rules, actions, status, new FormLayout(username, host, service), test, result));
        getFooter().add(new Button(text("cancel"), event -> close()));
    }

    private void refresh() {
        rules.deselectAll();
        rules.setItems();
        try {
            var listing = directory.hbacRules();
            rules.setItems(listing.rules());
            status.setText(listing.truncated() ? text("limit") : "");
        } catch (RestClientException exception) {
            status.setText(text("read_error"));
        }
    }

    private void editRule(FreeIpaHbacDto.Rule rule) {
        Dialog editor = new Dialog();
        boolean create = rule == null;
        editor.setHeaderTitle(text(create ? "create" : "edit"));
        TextField name = new TextField(text("name"));
        name.setMaxLength(255);
        TextField description = new TextField(text("description"));
        if (!create) {
            name.setValue(rule.name());
            name.setReadOnly(true);
            description.setValue(rule.description());
        }
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        editor.add(new VerticalLayout(name, description, result));
        editor.getFooter().add(new Button(text("cancel"), event -> editor.close()), new Button(text("save"), event -> {
            name.setInvalid(name.getValue().isBlank());
            if (name.isInvalid()) return;
            var settings = new FreeIpaHbacDto.Settings(description.getValue());
            if (update(result, () -> {
                if (create) directory.createHbacRule(name.getValue().strip(), settings);
                else directory.updateHbacRule(rule.name(), settings);
            })) editor.close();
        }));
        editor.open();
    }

    private void editCategories(FreeIpaHbacDto.Rule rule) {
        if (rule == null) return;
        var dialog = new Dialog();
        dialog.setHeaderTitle(text("hbac_categories") + " · " + rule.name());
        var result = new Span();
        result.getElement().setAttribute("role", "status");
        var rows = new VerticalLayout();
        Runnable load = () -> {
            rows.removeAll();
            result.setText("");
            try {
                var current = directory.hbacAssignments(rule.name());
                for (var category : FreeIpaHbacDto.Category.values()) {
                    String label = text("hbac_category_" + category.name().toLowerCase(java.util.Locale.ROOT));
                    boolean all = current.allCategories().contains(category);
                    var next = all ? "hbac_category_explicit" : "hbac_category_all";
                    Button change = new Button(text(next), event -> {
                        var confirm = new ConfirmDialog();
                        confirm.setHeader(text(next));
                        confirm.setText(rule.name() + " · " + label);
                        confirm.setCancelable(true);
                        confirm.setCancelText(text("cancel"));
                        confirm.setConfirmText(text(next));
                        confirm.addConfirmListener(confirmed -> {
                            if (update(result, () -> directory.setHbacCategory(rule.name(), category, !all))) {
                                dialog.close();
                            }
                        });
                        confirm.open();
                    });
                    var row = new HorizontalLayout(new Span(label), new Span(text(all
                            ? "hbac_category_mode_all" : "hbac_category_mode_explicit")), change);
                    row.setAlignItems(com.vaadin.flow.component.orderedlayout.FlexComponent.Alignment.CENTER);
                    rows.add(row);
                }
            } catch (RestClientException exception) {
                result.setText(text("read_error"));
            }
        };
        dialog.add(new VerticalLayout(rows, result));
        dialog.getFooter().add(new Button(text("cancel"), event -> dialog.close()));
        load.run();
        dialog.open();
    }

    private void editMember(FreeIpaHbacDto.Rule rule) {
        if (rule == null) return;
        Dialog editor = new Dialog();
        editor.setHeaderTitle(text("hbac_members") + " · " + rule.name());
        ComboBox<FreeIpaHbacDto.Member> type = new ComboBox<>(text("hbac_member_type"));
        type.setItems(FreeIpaHbacDto.Member.values());
        type.setItemLabelGenerator(value -> text("hbac_member_" + value.name().toLowerCase(java.util.Locale.ROOT)));
        type.setValue(FreeIpaHbacDto.Member.USER);
        TextField name = new TextField(text("name"));
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        ComboBox<String> assigned = new ComboBox<>(text("hbac_assigned"));
        assigned.setItemLabelGenerator(value -> value);
        assigned.addValueChangeListener(event -> {
            if (event.getValue() != null) name.setValue(event.getValue());
        });
        try {
            var current = directory.hbacAssignments(rule.name());
            assigned.setItems(current.members().getOrDefault(type.getValue(), List.of()));
            type.addValueChangeListener(event -> {
                assigned.clear();
                name.clear();
                var selected = event.getValue();
                assigned.setItems(selected == null ? List.of() : current.members().getOrDefault(selected, List.of()));
            });
        } catch (RestClientException exception) {
            assigned.setEnabled(false);
            result.setText(text("read_error"));
        }
        editor.add(new VerticalLayout(type, assigned, name, result));
        editor.getFooter().add(new Button(text("cancel"), event -> editor.close()),
                new Button(text("remove_member"), event -> {
                    if (changeMember(rule, type, name, result, false)) editor.close();
                }), new Button(text("add_member"), event -> {
                    if (changeMember(rule, type, name, result, true)) editor.close();
                }));
        editor.open();
    }

    private boolean changeMember(FreeIpaHbacDto.Rule rule, ComboBox<FreeIpaHbacDto.Member> type,
                                 TextField name, Span result, boolean add) {
        name.setInvalid(name.getValue().isBlank());
        type.setInvalid(type.isEmpty());
        return !name.isInvalid() && !type.isInvalid() && update(result, () ->
                directory.changeHbacMember(rule.name(), type.getValue(), name.getValue().strip(), add));
    }

    private void confirm(String action, String name, Runnable operation) {
        var dialog = new ConfirmDialog();
        dialog.setHeader(text(action));
        dialog.setText(name);
        dialog.setCancelable(true);
        dialog.setCancelText(text("cancel"));
        dialog.setConfirmText(text(action));
        dialog.addConfirmListener(event -> update(status, operation));
        dialog.open();
    }

    private boolean update(Span result, Runnable operation) {
        try {
            operation.run();
        } catch (org.springframework.web.client.HttpClientErrorException.Conflict exception) {
            result.setText(text("write_rejected"));
            return false;
        } catch (RestClientException exception) {
            result.setText(text("write_error"));
            return false;
        }
        refresh();
        return true;
    }

    private void showList(VerticalLayout result, String key, List<String> values) {
        if (!values.isEmpty()) result.add(new Span(text(key) + ": " + String.join(", ", values)));
    }

    private String text(String key) {
        return translate.apply("freeipa." + key);
    }
}
