package com.sysadminanywhere.views.domain;

import com.sysadminanywhere.client.directory.LdapServiceClient;
import com.sysadminanywhere.common.directory.dto.EntryDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyLinkDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyOptionsDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyTargetDto;
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.textfield.IntegerField;
import org.springframework.web.client.HttpClientErrorException;
import java.util.Map;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.context.MessageSource;
import org.springframework.web.client.RestClientException;

import javax.naming.InvalidNameException;
import javax.naming.ldap.LdapName;
import java.util.List;

@Route("domain/group-policies")
@RolesAllowed("ADMIN")
public class GroupPoliciesView extends VerticalLayout implements HasDynamicTitle {
    private final LdapServiceClient directory;
    private final MessageSource messages;
    private final LocaleService locale;
    private final Grid<EntryDto> policies = new Grid<>();
    private final Grid<GroupPolicyLinkDto> links = new Grid<>();
    private final Span status = new Span();
    private final Span linkStatus = new Span();
    private final Span details = new Span();
    private final Button manage;
    private final Button rename;
    private final Button sections;
    private final Button sysvol;
    private List<EntryDto> policyEntries = List.of();
    private List<GroupPolicyLinkDto> directLinks = List.of();
    private boolean linksAvailable;

    public GroupPoliciesView(LdapServiceClient directory, MessageSource messages, LocaleService locale) {
        this.directory = directory;
        this.messages = messages;
        this.locale = locale;

        policies.addColumn(policy -> attribute(policy, "displayName")).setHeader(message("name")).setSortable(true);
        policies.addColumn(policy -> version(policy, true)).setHeader(message("user_version")).setAutoWidth(true);
        policies.addColumn(policy -> version(policy, false)).setHeader(message("computer_version")).setAutoWidth(true);
        policies.setHeight("22rem");
        policies.asSingleSelect().addValueChangeListener(event -> showDetails(event.getValue()));

        links.addColumn(GroupPolicyLinkDto::targetDn).setHeader(message("target")).setFlexGrow(1);
        links.addColumn(GroupPolicyLinkDto::order).setHeader(message("order")).setAutoWidth(true);
        links.addColumn(link -> state(link.enabled())).setHeader(message("link_status")).setAutoWidth(true);
        links.addColumn(link -> message(link.enforced() ? "yes" : "no")).setHeader(message("enforced")).setAutoWidth(true);
        links.setHeight("16rem");
        links.setVisible(false);
        status.getElement().setAttribute("role", "status");
        linkStatus.getElement().setAttribute("role", "status");

        manage = new Button(message("manage_link"), event -> {
            EntryDto policy = policies.asSingleSelect().getValue();
            if (policy != null) openManageLink(policy, links.asSingleSelect().getValue());
        });
        manage.setEnabled(false);
        rename = new Button(message("rename"), event -> {
            EntryDto policy = policies.asSingleSelect().getValue();
            if (policy != null) openRename(policy);
        });
        rename.setEnabled(false);
        sections = new Button(message("sections"), event -> {
            EntryDto policy = policies.asSingleSelect().getValue();
            if (policy != null) openSections(policy);
        });
        sections.setEnabled(false);
        sysvol = new Button(message("sysvol"), event -> {
            EntryDto policy = policies.asSingleSelect().getValue();
            if (policy != null) inspectSysvol(policy);
        });
        sysvol.setEnabled(false);
        add(new HorizontalLayout(new Button(message("refresh"), event -> refresh()),
                new Button(message("inheritance"), event -> openInheritance()), manage, rename, sections, sysvol), status, policies,
                details, new H3(message("direct_links")), linkStatus, links);
        addAttachListener(event -> refresh());
    }

    private void refresh() {
        policies.deselectAll();
        policies.setItems();
        policyEntries = List.of();
        linkStatus.setText("");
        directLinks = List.of();
        linksAvailable = false;
        try {
            var result = directory.getGroupPolicies();
            policyEntries = result;
            policies.setItems(result);
            status.setText(result.isEmpty() ? message("empty") : "");
        } catch (RestClientException exception) {
            status.setText(message("error"));
            return;
        }
        try {
            directLinks = directory.getGroupPolicyLinks();
            linksAvailable = true;
        } catch (RestClientException exception) {
            linkStatus.setText(message("links_error"));
        }
    }

    private void inspectSysvol(EntryDto policy) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(message("sysvol") + " · " + attribute(policy, "displayName"));
        try {
            var result = directory.inspectGroupPolicySysvol(policy.getDn());
            dialog.add(new Span(message("sysvol_" + result.status().name().toLowerCase(java.util.Locale.ROOT))));
            if (result.templateVersion() != null && result.directoryVersion() != null) {
                dialog.add(new Span(message("sysvol_versions", result.directoryVersion().toString(),
                        result.templateVersion().toString())));
            }
        } catch (RestClientException exception) {
            dialog.add(new Span(message("sysvol_unreadable")));
        }
        dialog.getFooter().add(new Button(message("close"), event -> dialog.close()));
        dialog.open();
    }

    private void openSections(EntryDto policy) {
        int original;
        try {
            original = Integer.parseInt(attribute(policy, "flags"));
        } catch (NumberFormatException exception) {
            status.setText(message("options_error"));
            return;
        }

        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(message("sections") + " · " + attribute(policy, "displayName"));
        Checkbox user = new Checkbox(message("user_enabled"), (original & 1) == 0);
        Checkbox computer = new Checkbox(message("computer_enabled"), (original & 2) == 0);
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        dialog.add(new VerticalLayout(user, computer, result));
        dialog.getFooter().add(new Button(message("close"), event -> dialog.close()),
                new Button(message("save"), event -> {
                    var options = new GroupPolicyOptionsDto.Sections(original, user.getValue(), computer.getValue());
                    if (saveOptions(result, () -> directory.changeGroupPolicySections(policy.getDn(), options))) {
                        dialog.close();
                        reloadSelection(policy);
                    }
                }));
        dialog.open();
    }

    private boolean saveOptions(Span result, Runnable operation) {
        try {
            operation.run();
            return true;
        } catch (HttpClientErrorException.Conflict exception) {
            result.setText(message("link_conflict"));
        } catch (HttpClientErrorException.Forbidden exception) {
            result.setText(message("options_denied"));
        } catch (RestClientException exception) {
            result.setText(message("options_error"));
        }
        return false;
    }

    private void openRename(EntryDto policy) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(message("rename"));
        TextField name = new TextField(message("name"));
        name.setValue(attribute(policy, "displayName"));
        name.setMaxLength(255);
        name.setRequired(true);
        name.setWidthFull();
        Span result = new Span();
        result.getElement().setAttribute("role", "status");
        dialog.add(name, result);
        dialog.getFooter().add(new Button(message("close"), event -> dialog.close()),
                new Button(message("save"), event -> {
                    if (name.getValue().isBlank()) {
                        name.setInvalid(true);
                        return;
                    }
                    try {
                        directory.renameGroupPolicy(policy.getDn(), Map.of("displayName", name.getValue().strip()));
                    } catch (HttpClientErrorException.Forbidden exception) {
                        result.setText(message("rename_denied"));
                        return;
                    } catch (RestClientException exception) {
                        result.setText(message("rename_error"));
                        return;
                    }
                    dialog.close();
                    reloadSelection(policy);
                }));
        dialog.open();
        name.focus();
    }

    private void openManageLink(EntryDto policy, GroupPolicyLinkDto selectedLink) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(message("manage_link") + " · " + attribute(policy, "displayName"));
        TextField target = new TextField(message("link_target_dn"));
        target.setWidthFull();
        Span messageArea = new Span();
        messageArea.getElement().setAttribute("role", "status");
        VerticalLayout editor = new VerticalLayout();
        editor.setPadding(false);
        editor.setVisible(false);
        target.addValueChangeListener(event -> editor.setVisible(false));
        Runnable load = () -> {
            editor.removeAll();
            editor.setVisible(false);
            if (target.getValue().isBlank()) {
                target.setInvalid(true);
                return;
            }
            target.setInvalid(false);
            try {
                var snapshot = directory.getGroupPolicyTarget(target.getValue().strip());
                var existing = snapshot.links().stream()
                        .filter(link -> sameDn(policy.getDn(), link.policyDn())).findFirst().orElse(null);
                int maxOrder = snapshot.links().size() + (existing == null ? 1 : 0);
                IntegerField order = new IntegerField(message("order"));
                order.setHelperText("1–" + maxOrder);
                order.setMin(1);
                order.setMax(maxOrder);
                order.setValue(existing == null ? maxOrder : existing.order());
                Checkbox enabled = new Checkbox(message("enabled"), existing == null || existing.enabled());
                Checkbox enforced = new Checkbox(message("enforced"), existing != null && existing.enforced());
                Runnable save = () -> {
                    Integer position = order.getValue();
                    if (position == null || position < 1 || position > maxOrder) {
                        order.setInvalid(true);
                        return;
                    }
                    changeLink(dialog, messageArea, snapshot, policy, false, position,
                            enabled.getValue(), enforced.getValue());
                };
                var actions = new HorizontalLayout(new Button(message("save"), event -> save.run()));
                if (existing != null) {
                    actions.add(new Button(message("unlink"), event -> {
                        ConfirmDialog confirmation = new ConfirmDialog();
                        confirmation.setHeader(message("unlink"));
                        confirmation.setText(snapshot.targetDn());
                        confirmation.setCancelable(true);
                        confirmation.setCancelText(message("close"));
                        confirmation.setConfirmText(message("unlink"));
                        confirmation.addConfirmListener(confirm -> changeLink(dialog, messageArea,
                                snapshot, policy, true, existing.order(), existing.enabled(), existing.enforced()));
                        confirmation.open();
                    }));
                }
                editor.add(order, enabled, enforced, actions);
                editor.setVisible(true);
                messageArea.setText("");
            } catch (RestClientException exception) {
                messageArea.setText(message("links_error"));
            }
        };
        dialog.add(target, new Button(message("load"), event -> load.run()), messageArea, editor);
        dialog.getFooter().add(new Button(message("close"), event -> dialog.close()));
        if (selectedLink != null) {
            target.setValue(selectedLink.targetDn());
            load.run();
        }
        dialog.open();
    }

    private void changeLink(Dialog dialog, Span status,
                            GroupPolicyTargetDto snapshot,
                            EntryDto policy, boolean remove, int order, boolean enabled, boolean enforced) {
        try {
            directory.changeGroupPolicyLink(snapshot.targetDn(), policy.getDn(), remove, order, enabled,
                    enforced, Map.of("revision", snapshot.revision()));
        } catch (HttpClientErrorException.Conflict exception) {
            status.setText(message("link_conflict"));
            return;
        } catch (HttpClientErrorException.Forbidden exception) {
            status.setText(message("link_denied"));
            return;
        } catch (RestClientException exception) {
            status.setText(message("link_save_error"));
            return;
        }
        dialog.close();
        reloadSelection(policy);
    }

    private void reloadSelection(EntryDto policy) {
        refresh();
        policyEntries.stream().filter(entry -> sameDn(entry.getDn(), policy.getDn())).findFirst()
                .ifPresent(policies::select);
    }

    private void openInheritance() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(message("inheritance"));
        dialog.setWidth("min(64rem, 95vw)");
        TextField target = new TextField(message("inheritance_target"));
        target.setWidthFull();
        Span resultStatus = new Span();
        resultStatus.getElement().setAttribute("role", "status");
        Grid<GroupPolicyLinkDto> inherited = new Grid<>();
        inherited.addColumn(link -> policyEntries.stream()
                .filter(policy -> sameDn(policy.getDn(), link.policyDn()))
                .map(policy -> attribute(policy, "displayName"))
                .findFirst().orElse(link.policyDn())).setHeader(message("name"));
        inherited.addColumn(GroupPolicyLinkDto::targetDn).setHeader(message("target"));
        inherited.addColumn(GroupPolicyLinkDto::order).setHeader(message("order")).setAutoWidth(true);
        inherited.addColumn(link -> message(link.enforced() ? "yes" : "no")).setHeader(message("enforced"));
        inherited.setHeight("18rem");
        VerticalLayout inheritanceControls = new VerticalLayout();
        inheritanceControls.setPadding(false);
        target.addValueChangeListener(event -> {
            inheritanceControls.removeAll();
            inherited.setItems();
            resultStatus.setText("");
        });
        Button load = new Button(message("load"), event -> {
            inherited.setItems();
            inheritanceControls.removeAll();
            if (target.getValue().isBlank()) {
                target.setInvalid(true);
                return;
            }
            target.setInvalid(false);
            try {
                GroupPolicyTargetDto snapshot = directory.getGroupPolicyTarget(target.getValue().strip());
                var result = directory.getGroupPolicyInheritance(snapshot.targetDn());
                inherited.setItems(result);
                if (snapshot.supportsInheritance()) {
                    int options = snapshot.inheritanceOptions() == null ? 0 : snapshot.inheritanceOptions();
                    Checkbox block = new Checkbox(message("block_inheritance"), (options & 1) != 0);
                    Span saveStatus = new Span();
                    saveStatus.getElement().setAttribute("role", "status");
                    Button save = new Button(message("save"), saveEvent -> {
                        var update = new GroupPolicyOptionsDto.Inheritance(snapshot.inheritanceOptions(), block.getValue());
                        if (saveOptions(saveStatus, () -> directory.changeGroupPolicyInheritance(snapshot.targetDn(), update))) {
                            dialog.close();
                            status.setText(message("options_saved"));
                        }
                    });
                    inheritanceControls.add(new HorizontalLayout(block, save), saveStatus);
                }
                resultStatus.setText(result.isEmpty() ? message("links_empty") : "");
            } catch (RestClientException exception) {
                resultStatus.setText(message("links_error"));
            }
        });
        dialog.add(new Span(message("inheritance_scope")), target, load, inheritanceControls, resultStatus, inherited);
        dialog.getFooter().add(new Button(message("close"), event -> dialog.close()));
        dialog.open();
        target.focus();
    }

    private void showDetails(EntryDto policy) {
        manage.setEnabled(policy != null);
        rename.setEnabled(policy != null);
        sysvol.setEnabled(policy != null);
        sections.setEnabled(policy != null && !attribute(policy, "flags").isBlank());
        details.setText("");
        links.setVisible(policy != null && linksAvailable);
        links.setItems();
        if (policy == null) {
            linkStatus.setText("");
            return;
        }

        details.setText(message("details", state(policy, 1), state(policy, 2), policy.getDn()));
        if (!linksAvailable) {
            linkStatus.setText(message("links_error"));
            return;
        }
        var selected = directLinks.stream().filter(link -> sameDn(policy.getDn(), link.policyDn())).toList();
        links.setItems(selected);
        linkStatus.setText(selected.isEmpty() ? message("links_empty") : "");
    }

    private static boolean sameDn(String first, String second) {
        try {
            return new LdapName(first).equals(new LdapName(second));
        } catch (InvalidNameException exception) {
            return first.equalsIgnoreCase(second);
        }
    }

    private static String version(EntryDto policy, boolean user) {
        try {
            int value = (int) Long.parseLong(attribute(policy, "versionNumber"));
            return Integer.toString(user ? value >>> 16 : value & 0xffff);
        } catch (NumberFormatException exception) {
            return "";
        }
    }

    private String state(EntryDto policy, int bit) {
        try {
            return state((Integer.parseInt(attribute(policy, "flags")) & bit) == 0);
        } catch (NumberFormatException exception) {
            return message("unknown");
        }
    }

    private String state(boolean enabled) {
        return message(enabled ? "enabled" : "disabled");
    }

    private static String attribute(EntryDto policy, String name) {
        return policy.getAttributes().entrySet().stream()
                .filter(entry -> entry.getKey().equalsIgnoreCase(name))
                .map(entry -> String.valueOf(entry.getValue())).findFirst().orElse("");
    }

    private String message(String key, Object... args) {
        return messages.getMessage("group_policies." + key, args, locale.getCurrentLocale());
    }

    @Override
    public String getPageTitle() {
        return message("title");
    }
}
