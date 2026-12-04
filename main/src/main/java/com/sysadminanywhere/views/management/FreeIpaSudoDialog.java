package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.dto.FreeIpaSudoDto;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

final class FreeIpaSudoDialog extends Dialog {
    private final LdapCatalogClient directory;
    private final Function<String, String> translate;
    private final Grid<FreeIpaSudoDto> rules = new Grid<>();
    private final Span status = new Span();

    FreeIpaSudoDialog(LdapCatalogClient directory, Function<String, String> translate) {
        this.directory = directory;
        this.translate = translate;
        setHeaderTitle(text("sudo"));
        setWidth("min(55rem, 95vw)");
        rules.addColumn(FreeIpaSudoDto::name).setHeader(text("name"));
        rules.addColumn(FreeIpaSudoDto::description).setHeader(text("description"));
        rules.addColumn(FreeIpaSudoDto::order).setHeader(text("sudo_order")).setSortable(true);
        rules.addColumn(rule -> rule.enabled() == null ? "" : text(rule.enabled() ? "enabled" : "disabled"))
                .setHeader(text("sudo_status"));
        rules.setHeight("18rem");
        status.getElement().setAttribute("role", "status");

        Button edit = new Button(text("edit"), event -> editRule(rules.asSingleSelect().getValue()));
        Button members = new Button(text("hbac_members"), event -> assignments(rules.asSingleSelect().getValue()));
        Button toggle = new Button();
        toggle.addClickListener(event -> {
            var rule = rules.asSingleSelect().getValue();
            if (rule != null && rule.enabled() != null) {
                confirm(rule.enabled() ? "hbac_disable" : "hbac_enable", rule.name(),
                        () -> directory.setSudoRuleEnabled(rule.name(), !rule.enabled()));
            }
        });
        Button delete = new Button(text("delete"), event -> {
            var rule = rules.asSingleSelect().getValue();
            if (rule != null) confirm("delete", rule.name(), () -> directory.deleteSudoRule(rule.name()));
        });
        Button categories = new Button(text("hbac_categories"), event -> categories(rules.asSingleSelect().getValue()));
        Button options = new Button(text("sudo_options"), event -> options(rules.asSingleSelect().getValue()));
        var actions = new HorizontalLayout(edit, members, categories, options, toggle, delete);
        actions.setVisible(false);
        rules.asSingleSelect().addValueChangeListener(event -> {
            var rule = event.getValue();
            actions.setVisible(rule != null);
            toggle.setVisible(rule != null && rule.enabled() != null);
            if (rule != null) toggle.setText(text(Boolean.TRUE.equals(rule.enabled()) ? "hbac_disable" : "hbac_enable"));
        });
        add(new VerticalLayout(new HorizontalLayout(new Button(text("create"), event -> editRule(null)),
                new Button(text("sudo_catalog"), event -> new FreeIpaSudoCatalogDialog(directory, translate).open())),
                rules, actions, status));
        getFooter().add(new Button(text("cancel"), event -> close()));
        refresh();
    }

    private void refresh() {
        rules.deselectAll();
        rules.setItems();
        try {
            var listing = directory.sudoRules();
            rules.setItems(listing.rules());
            status.setText(listing.truncated() ? text("limit") : listing.rules().isEmpty() ? text("no_results") : "");
        } catch (RestClientException exception) {
            status.setText(text("read_error"));
        }
    }

    private void editRule(FreeIpaSudoDto rule) {
        Dialog editor = new Dialog();
        boolean create = rule == null;
        editor.setHeaderTitle(text(create ? "create" : "edit"));
        TextField name = new TextField(text("name"));
        name.setMaxLength(255);
        TextField description = new TextField(text("description"));
        IntegerField order = new IntegerField(text("sudo_order"));
        order.setMin(0);
        order.setRequired(true);
        order.setValue(0);
        if (!create) {
            name.setValue(rule.name());
            name.setReadOnly(true);
            description.setValue(rule.description());
            if (rule.order() != null) order.setValue(rule.order());
        }
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        editor.add(new VerticalLayout(name, description, order, result));
        editor.getFooter().add(new Button(text("cancel"), event -> editor.close()), new Button(text("save"), event -> {
            name.setInvalid(name.getValue().isBlank());
            order.setInvalid(order.getValue() == null || order.getValue() < 0);
            if (name.isInvalid() || order.isInvalid()) return;
            var settings = new FreeIpaSudoDto.Settings(description.getValue(), order.getValue());
            if (update(result, () -> {
                if (create) directory.createSudoRule(name.getValue().strip(), settings);
                else directory.updateSudoRule(rule.name(), settings);
            })) editor.close();
        }));
        editor.open();
    }

    private void options(FreeIpaSudoDto rule) {
        if (rule == null) return;
        Dialog editor = new Dialog();
        editor.setHeaderTitle(text("sudo_options") + " · " + rule.name());
        ComboBox<String> assigned = new ComboBox<>(text("sudo_options"));
        TextField option = new TextField(text("sudo_option"));
        option.setMaxLength(4096);
        assigned.addValueChangeListener(event -> {
            if (event.getValue() != null) option.setValue(event.getValue());
        });
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        try {
            assigned.setItems(directory.sudoAssignments(rule.name()).options());
        } catch (RestClientException exception) {
            assigned.setEnabled(false);
            result.setText(text("read_error"));
        }
        editor.add(new VerticalLayout(assigned, option, result));
        editor.getFooter().add(new Button(text("cancel"), event -> editor.close()),
                new Button(text("delete"), event -> changeOption(editor, rule, option, result, false)),
                new Button(text("save"), event -> changeOption(editor, rule, option, result, true)));
        editor.open();
    }

    private void changeOption(Dialog editor, FreeIpaSudoDto rule, TextField option, Span result, boolean add) {
        option.setInvalid(option.getValue().isBlank());
        if (!option.isInvalid() && update(result, () -> directory.changeSudoOption(rule.name(), add,
                java.util.Map.of("value", option.getValue().strip())))) editor.close();
    }

    private void categories(FreeIpaSudoDto rule) {
        if (rule == null) return;
        Dialog editor = new Dialog();
        editor.setHeaderTitle(text("hbac_categories") + " · " + rule.name());
        VerticalLayout rows = new VerticalLayout();
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        try {
            var current = directory.sudoAssignments(rule.name());
            for (var category : FreeIpaSudoDto.Category.values()) {
                boolean all = current.allCategories().contains(category);
                String label = text("sudo_category_" + category.name().toLowerCase(Locale.ROOT));
                String next = all ? "hbac_category_explicit" : "hbac_category_all";
                Button change = new Button(text(next), event -> {
                    var confirmation = new ConfirmDialog();
                    confirmation.setHeader(text(next));
                    confirmation.setText(rule.name() + " · " + label);
                    confirmation.setCancelable(true);
                    confirmation.setCancelText(text("cancel"));
                    confirmation.setConfirmText(text(next));
                    confirmation.addConfirmListener(confirmed -> {
                        if (update(result, () -> directory.setSudoCategory(rule.name(), category, !all))) editor.close();
                    });
                    confirmation.open();
                });
                rows.add(new HorizontalLayout(new Span(label),
                        new Span(text(all ? "hbac_category_mode_all" : "hbac_category_mode_explicit")), change));
            }
        } catch (RestClientException exception) {
            result.setText(text("read_error"));
        }
        editor.add(rows, result);
        editor.getFooter().add(new Button(text("cancel"), event -> editor.close()));
        editor.open();
    }

    private void assignments(FreeIpaSudoDto rule) {
        if (rule == null) return;
        Dialog editor = new Dialog();
        editor.setHeaderTitle(text("hbac_members") + " · " + rule.name());
        ComboBox<FreeIpaSudoDto.Member> type = new ComboBox<>(text("hbac_member_type"));
        type.setItems(FreeIpaSudoDto.Member.values());
        type.setItemLabelGenerator(value -> text("sudo_member_" + value.name().toLowerCase(Locale.ROOT)));
        type.setValue(FreeIpaSudoDto.Member.USER);
        ComboBox<String> assigned = new ComboBox<>(text("hbac_assigned"));
        ComboBox<String> external = new ComboBox<>(text("sudo_external_assignments"));
        TextField name = new TextField(text("name"));
        name.setMaxLength(4096);
        assigned.addValueChangeListener(event -> {
            if (event.getValue() != null) name.setValue(event.getValue());
        });
        external.addValueChangeListener(event -> {
            if (event.getValue() != null) name.setValue(event.getValue());
        });
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        try {
            var current = directory.sudoAssignments(rule.name());
            var externalMembers = current.externalMembers() == null
                    ? java.util.Map.<FreeIpaSudoDto.Member, List<String>>of() : current.externalMembers();
            java.util.function.Consumer<FreeIpaSudoDto.Member> refreshChoices = selected -> {
                assigned.clear();
                external.clear();
                name.clear();
                assigned.setItems(selected == null ? List.of() : current.members().getOrDefault(selected, List.of()));
                var externalType = selected == FreeIpaSudoDto.Member.GROUP ? FreeIpaSudoDto.Member.USER : selected;
                external.setItems(externalType == null ? List.of() : externalMembers.getOrDefault(externalType, List.of()));
                external.setVisible(selected != null && selected.externalAttribute() != null);
            };
            type.addValueChangeListener(event -> refreshChoices.accept(event.getValue()));
            refreshChoices.accept(type.getValue());
        } catch (RestClientException exception) {
            assigned.setEnabled(false);
            external.setEnabled(false);
            result.setText(text("read_error"));
        }

        editor.add(new VerticalLayout(type, assigned, external, name, result));
        editor.getFooter().add(new Button(text("cancel"), event -> editor.close()),
                new Button(text("remove_member"), event -> {
                    if (changeMember(rule, type, name, result, false)) editor.close();
                }), new Button(text("add_member"), event -> {
                    if (changeMember(rule, type, name, result, true)) editor.close();
                }));
        editor.open();
    }

    private boolean changeMember(FreeIpaSudoDto rule, ComboBox<FreeIpaSudoDto.Member> type,
                                 TextField name, Span result, boolean add) {
        name.setInvalid(name.getValue().isBlank());
        type.setInvalid(type.isEmpty());
        return !name.isInvalid() && !type.isInvalid() && update(result, () ->
                directory.changeSudoMember(rule.name(), type.getValue(), name.getValue().strip(), add));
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
        } catch (HttpClientErrorException.BadRequest exception) {
            result.setText(text("write_invalid"));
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
        refresh();
        return true;
    }

    private String text(String key) {
        return translate.apply("freeipa." + key);
    }
}
