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
import com.vaadin.flow.component.textfield.TextField;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

final class LdapBulkAccounts {
    interface Labels {
        String text(String key, Object... args);
    }

    private final Set<String> selected = new LinkedHashSet<>();
    private final LdapCatalogClient client;
    private final String provider;
    private final Labels labels;
    private final Runnable refresh;

    LdapBulkAccounts(Grid<Entry> grid, LdapCatalogClient client, String provider, Labels labels, Runnable refresh) {
        this.client = client;
        this.provider = provider;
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
        if ("freeipa".equals(provider)) {
            actions.addItem(labels.text("users_view.bulk_enable"), event -> changeState(false));
            actions.addItem(labels.text("users_view.bulk_disable"), event -> changeState(true));
        }
        actions.addItem(labels.text("bulk.add_to_group"), event -> membership(true));
        actions.addItem(labels.text("bulk.remove_from_group"), event -> membership(false));
    }

    private boolean hasSelection() {
        if (!selected.isEmpty()) return true;
        Notification.show(labels.text("users_view.bulk_no_selection"));
        return false;
    }

    private void changeState(boolean disabled) {
        if (!hasSelection()) return;
        String action = labels.text(disabled ? "users_view.bulk_disable" : "users_view.bulk_enable");
        confirm(action, List.copyOf(selected), name -> client.setDisabled(name, disabled));
    }

    private void membership(boolean add) {
        if (!hasSelection()) return;
        var names = List.copyOf(selected);
        var dialog = new Dialog();
        String action = labels.text(add ? "bulk.add_to_group" : "bulk.remove_from_group");
        dialog.setHeaderTitle(action);
        var target = new TextField(labels.text("bulk.group_label"));
        target.setRequired(true);
        target.setMaxLength(255);
        target.setErrorMessage(labels.text("bulk.group_required"));
        dialog.add(target);
        dialog.getFooter().add(new Button(labels.text("common.cancel"), event -> dialog.close()),
                new Button(action, event -> {
                    String group = target.getValue();
                    if (group.isBlank()) {
                        target.setInvalid(true);
                        return;
                    }
                    dialog.close();
                    confirm(action + " — " + group, names,
                            name -> client.changeUserMember(provider, group, name, add));
                }));
        dialog.open();
    }

    private void confirm(String action, List<String> names, Consumer<String> operation) {
        var dialog = new ConfirmDialog();
        dialog.setHeader(action);
        dialog.setText(labels.text("bulk.preview", String.join(", ", names)));
        dialog.setCancelable(true);
        dialog.setCancelText(labels.text("common.cancel"));
        dialog.setConfirmText(labels.text("common.yes"));
        dialog.addConfirmListener(event -> {
            var results = apply(provider, names, operation);
            refresh.run();
            var report = new Dialog();
            report.setHeaderTitle(action);
            results.forEach((name, key) -> report.add(new Paragraph(name + " — " + labels.text(key))));
            var rejected = rejectedNames(provider, results);
            if (!rejected.isEmpty()) {
                report.getFooter().add(new Button(labels.text("catalog.retry_rejected"), e -> {
                    report.close();
                    confirm(action, rejected, operation);
                }));
            }
            report.getFooter().add(new Button(labels.text("common.close"), e -> report.close()));
            report.open();
        });
        dialog.open();
    }

    static List<String> rejectedNames(String provider, Map<String, String> results) {
        var rejected = Set.of(provider + ".write_invalid", provider + ".write_denied",
                provider + ".write_missing", provider + ".write_rejected");
        return results.entrySet().stream().filter(entry -> rejected.contains(entry.getValue()))
                .map(Map.Entry::getKey).toList();
    }

    static Map<String, String> apply(String provider, List<String> names, Consumer<String> operation) {
        Map<String, String> results = new LinkedHashMap<>();
        boolean stopped = false;
        for (String name : new LinkedHashSet<>(names)) {
            if (stopped) {
                results.put(name, "catalog.not_attempted");
                continue;
            }
            try {
                operation.accept(name);
                results.put(name, provider + ".write_done");
            } catch (HttpClientErrorException ex) {
                String key = switch (ex.getStatusCode().value()) {
                    case 400 -> provider + ".write_invalid";
                    case 403 -> provider + ".write_denied";
                    case 404 -> provider + ".write_missing";
                    case 409 -> provider + ".write_rejected";
                    case 401 -> "catalog.session_expired";
                    case 429 -> "catalog.throttled";
                    default -> provider + ".write_error";
                };
                results.put(name, key);
                stopped = switch (ex.getStatusCode().value()) {
                    case 400, 403, 404, 409 -> false;
                    default -> true;
                };
            } catch (RestClientException ex) {
                results.put(name, provider + ".write_error");
                stopped = true;
            }
        }
        return results;
    }
}
