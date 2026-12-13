package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult.Entry;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.notification.Notification;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class FreeIpaBulkAccounts {
    interface Labels {
        String text(String key, Object... args);
    }

    private final Set<String> selected = new LinkedHashSet<>();
    private final LdapCatalogClient client;
    private final Labels labels;
    private final Runnable refresh;

    FreeIpaBulkAccounts(Grid<Entry> grid, LdapCatalogClient client, Labels labels, Runnable refresh) {
        this.client = client;
        this.labels = labels;
        this.refresh = refresh;
        grid.addComponentColumn(entry -> {
            var checkbox = new Checkbox();
            checkbox.setAriaLabel(labels.text("catalog.select", entry.name()));
            checkbox.setValue(selected.contains(entry.name()));
            checkbox.addValueChangeListener(event -> {
                if (event.getValue()) selected.add(entry.name());
                else selected.remove(entry.name());
            });
            return checkbox;
        }).setAutoWidth(true).setFlexGrow(0);
    }

    void reset() {
        selected.clear();
    }

    void addTo(MenuBar menu) {
        var actions = menu.addItem("⋯").getSubMenu();
        actions.addItem(labels.text("users_view.bulk_enable"), event -> confirm(false));
        actions.addItem(labels.text("users_view.bulk_disable"), event -> confirm(true));
    }

    private void confirm(boolean disabled) {
        if (selected.isEmpty()) {
            Notification.show(labels.text("users_view.bulk_no_selection"));
            return;
        }
        var names = List.copyOf(selected);
        var dialog = new ConfirmDialog();
        String action = labels.text(disabled ? "users_view.bulk_disable" : "users_view.bulk_enable");
        dialog.setHeader(action);
        dialog.setText(labels.text("bulk.preview", String.join(", ", names)));
        dialog.setCancelable(true);
        dialog.setCancelText(labels.text("common.cancel"));
        dialog.setConfirmText(action);
        dialog.addConfirmListener(event -> {
            var results = apply(client, names, disabled);
            refresh.run();
            var report = new Dialog();
            report.setHeaderTitle(action);
            results.forEach((name, key) -> report.add(new Paragraph(name + " — " + labels.text(key))));
            report.getFooter().add(new Button(labels.text("common.close"), e -> report.close()));
            report.open();
        });
        dialog.open();
    }

    static Map<String, String> apply(LdapCatalogClient client, List<String> names, boolean disabled) {
        Map<String, String> results = new LinkedHashMap<>();
        boolean stopped = false;
        for (String name : new LinkedHashSet<>(names)) {
            if (stopped) {
                results.put(name, "catalog.not_attempted");
                continue;
            }
            try {
                client.setDisabled(name, disabled);
                results.put(name, "freeipa.write_done");
            } catch (HttpClientErrorException ex) {
                String key = switch (ex.getStatusCode().value()) {
                    case 400 -> "freeipa.write_invalid";
                    case 403 -> "freeipa.write_denied";
                    case 404 -> "freeipa.write_missing";
                    case 409 -> "freeipa.write_rejected";
                    case 401 -> "catalog.session_expired";
                    case 429 -> "catalog.throttled";
                    default -> "freeipa.write_error";
                };
                results.put(name, key);
                stopped = !key.startsWith("freeipa.") || key.equals("freeipa.write_error");
            } catch (RestClientException ex) {
                results.put(name, "freeipa.write_error");
                stopped = true;
            }
        }
        return results;
    }
}
