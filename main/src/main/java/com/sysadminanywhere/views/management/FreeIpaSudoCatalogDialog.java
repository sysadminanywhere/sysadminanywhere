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
import com.vaadin.flow.component.textfield.TextField;
import java.util.Map;
import java.util.function.Function;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

final class FreeIpaSudoCatalogDialog extends Dialog {
    private final LdapCatalogClient directory;
    private final Function<String, String> translate;
    private final ComboBox<FreeIpaSudoDto.Catalog> catalog = new ComboBox<>();
    private final Grid<FreeIpaSudoDto.CatalogEntry> entries = new Grid<>();
    private final Span status = new Span();

    FreeIpaSudoCatalogDialog(LdapCatalogClient directory, Function<String, String> translate) {
        this.directory = directory;
        this.translate = translate;
        setHeaderTitle(text("sudo_catalog"));
        setWidth("min(55rem, 95vw)");

        catalog.setLabel(text("sudo_catalog_type"));
        catalog.setItems(FreeIpaSudoDto.Catalog.values());
        catalog.setItemLabelGenerator(value -> text(value == FreeIpaSudoDto.Catalog.GROUP
                ? "sudo_command_groups" : "sudo_commands"));
        catalog.setValue(FreeIpaSudoDto.Catalog.COMMAND);
        catalog.addValueChangeListener(event -> refresh());

        entries.addColumn(FreeIpaSudoDto.CatalogEntry::name).setHeader(text("name"));
        entries.addColumn(FreeIpaSudoDto.CatalogEntry::description).setHeader(text("description"));
        entries.setHeight("18rem");
        status.getElement().setAttribute("role", "status");
        Button edit = new Button(text("edit"), event -> edit(entries.asSingleSelect().getValue()));
        Button remove = new Button(text("delete"), event -> delete(entries.asSingleSelect().getValue()));
        Button members = new Button(text("sudo_commands"), event -> members(entries.asSingleSelect().getValue()));
        var selectionActions = new HorizontalLayout(edit, remove, members);
        selectionActions.setVisible(false);
        entries.asSingleSelect().addValueChangeListener(event -> {
            selectionActions.setVisible(event.getValue() != null);
            members.setVisible(catalog.getValue() == FreeIpaSudoDto.Catalog.GROUP);
        });
        add(new VerticalLayout(catalog, new Button(text("create"), event -> edit(null)), entries, selectionActions, status));
        getFooter().add(new Button(text("cancel"), event -> close()));
        refresh();
    }

    private void refresh() {
        entries.deselectAll();
        entries.setItems();
        try {
            var listing = directory.sudoCatalog(catalog.getValue());
            entries.setItems(listing.entries());
            status.setText(listing.truncated() ? text("limit") : listing.entries().isEmpty() ? text("no_results") : "");
        } catch (RestClientException exception) {
            status.setText(text("read_error"));
        }
    }

    private void edit(FreeIpaSudoDto.CatalogEntry entry) {
        var type = catalog.getValue();
        boolean create = entry == null;
        var editor = new Dialog();
        editor.setHeaderTitle(text(create ? "create" : "edit"));
        TextField name = new TextField(text("name"));
        name.setMaxLength(type == FreeIpaSudoDto.Catalog.GROUP ? 255 : 4096);
        TextField description = new TextField(text("description"));
        if (!create) {
            name.setValue(entry.name());
            name.setReadOnly(true);
            description.setValue(entry.description());
        }
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        editor.add(new VerticalLayout(name, description, result));
        editor.getFooter().add(new Button(text("cancel"), event -> editor.close()), new Button(text("save"), event -> {
            name.setInvalid(name.getValue().isBlank());
            if (name.isInvalid()) return;
            var settings = new FreeIpaSudoDto.Description(description.getValue());
            if (update(result, () -> {
                if (create) directory.createSudoCatalogEntry(type, name.getValue().strip(), settings);
                else directory.updateSudoCatalogEntry(type, entry.name(), settings);
            })) editor.close();
        }));
        editor.open();
    }

    private void delete(FreeIpaSudoDto.CatalogEntry entry) {
        if (entry == null) return;
        var type = catalog.getValue();
        var confirmation = new ConfirmDialog();
        confirmation.setHeader(text("delete"));
        confirmation.setText(entry.name());
        confirmation.setCancelable(true);
        confirmation.setCancelText(text("cancel"));
        confirmation.setConfirmText(text("delete"));
        confirmation.addConfirmListener(event -> update(status, () -> directory.deleteSudoCatalogEntry(type, entry.name())));
        confirmation.open();
    }

    private void members(FreeIpaSudoDto.CatalogEntry group) {
        if (group == null) return;
        var editor = new Dialog();
        editor.setHeaderTitle(text("sudo_commands") + " · " + group.name());
        ComboBox<String> assigned = new ComboBox<>(text("hbac_assigned"));
        TextField command = new TextField(text("sudo_command"));
        command.setMaxLength(4096);
        assigned.addValueChangeListener(event -> {
            if (event.getValue() != null) command.setValue(event.getValue());
        });
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        try {
            assigned.setItems(directory.sudoCommandGroupMembers(group.name()));
        } catch (RestClientException exception) {
            assigned.setEnabled(false);
            result.setText(text("read_error"));
        }
        editor.add(new VerticalLayout(assigned, command, result));
        editor.getFooter().add(new Button(text("cancel"), event -> editor.close()),
                new Button(text("remove_member"), event -> changeMember(editor, group, command, result, false)),
                new Button(text("add_member"), event -> changeMember(editor, group, command, result, true)));
        editor.open();
    }

    private void changeMember(Dialog editor, FreeIpaSudoDto.CatalogEntry group, TextField command, Span result, boolean add) {
        command.setInvalid(command.getValue().isBlank());
        if (!command.isInvalid() && update(result, () -> directory.changeSudoCommandGroupMember(group.name(),
                Map.of("command", command.getValue().strip(), "add", add)))) editor.close();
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
