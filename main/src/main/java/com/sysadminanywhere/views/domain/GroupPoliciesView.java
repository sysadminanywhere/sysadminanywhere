package com.sysadminanywhere.views.domain;

import com.sysadminanywhere.common.directory.dto.GroupPolicySecuritySettingsDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.LoopbackMode;
import com.sysadminanywhere.common.directory.dto.GroupPolicyInheritanceReport.PolicySource;
import com.vaadin.flow.component.combobox.ComboBox;

import com.sysadminanywhere.client.directory.LdapServiceClient;
import com.sysadminanywhere.common.directory.dto.EntryDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyLinkDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyOptionsDto;
import com.sysadminanywhere.common.directory.dto.GroupPolicyTargetDto;
import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.service.ReportQueryService;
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
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.context.MessageSource;
import org.springframework.web.client.RestClientException;

import javax.naming.InvalidNameException;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import javax.naming.ldap.LdapName;
import java.util.List;

@Route("domain/group-policies")
@RolesAllowed("ADMIN")
public class GroupPoliciesView extends VerticalLayout implements HasDynamicTitle {
    private final LdapServiceClient directory;
    private final MessageSource messages;
    private final LocaleService locale;
    private final ReportQueryService reports;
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

    public GroupPoliciesView(LdapServiceClient directory, MessageSource messages, LocaleService locale,
                             ReportQueryService reports) {
        this.directory = directory;
        this.messages = messages;
        this.locale = locale;
        this.reports = reports;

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
        dialog.setWidth("min(50rem, 95vw)");
        dialog.setHeaderTitle(message("sysvol") + " · " + attribute(policy, "displayName"));
        try {
            var result = directory.inspectGroupPolicySysvol(policy.getDn());
            dialog.add(new Span(message("sysvol_" + result.status().name().toLowerCase(java.util.Locale.ROOT))));
            if (result.templateVersion() != null && result.directoryVersion() != null) {
                dialog.add(new Span(message("sysvol_versions", result.directoryVersion().toString(),
                        result.templateVersion().toString())));
            }
            if (result.securitySettings() != null) showSysvolSecuritySettings(dialog, result.securitySettings());
        } catch (RestClientException exception) {
            dialog.add(new Span(message("sysvol_unreadable")));
        }
        dialog.getFooter().add(new Button(message("close"), event -> dialog.close()));
        dialog.open();
    }

    private void showSysvolSecuritySettings(Dialog dialog, GroupPolicySecuritySettingsDto security) {
        dialog.add(new com.vaadin.flow.component.html.H4(message("sysvol_security")));
        if (security.status() != GroupPolicySecuritySettingsDto.Status.AVAILABLE) {
            dialog.add(new Span(message("sysvol_security_" + security.status().name().toLowerCase(java.util.Locale.ROOT))));
            return;
        }
        Grid<GroupPolicySecuritySettingsDto.Setting> settings = new Grid<>();
        settings.addColumn(GroupPolicySecuritySettingsDto.Setting::section).setHeader(message("sysvol_security_section"));
        settings.addColumn(GroupPolicySecuritySettingsDto.Setting::name).setHeader(message("sysvol_security_name"));
        settings.addColumn(GroupPolicySecuritySettingsDto.Setting::value).setHeader(message("sysvol_security_value"));
        settings.setItems(security.settings());
        settings.setHeight("18rem");
        dialog.add(settings);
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
        TextField site = new TextField(message("inheritance_site"));
        site.setWidthFull();
        site.setClearButtonVisible(true);
        TextField computer = new TextField(message("inheritance_computer"));
        computer.setWidthFull();
        computer.setClearButtonVisible(true);
        TextField user = new TextField(message("inheritance_user"));
        user.setWidthFull();
        user.setClearButtonVisible(true);
        ComboBox<LoopbackMode> loopback = new ComboBox<>(message("loopback_mode"));
        loopback.setItems(LoopbackMode.NORMAL, LoopbackMode.MERGE, LoopbackMode.REPLACE);
        loopback.setItemLabelGenerator(this::reportLoopbackMode);
        loopback.setPlaceholder(message("loopback_automatic"));
        loopback.setClearButtonVisible(true);
        loopback.setEnabled(false);
        Span loopbackStatus = new Span();
        loopbackStatus.getElement().setAttribute("role", "status");
        Span localStatus = new Span(message("report_local_observed"));
        localStatus.setVisible(false);
        Span resultStatus = new Span();
        resultStatus.getElement().setAttribute("role", "status");
        Grid<GroupPolicyInheritanceReport.Row> inherited = new Grid<>();
        inherited.addColumn(this::reportPolicyName).setHeader(message("name")).setResizable(true);
        var source = inherited.addColumn(row -> reportPolicySource(row.source()))
                .setHeader(message("report_policy_source")).setWidth("9rem").setFlexGrow(0);
        source.setVisible(false);
        var applicability = inherited.addColumn(row -> reportApplicability(row.applicability()))
                .setHeader(message("report_applicability")).setWidth("11rem").setFlexGrow(0);
        applicability.setVisible(false);
        var localApplications = inherited.addColumn(GroupPolicyInheritanceReport.Row::localUserApplications)
                .setHeader(message("report_local_user_applications")).setWidth("9rem").setFlexGrow(0);
        localApplications.setVisible(false);
        var effective = inherited.addColumn(row -> reportEffectiveApply(row.effectiveApply()))
                .setHeader(message("report_effective_apply")).setWidth("11rem").setFlexGrow(0);
        effective.setVisible(false);
        var computerApplicability = inherited.addColumn(row -> reportApplicability(row.computerApplicability()))
                .setHeader(message("report_computer_applicability")).setWidth("11rem").setFlexGrow(0);
        computerApplicability.setVisible(false);
        var computerEffective = inherited.addColumn(row -> reportEffectiveApply(row.computerEffectiveApply()))
                .setHeader(message("report_computer_effective_apply")).setWidth("11rem").setFlexGrow(0);
        computerEffective.setVisible(false);
        inherited.addColumn(row -> row.link() == null ? "" : row.link().targetDn()).setHeader(message("target"));
        inherited.addColumn(row -> row.link() == null ? null : row.link().order()).setHeader(message("order")).setAutoWidth(true);
        inherited.addColumn(row -> row.link() == null ? "" : reportSection(row.link().enforced())).setHeader(message("enforced"));
        inherited.addColumn(row -> row.userEnabled() == null && row.link() == null ? "" : reportSection(row.userEnabled())).setHeader(message("report_user_section"));
        inherited.addColumn(row -> reportSection(row.computerEnabled())).setHeader(message("report_computer_section"));
        inherited.addColumn(row -> row.link() == null ? "" : reportWmiFilter(row.wmiFilter())).setHeader(message("report_wmi")).setResizable(true);
        inherited.addColumn(row -> row.link() == null ? "" : reportApplyPermissions(row.applyPermissions()))
                .setHeader(message("report_apply_permissions")).setResizable(true);
        inherited.setHeight("18rem");
        VerticalLayout inheritanceControls = new VerticalLayout();
        inheritanceControls.setPadding(false);
        Runnable clearReport = () -> {
            inheritanceControls.removeAll();
            inherited.setItems();
            resultStatus.setText("");
            loopbackStatus.setText("");
            source.setVisible(false);
            localStatus.setVisible(false);
        };
        target.addValueChangeListener(event -> clearReport.run());
        site.addValueChangeListener(event -> clearReport.run());
        loopback.addValueChangeListener(event -> clearReport.run());
        Runnable updateLoopback = () -> {
            loopback.setEnabled(!computer.getValue().isBlank() && !user.getValue().isBlank());
            clearReport.run();
        };
        computer.addValueChangeListener(event -> updateLoopback.run());
        user.addValueChangeListener(event -> updateLoopback.run());
        Button load = new Button(message("load"), event -> {
            clearReport.run();
            if (target.getValue().isBlank()) {
                target.setInvalid(true);
                return;
            }
            target.setInvalid(false);
            try {
                GroupPolicyTargetDto snapshot = directory.getGroupPolicyTarget(target.getValue().strip());
                String siteDn = site.getValue().strip();
                var report = directory.getGroupPolicyInheritanceReport(snapshot.targetDn(),
                        siteDn.isEmpty() ? null : siteDn,
                        computer.isEmpty() ? null : computer.getValue().strip(),
                        user.isEmpty() ? null : user.getValue().strip(),
                        loopback.isEnabled() ? loopback.getValue() : null);
                source.setVisible(report.computerHost() != null);
                localStatus.setVisible(report.computerHost() != null);
                if (report.loopbackMode() != null) {
                    loopbackStatus.setText(message("loopback_result", reportLoopbackMode(report.loopbackMode())));
                }
                effective.setVisible(report.userDn() != null);
                applicability.setVisible(report.userDn() != null && report.computerHost() != null);
                localApplications.setVisible(report.userDn() != null && report.computerHost() != null);
                computerApplicability.setVisible(report.computerHost() != null);
                computerEffective.setVisible(report.computerHost() != null);
                inherited.setItems(report.rows());
                if (!report.rows().isEmpty()) inheritanceControls.add(inheritanceDownload(report));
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
                resultStatus.setText(report.rows().isEmpty() ? message("links_empty") : "");
            } catch (RestClientException exception) {
                resultStatus.setText(message("links_error"));
            }
        });
        dialog.add(new Span(message("inheritance_scope")), target, site, computer, user, new HorizontalLayout(loopback, load), loopbackStatus, localStatus, inheritanceControls, resultStatus, inherited);
        dialog.getFooter().add(new Button(message("close"), event -> dialog.close()));
        dialog.open();
        target.focus();
    }

    private Anchor inheritanceDownload(GroupPolicyInheritanceReport report) {
        var columns = List.of(message("inheritance_target"), message("report_site_dn"), message("name"), message("report_policy_dn"),
                message("target"), message("order"), message("enforced"), message("report_user_section"),
                message("report_computer_section"), message("user_version"), message("computer_version"), message("report_wmi"),
                message("report_apply_permissions"), message("inheritance_user"), message("report_effective_apply"),
                message("inheritance_computer"), message("report_applicability"),
                message("report_computer_effective_apply"), message("report_computer_applicability"),
                message("loopback_mode"), message("report_policy_source"), message("report_local_user_applications"));
        return new Anchor(DownloadHandler.fromInputStream(event -> {
            var rows = report.rows().stream().map(row -> {
                var link = row.link();
                return List.of(report.targetDn(),
                    java.util.Objects.toString(report.siteDn(), ""), reportPolicyName(row),
                    link == null ? "" : link.policyDn(), link == null ? "" : link.targetDn(),
                    link == null ? "" : Integer.toString(link.order()),
                    link == null ? "" : reportSection(link.enforced()),
                    row.userEnabled() == null && link == null ? "" : reportSection(row.userEnabled()), reportSection(row.computerEnabled()),
                    java.util.Objects.toString(row.userVersion(), ""), java.util.Objects.toString(row.computerVersion(), ""),
                    link == null ? "" : reportWmiFilter(row.wmiFilter()),
                    link == null ? "" : reportApplyPermissions(row.applyPermissions()),
                    java.util.Objects.toString(report.userDn(), ""), reportEffectiveApply(row.effectiveApply()),
                    java.util.Objects.toString(report.computerHost(), ""), reportApplicability(row.applicability()),
                    reportEffectiveApply(row.computerEffectiveApply()), reportApplicability(row.computerApplicability()),
                    reportLoopbackMode(report.loopbackMode()), reportPolicySource(row.source()),
                    java.util.Objects.toString(row.localUserApplications(), ""));
            }).toList();
            byte[] csv = reports.csv(columns, rows).getBytes(StandardCharsets.UTF_8);
            return new DownloadResponse(new ByteArrayInputStream(csv), "gpo-inheritance.csv", "text/csv; charset=UTF-8", csv.length);
        }), messages.getMessage("report_parameters.csv", null, locale.getCurrentLocale()));
    }

    private String reportPolicyName(GroupPolicyInheritanceReport.Row row) {
        if (row.source() == PolicySource.LOCAL) return message("report_local_policy");
        return row.displayName() == null || row.displayName().isBlank() ? row.link().policyDn() : row.displayName();
    }

    private String reportSection(Boolean enabled) {
        return message(enabled == null ? "report_unknown" : enabled ? "yes" : "no");
    }

    private String reportWmiFilter(GroupPolicyInheritanceReport.WmiFilter filter) {
        if (filter == null) return message("report_unknown");
        String label = message("report_wmi_" + filter.status().name().toLowerCase(java.util.Locale.ROOT));
        if (filter.id() == null) return label;
        String reference = filter.displayName() == null || filter.displayName().isBlank()
                ? filter.domain() + " / " + filter.id() : filter.displayName();
        return reference + " · " + label;
    }

    private String reportLoopbackMode(LoopbackMode mode) {
        return mode == null ? "" : message("loopback_" + mode.name().toLowerCase(java.util.Locale.ROOT));
    }

    private String reportPolicySource(PolicySource source) {
        return source == null ? "" : message("report_source_" + source.name().toLowerCase(java.util.Locale.ROOT));
    }

    private String reportApplicability(GroupPolicyInheritanceReport.Applicability applicability) {
        return applicability == null ? "" : message("report_applicability_" + applicability.name().toLowerCase(java.util.Locale.ROOT));
    }

    private String reportEffectiveApply(GroupPolicyInheritanceReport.EffectiveApply access) {
        return access == null ? "" : message("report_effective_apply_" + access.name().toLowerCase(java.util.Locale.ROOT));
    }

    private String reportApplyPermissions(GroupPolicyInheritanceReport.ApplyPermissions permissions) {
        if (permissions == null) return message("report_unknown");
        String rules = permissions.rules().stream().map(rule -> message(
                rule.allowed() ? "report_apply_allow" : "report_apply_deny", rule.sid())
                + (rule.inherited() ? " " + message("report_apply_inherited") : ""))
                .collect(java.util.stream.Collectors.joining("; "));
        if (permissions.status() == GroupPolicyInheritanceReport.ApplyPermissions.Status.AVAILABLE && !rules.isEmpty()) {
            return rules;
        }
        String status = message("report_apply_" + permissions.status().name().toLowerCase(java.util.Locale.ROOT));
        return rules.isEmpty() ? status : status + " · " + rules;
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
