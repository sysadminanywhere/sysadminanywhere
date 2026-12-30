package com.sysadminanywhere.views.management;

import com.sysadminanywhere.service.DirectoryBrowseService.EntraCatalog;
import com.sysadminanywhere.service.EntraGraphService.EditableEntry;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.textfield.TextField;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.util.ConcurrentModificationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

final class EntraEntryEditor {
    private EntraEntryEditor() {}

    static Dialog build(EntraCatalog catalog, EditableEntry entry, Function<String, String> text, Runnable refresh) {
        var form = new FormLayout();
        var fields = new LinkedHashMap<String, TextField>();
        for (String key : entry.group() ? List.of("displayName", "description") : List.of("displayName", "givenName", "surname")) {
            String label = switch (key) {
                case "description" -> "update_group_dialog.description";
                case "givenName" -> "update_user_dialog.first_name";
                case "surname" -> "update_user_dialog.last_name";
                default -> "update_user_dialog.display_name";
            };
            var input = new TextField(text.apply(label));
            input.setValue(entry.fields().get(key));
            input.setRequired("displayName".equals(key));
            fields.put(key, input);
            form.add(input);
            if (entry.group() || key.equals("displayName")) form.setColspan(input, 2);
        }
        return DirectoryEditor.form(entry.group(), entry.fields().get("displayName"), form, text, error -> {
            var display = fields.get("displayName");
            display.setInvalid(display.getValue().isBlank());
            String message;
            if (display.isInvalid()) {
                message = "catalog.name_required";
            } else {
                Map<String, String> values = new LinkedHashMap<>();
                fields.forEach((key, field) -> values.put(key, field.getValue()));
                if (values.equals(entry.fields())) return;
                try {
                    catalog.graph().update(entry, values);
                    refresh.run();
                    return;
                } catch (ConcurrentModificationException ex) {
                    message = "catalog.changed";
                } catch (AccessDeniedException ex) {
                    message = "entra.edit_unavailable";
                } catch (HttpClientErrorException.BadRequest ex) {
                    message = "entra.invalid_profile";
                } catch (HttpClientErrorException.Conflict ex) {
                    message = "catalog.changed";
                } catch (HttpClientErrorException | OAuth2AuthorizationException ex) {
                    message = catalog.errorKey(ex);
                } catch (RestClientException ex) {
                    message = "entra.write_unknown";
                }
            }
            error.setText(text.apply(message));
            error.setVisible(true);
        });
    }
}
