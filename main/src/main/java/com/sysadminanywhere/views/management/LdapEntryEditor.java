package com.sysadminanywhere.views.management;

import com.sysadminanywhere.service.DirectoryBrowseService;
import com.sysadminanywhere.common.directory.dto.FreeIpaGroupSettings;
import com.sysadminanywhere.common.directory.dto.OpenLdapDescriptionDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import com.sysadminanywhere.service.DirectoryBrowseService.LdapCatalog;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.tabs.TabSheet;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.textfield.TextField;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

final class LdapEntryEditor {
    private final LdapCatalog catalog;
    private final Function<String, String> text;
    private final Runnable refresh;
    private final boolean ipa;

    LdapEntryEditor(LdapCatalog catalog, Function<String, String> text, Runnable refresh) {
        this.catalog = catalog;
        this.text = text;
        this.refresh = refresh;
        this.ipa = catalog.provider().equals("freeipa");
    }

    Dialog build(boolean group, String name) {
        if (group) return group(name);
        return ipa ? freeIpaUser(name) : openLdapUser(name);
    }

    private TextField field(String label, String value, int length) {
        var field = new TextField(text.apply(label));
        field.setMaxLength(length);
        field.setValue(value == null ? "" : value);
        return field;
    }

    private Dialog group(String name) {
        var original = catalog.details(true, name);
        var form = new FormLayout();
        var descriptions = original.getOrDefault("description", List.of());
        var description = field("update_group_dialog.description", String.join(", ", descriptions), 1024);
        description.setReadOnly(descriptions.size() > 1);
        form.add(description);
        form.setColspan(description, 2);
        var gids = original.getOrDefault("gidnumber", List.of());
        var convert = new Checkbox(text.apply("freeipa.convert_posix_group"));
        var gid = field("freeipa.group_detail.gidnumber", gids.isEmpty() ? "" : gids.getFirst(), 10);
        if (ipa) {
            convert.setVisible(gids.isEmpty());
            gid.setEnabled(!gids.isEmpty());
            convert.addValueChangeListener(event -> gid.setEnabled(event.getValue()));
            form.add(convert, gid);
        }
        return editor(true, name, form, () -> {
            if (description.isReadOnly() || gids.size() > 1) return "catalog.multiple_values";
            String number = gid.getValue().strip();
            boolean changeGid = ipa && gid.isEnabled() && !number.equals(gids.isEmpty() ? "" : gids.getFirst());
            if (changeGid && (!number.matches("[0-9]{1,10}") || Long.parseLong(number) < 1
                    || Long.parseLong(number) > 4294967294L)) return "freeipa.write_invalid";
            if (!changeGid && !convert.getValue() && descriptions.equals(List.of(description.getValue()))) return "";
            if (!changeGid && !convert.getValue() && descriptions.isEmpty() && description.isEmpty()) return "";
            var current = catalog.details(true, name);
            if (!descriptions.equals(current.getOrDefault("description", List.of()))
                    || !gids.equals(current.getOrDefault("gidnumber", List.of()))) return "catalog.changed";
            if (ipa) {
                catalog.client().updateGroup(name, new FreeIpaGroupSettings(description.getValue(),
                        convert.getValue() ? Boolean.TRUE : null, changeGid ? Long.valueOf(number) : null));
            } else {
                catalog.client().updateOpenLdapGroupDescription(name, new OpenLdapDescriptionDto(description.getValue(), descriptions));
            }
            return null;
        });
    }

    private Dialog freeIpaUser(String name) {
        var original = catalog.details(false, name);
        var tabs = new TabSheet();
        var names = new FormLayout();
        var main = new FormLayout();
        tabs.add(text.apply("update_user_dialog.tab_name"), names);
        tabs.add(text.apply("update_user_dialog.tab_main"), main);
        Map<String, TextField> fields = new LinkedHashMap<>();
        for (String key : List.of("cn", "givenname", "sn", "mail", "homedirectory", "loginshell")) {
            var values = original.getOrDefault(key, List.of());
            String label = switch (key) {
                case "cn" -> "update_user_dialog.display_name";
                case "givenname" -> "update_user_dialog.first_name";
                case "sn" -> "update_user_dialog.last_name";
                case "mail" -> "update_user_dialog.email";
                default -> "freeipa.user_detail." + key;
            };
            var input = field(label, String.join(", ", values), 1024);
            input.setReadOnly(values.size() > 1);
            input.setRequired(key.equals("cn") || key.equals("givenname") || key.equals("sn"));
            fields.put(key, input);
            var form = switch (key) {
                case "cn", "givenname", "sn" -> names;
                default -> main;
            };
            form.add(input);
            if (key.equals("cn")) form.setColspan(input, 2);
        }
        return editor(false, name, tabs, () -> {
            Map<String, String> changes = new LinkedHashMap<>();
            fields.forEach((key, input) -> {
                if (!input.isReadOnly() && !input.getValue().equals(String.join(", ", original.getOrDefault(key, List.of())))) {
                    changes.put(key, input.getValue());
                }
            });
            if (changes.isEmpty()) return "";
            var current = catalog.details(false, name);
            for (String key : changes.keySet()) {
                if (!original.getOrDefault(key, List.of()).equals(current.getOrDefault(key, List.of()))) return "catalog.changed";
            }
            catalog.client().updateUser("attributes", name, changes);
            return null;
        });
    }

    private Dialog openLdapUser(String name) {
        var original = catalog.client().openLdapUserDetails(name);
        boolean posix = "posixAccount".equals(original.profile().objectClass());
        boolean cnLogin = "cn".equals(original.profile().loginAttribute());
        var attributes = original.attributes();
        var cn = field("openldap.common_name", attributes.commonName(), 256);
        cn.setReadOnly(cnLogin);
        cn.setRequired(!cnLogin);
        var detail = field(posix ? "openldap.home_directory" : "update_user_dialog.last_name",
                posix ? attributes.homeDirectory() : attributes.surname(), posix ? 1024 : 256);
        detail.setRequired(true);
        var form = new FormLayout(cn, detail);
        return editor(false, name, form, () -> {
            cn.setInvalid(!cnLogin && cn.getValue().isBlank());
            detail.setInvalid(posix ? !detail.getValue().startsWith("/") : detail.getValue().isBlank());
            if (cn.isInvalid() || detail.isInvalid()) return "openldap.write_invalid";
            if (cn.getValue().equals(attributes.commonName())
                    && detail.getValue().equals(posix ? attributes.homeDirectory() : attributes.surname())) return "";
            if (!original.equals(catalog.client().openLdapUserDetails(name))) return "catalog.changed";
            catalog.client().updateOpenLdapUserAttributes(name, new OpenLdapUserDto.Update(
                    cnLogin ? null : cn.getValue(), posix ? null : detail.getValue(), posix ? detail.getValue() : null, attributes));
            return null;
        });
    }

    private Dialog editor(boolean group, String name, Component form, Supplier<String> save) {
        return DirectoryEditor.form(group, name, form, text, error -> {
            String key;
            try {
                key = save.get();
            } catch (HttpClientErrorException ex) {
                key = switch (ex.getStatusCode().value()) {
                    case 400 -> catalog.provider() + ".write_invalid";
                    case 403 -> catalog.provider() + ".write_denied";
                    case 404 -> "catalog.missing";
                    case 409 -> catalog.provider() + ".write_rejected";
                    case 401, 429 -> catalog.errorKey(ex);
                    default -> catalog.provider() + ".write_error";
                };
            } catch (RestClientException ex) {
                key = DirectoryBrowseService.writeErrorKey(ex, catalog.provider() + ".write_error");
            }
            if (key == null) refresh.run();
            else if (!key.isEmpty()) {
                error.setText(text.apply(key));
                error.setVisible(true);
            }
        });
    }
}
