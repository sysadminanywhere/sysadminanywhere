package com.sysadminanywhere.views.management;

import com.sysadminanywhere.service.DirectoryBrowseService;
import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.dto.FreeIpaGroupSettings;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import com.sysadminanywhere.common.directory.dto.OpenLdapDescriptionDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapMembershipDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapOuDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapCapabilities;
import com.sysadminanywhere.common.directory.dto.OpenLdapPasswordChangeDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapPasswordPolicyDto;
import com.sysadminanywhere.common.directory.dto.OpenLdapUserDto;
import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.security.UiAuthorization;
import com.sysadminanywhere.service.DirectoryBrowseService.LdapCatalog;
import com.sysadminanywhere.service.DirectoryWriteRecovery;
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.select.Select;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.PasswordField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.component.AbstractField;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.springframework.context.MessageSource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

final class LdapDirectoryActions extends VerticalLayout {
    private final LdapCatalog catalog;
    private final LdapCatalogClient directory;
    private final boolean freeIpa;
    private final boolean canModify;
    private final boolean groupTab;
    private final String provider;
    private final MessageSource messages;
    private final LocaleService locale;
    private final Grid<DirectorySearchResult.Entry> entries;
    private final Grid<DirectorySearchResult.Entry> members;
    private final Runnable refresh;
    private final Runnable resetSearch;
    private final Supplier<DirectorySearchResult.Entry> memberGroup;
    private final Consumer<DirectorySearchResult.Entry> reloadMembers;
    private OpenLdapCapabilities openLdapCapabilities;

    LdapDirectoryActions(LdapCatalog catalog, boolean groupTab, Grid<DirectorySearchResult.Entry> entries,
                         Grid<DirectorySearchResult.Entry> members, VerticalLayout membership, Runnable refresh,
                         Runnable resetSearch,
                         Supplier<DirectorySearchResult.Entry> memberGroup,
                         Consumer<DirectorySearchResult.Entry> reloadMembers, AuthenticatedUser user,
                         MessageSource messages, LocaleService locale) {
        this.catalog = catalog;
        this.directory = catalog.client();
        this.provider = catalog.provider();
        this.freeIpa = provider.equals("freeipa");
        this.groupTab = groupTab;
        this.entries = entries;
        this.members = members;
        this.refresh = refresh;
        this.resetSearch = resetSearch;
        this.memberGroup = memberGroup;
        this.reloadMembers = reloadMembers;
        this.messages = messages;
        this.locale = locale;

        setPadding(false);
        var tools = new HorizontalLayout();
        var actions = new HorizontalLayout();
        tools.setWrap(true);
        actions.setWrap(true);
        boolean admin = UiAuthorization.isAdmin();
        canModify = admin;
        if (admin) actions.add(DirectoryEditor.editButton(text("common.edit"), () -> {
            var entry = DirectoryList.singleSelection(entries);
            if (entry != null) edit(entry.name(), refresh);
        }));
        if (freeIpa) {
            if (admin) configureFreeIpaActions(tools, actions);
        } else {
            tools.add(new Button(text("openldap.capabilities"), event -> openCapabilities()));
            if (!groupTab) {
                tools.add(new Button(text("openldap.schema"), event -> openSchema()));
                Button browseOu = new Button(text("openldap.browse_ou"), event -> {
                    if (openLdapCapabilities != null && openLdapCapabilities.organizationalUnitBaseDn() != null) {
                        openOrganizationalUnits(openLdapCapabilities.organizationalUnitBaseDn());
                    }
                });
                browseOu.setVisible(false);
                addAttachListener(event -> configureOpenLdapOuButton(browseOu));
                tools.add(browseOu, new Button(text("openldap.password_change"), event ->
                        openOpenLdapPasswordDialog(null, user::logout)));
            }
            if (admin) configureOpenLdapActions(actions);
            if (admin && !groupTab) {
                actions.add(new Button(text("openldap.password_policy"), event ->
                        withSelectedName(this::openOpenLdapPasswordPolicy)));
            }
        }
        if (tools.getComponentCount() != 0) add(tools);
        if (actions.getComponentCount() != 0) {
            actions.setVisible(false);
            entries.addSelectionListener(event -> actions.setVisible(DirectoryList.singleSelection(entries) != null));
            add(actions);
        }
        if (groupTab) configureMembership(membership, admin);
    }

    void create() {
        if (!canModify || !UiAuthorization.isAdmin()) return;
        if (freeIpa) createFreeIpaEntry();
        else if (groupTab) createOpenLdapGroup();
        else createOpenLdapUser();
    }

    private void configureFreeIpaActions(HorizontalLayout tools, HorizontalLayout actions) {
        if (!groupTab) {
            tools.add(new Button(text("freeipa.restore_user"), event -> restoreFreeIpaUser()),
                    new Button(text("freeipa.policies"), event -> new FreeIpaPasswordPoliciesDialog(directory, this::text).open()),
                    new Button(text("freeipa.hbac"), event -> new FreeIpaHbacDialog(directory, this::text).open()),
                    new Button(text("freeipa.sudo"), event -> new FreeIpaSudoDialog(directory, this::text).open()));
        }
        actions.add(new Button(text("freeipa.delete"), event -> deleteEntry()));
        if (groupTab) return;

        Button enable = new Button(text("freeipa.enable"), event -> changeAccount(false));
        Button disable = new Button(text("freeipa.disable"), event -> changeAccount(true));
        entries.addSelectionListener(event -> {
            var account = DirectoryList.singleSelection(entries);
            Boolean disabled = account == null ? null : account.disabled();
            enable.setVisible(!Boolean.FALSE.equals(disabled));
            disable.setVisible(!Boolean.TRUE.equals(disabled));
        });
        actions.add(enable, disable, new Button(text("freeipa.password"), event -> resetPassword()),
                new Button(text("freeipa.preserve_user"), event -> {
                    var account = DirectoryList.singleSelection(entries);
                    if (account == null) return;
                    confirm("freeipa.preserve_user", text("freeipa.confirm_preserve_user", account.name()),
                            () -> update(() -> directory.preserveFreeIpaUser(account.name()), refresh));
                }));
    }

    private void withSelectedName(Consumer<String> action) {
        var entry = DirectoryList.singleSelection(entries);
        if (entry != null) action.accept(entry.name());
    }

    private void moveOpenLdapEntry(String name) {
        String source;
        try {
            source = directory.openLdapCard(name, groupTab).getOrDefault("dn", List.of("")).getFirst();
        } catch (RestClientException failure) {
            Notification.show(text("openldap.read_error"));
            return;
        }
        if (source.isBlank()) {
            Notification.show(text("openldap.read_error"));
            return;
        }
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.move_entry"));
        dialog.setWidth("38rem");
        TextField parent = requiredText("openldap.move_target", 4096);
        parent.setWidthFull();
        Span error = new Span();
        error.getElement().setAttribute("role", "alert");
        dialog.add(new VerticalLayout(new Span(source), parent, new Span(text("openldap.move_hint")), error));
        Button save = new Button(text("openldap.move_entry"), event -> {
            parent.setInvalid(parent.getValue().isBlank());
            if (parent.isInvalid()) return;
            var move = new OpenLdapOuDto.Move(source, parent.getValue().strip());
            update(() -> {
                if (groupTab) directory.moveOpenLdapGroup(name, move);
                else directory.moveOpenLdapUser(name, move);
            }, () -> {
                dialog.close();
                refresh.run();
            }, "openldap.move_conflict", error::setText);
        });
        dialog.getFooter().add(new Button(text("common.cancel"), event -> dialog.close()), save);
        dialog.open();
        parent.focus();
    }

    private void configureOpenLdapActions(HorizontalLayout actions) {
        Button move = new Button(text("openldap.move_entry"), event -> withSelectedName(this::moveOpenLdapEntry));
        move.setVisible(false);
        addAttachListener(event -> {
            if (groupTab) configureOpenLdapOuButton(move);
            move.setVisible(openLdapCapabilities != null && (groupTab
                    ? openLdapCapabilities.moveGroups() : openLdapCapabilities.moveUsers()));
        });
        actions.add(move);
        if (groupTab) {
            actions.add(new Button(text("openldap.rename_group"), event ->
                    withSelectedName(this::renameOpenLdapGroup)),
                    new Button(text("openldap.delete_group"), event -> {
                        var group = DirectoryList.singleSelection(entries);
                        if (group == null) return;
                        confirm("openldap.delete_group", text("openldap.delete_group_confirm", group.name()),
                                () -> update(() -> directory.deleteOpenLdapGroup(group.name()), refresh,
                                        "openldap.group_change_conflict", Notification::show));
                    }));
            return;
        }
        actions.add(new Button(text("openldap.rename_user"), event ->
                        withSelectedName(this::renameOpenLdapUser)),
                new Button(text("openldap.password_reset"), event ->
                        withSelectedName(name -> openOpenLdapPasswordDialog(name, () -> {}))),
                new Button(text("openldap.delete_user"), event -> {
                    var user = DirectoryList.singleSelection(entries);
                    if (user == null) return;
                    confirm("openldap.delete_user", text("openldap.delete_user_confirm", user.name()),
                            () -> update(() -> directory.deleteOpenLdapUser(user.name()), refresh));
                }));
    }

    private void configureMembership(VerticalLayout membership, boolean admin) {
        if (!freeIpa) membership.add(new Button(text("openldap.effective_members"), event -> openEffectiveMembers()));
        if (admin) {
            Button remove = new Button(text("freeipa.remove_member"), event -> removeMember());
            remove.setVisible(false);
            members.asSingleSelect().addValueChangeListener(event -> remove.setVisible(event.getValue() != null));
            membership.add(new HorizontalLayout(new Button(text("freeipa.add_member"), event -> addMember()), remove));
        }
    }

    private void configureOpenLdapOuButton(Button button) {
        try {
            openLdapCapabilities = directory.openLdapCapabilities();
            button.setVisible(openLdapCapabilities != null && openLdapCapabilities.organizationalUnitBaseDn() != null);
        } catch (RestClientException exception) {
            openLdapCapabilities = null;
            button.setVisible(false);
            Notification.show(text("openldap.read_error"));
        }
    }

    private void openOrganizationalUnits(String baseDn) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.browse_ou"));
        dialog.setWidth("min(55rem, 95vw)");

        var parents = new java.util.ArrayDeque<String>();
        parents.push(baseDn);
        Span path = new Span();
        Span state = new Span();
        state.getElement().setAttribute("role", "status");
        Grid<OpenLdapOuDto.Entry> units = new Grid<>();
        units.addColumn(OpenLdapOuDto.Entry::name).setHeader(text("freeipa.name"));
        units.addColumn(OpenLdapOuDto.Entry::description).setHeader(text("freeipa.description"));
        units.setHeight("20rem");
        Button up = new Button(text("openldap.ou_up"));
        Button open = new Button(text("openldap.ou_open"));
        open.setEnabled(false);
        units.asSingleSelect().addValueChangeListener(event -> open.setEnabled(event.getValue() != null));

        Runnable load = () -> {
            units.deselectAll();
            units.setItems();
            path.setText(parents.peek());
            up.setEnabled(parents.size() > 1);
            try {
                var listing = directory.openLdapOrganizationalUnits(parents.peek());
                units.setItems(listing.entries());
                state.setText(listing.limitReached() ? text("freeipa.limit")
                        : listing.entries().isEmpty() ? text("freeipa.no_results") : "");
            } catch (RestClientException exception) {
                state.setText(text("openldap.read_error"));
            }
        };
        open.addClickListener(event -> {
            var selected = units.asSingleSelect().getValue();
            if (selected == null) return;
            parents.push(selected.dn());
            load.run();
        });
        up.addClickListener(event -> {
            if (parents.size() <= 1) return;
            parents.pop();
            load.run();
        });

        var actions = new HorizontalLayout(up, open);
        actions.setWrap(true);
        actions.setWidthFull();
        path.getStyle().set("overflow-wrap", "anywhere");
        if (openLdapCapabilities != null && openLdapCapabilities.manageOrganizationalUnits()) {
            actions.add(new Button(text("openldap.create_ou"), event -> createOpenLdapOu(parents.peek(), load)));
            Button editOu = new Button(text("openldap.edit_description"), event -> {
                var unit = units.asSingleSelect().getValue();
                if (unit == null) return;
                editOpenLdapDescription(unit.description(), description -> directory.updateOpenLdapOuDescription(
                        unit.dn(), description), load);
            });
            editOu.setEnabled(false);
            units.asSingleSelect().addValueChangeListener(event -> editOu.setEnabled(event.getValue() != null));
            actions.add(editOu);
            Button move = new Button(text("openldap.move_ou"), event -> {
                var unit = units.asSingleSelect().getValue();
                if (unit != null) relocateOpenLdapOu(unit, parents.peek(), load);
            });
            move.setEnabled(false);
            units.asSingleSelect().addValueChangeListener(event -> move.setEnabled(event.getValue() != null));
            actions.add(move);
            Button delete = new Button(text("openldap.delete_ou"), event -> {
                var unit = units.asSingleSelect().getValue();
                if (unit == null) return;
                confirm("openldap.delete_ou", text("openldap.confirm_delete_ou", unit.dn()),
                        () -> update(() -> directory.deleteOpenLdapOu(unit.dn()), load, "openldap.delete_ou_conflict", state::setText));
            });
            delete.setEnabled(false);
            units.asSingleSelect().addValueChangeListener(event -> delete.setEnabled(event.getValue() != null));
            actions.add(delete);
        }
        dialog.add(path, actions, state, units);
        dialog.getFooter().add(new Button(text("openldap.schema_close"), event -> dialog.close()));
        load.run();
        dialog.open();
    }

    private void editOpenLdapDescription(String current, Consumer<OpenLdapDescriptionDto> save, Runnable refresh) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.edit_description"));
        TextField description = new TextField(text("freeipa.description"));
        description.setValue(current == null ? "" : current);
        description.setMaxLength(1024);
        description.setWidthFull();
        dialog.add(description);
        Button submit = new Button(text("freeipa.save"), event ->
                update(() -> save.accept(new OpenLdapDescriptionDto(description.getValue())), () -> {
                    dialog.close();
                    refresh.run();
                }));
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()), submit);
        dialog.open();
    }

    private void relocateOpenLdapOu(OpenLdapOuDto.Entry unit, String parentDn, Runnable refresh) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.move_ou"));
        TextField name = requiredText("freeipa.name", 255);
        name.setValue(unit.name());
        TextField parent = new TextField(text("openldap.ou_parent"));
        parent.setValue(parentDn);
        parent.setMaxLength(4096);
        parent.setWidthFull();
        dialog.setWidth("36rem");
        dialog.add(new VerticalLayout(name, parent));
        Button save = new Button(text("freeipa.save"), event -> {
            name.setInvalid(name.getValue().isBlank());
            if (name.isInvalid()) return;
            update(() -> directory.relocateOpenLdapOu(unit.dn(), new OpenLdapOuDto.Relocation(
                    name.getValue(), parent.getValue())), () -> {
                dialog.close();
                refresh.run();
            });
        });
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()), save);
        dialog.open();
    }

    private void createOpenLdapOu(String baseDn, Runnable refresh) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.create_ou"));
        TextField name = requiredText("freeipa.name", 255);
        TextField parent = new TextField(text("openldap.ou_parent"));
        parent.setValue(baseDn);
        parent.setWidthFull();
        parent.setMaxLength(4096);
        TextField description = new TextField(text("freeipa.description"));
        description.setMaxLength(1024);
        var fields = new VerticalLayout(name, parent, description);
        dialog.setWidth("36rem");
        dialog.add(fields);
        Button save = new Button(text("freeipa.create"), event -> {
            name.setInvalid(name.getValue().isBlank());
            if (name.isInvalid()) return;
            var unit = new OpenLdapOuDto(name.getValue(), parent.getValue(),
                    description.getValue().isBlank() ? null : description.getValue());
            update(() -> directory.createOpenLdapOu(unit), () -> {
                dialog.close();
                refresh.run();
            });
        });
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()), save);
        dialog.open();
    }

    void openOpenLdapPasswordPolicy(String login) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.password_policy") + " · " + login);
        dialog.setWidth("min(42rem, 95vw)");
        try {
            var policy = directory.openLdapUserPasswordPolicy(login);
            if (policy.dn() != null) dialog.add(new Span(policy.dn()));
            if (policy.accountLockedTime() != null) {
                String time = policy.accountLockedTime();
                boolean administrative = "000001010000Z".equals(time) || "00000101000000Z".equals(time);
                dialog.add(new Span(administrative ? text("openldap.account_locked_by_operator")
                        : text("openldap.account_lock_time", time)));
            }
            switch (policy.status()) {
                case NO_VISIBLE_ASSIGNMENT -> dialog.add(new Span(text("openldap.policy_no_assignment")));
                case UNAVAILABLE -> dialog.add(new Span(text("openldap.policy_unavailable")));
                case VISIBLE -> {
                    if (policy.settings().isEmpty()) {
                        dialog.add(new Span(text("openldap.policy_unavailable")));
                    } else {
                        Grid<Map.Entry<String, String>> settings = new Grid<>();
                        settings.addColumn(Map.Entry::getKey).setHeader(text("openldap.policy_attribute"));
                        settings.addColumn(Map.Entry::getValue).setHeader(text("openldap.policy_value"));
                        settings.setItems(policy.settings().entrySet());
                        settings.setHeight("20rem");
                        dialog.add(settings);
                    }
                }
            }
            if (canModify && openLdapCapabilities != null && openLdapCapabilities.managePasswordPolicies()) {
                addOpenLdapPolicyActions(dialog, login, policy);
            }
        } catch (RestClientException exception) {
            dialog.add(new Span(text("openldap.read_error")));
        }
        dialog.getFooter().add(new Button(text("openldap.schema_close"), event -> dialog.close()));
        dialog.open();
    }

    private void addOpenLdapPolicyActions(Dialog dialog, String login, OpenLdapPasswordPolicyDto current) {
        String assignedDn = current.dn();
        OpenLdapPasswordPolicyDto.Listing listing;
        try {
            listing = directory.openLdapPasswordPolicies();
        } catch (HttpClientErrorException.NotFound exception) {
            return;
        }
        Select<OpenLdapPasswordPolicyDto.Choice> policies = new Select<>();
        policies.setLabel(text("openldap.policy_choose"));
        policies.setItems(listing.policies());
        policies.setItemLabelGenerator(policy -> policy.name().isBlank() ? policy.dn() : policy.name());
        listing.policies().stream().filter(policy -> policy.dn().equalsIgnoreCase(assignedDn))
                .findFirst().ifPresent(policies::setValue);
        Button assign = new Button(text("openldap.policy_assign"), event -> {
            var policy = policies.getValue();
            if (policy != null) {
                update(() -> directory.assignOpenLdapPasswordPolicy(login,
                        new OpenLdapPasswordPolicyDto.Assignment(policy.dn(), false)), () -> {
                    dialog.close();
                    openOpenLdapPasswordPolicy(login);
                });
            }
        });
        assign.setEnabled(policies.getValue() != null);
        policies.addValueChangeListener(event -> assign.setEnabled(event.getValue() != null));
        var actions = new HorizontalLayout(policies, assign);
        actions.setAlignItems(Alignment.END);
        if (assignedDn != null) {
            actions.add(new Button(text("openldap.policy_clear"), event ->
                    confirm("openldap.policy_clear", text("openldap.policy_confirm_clear"), () ->
                            update(() -> directory.assignOpenLdapPasswordPolicy(login,
                                    new OpenLdapPasswordPolicyDto.Assignment(null, true)), () -> {
                                dialog.close();
                                openOpenLdapPasswordPolicy(login);
                            }))));
        }
        if (listing.limitReached()) dialog.add(new Span(text("freeipa.limit")));
        dialog.add(actions);
        dialog.add(new HorizontalLayout(
                openLdapAccountAction(dialog, login, OpenLdapPasswordPolicyDto.AccountAction.LOCK, "openldap.account_lock"),
                openLdapAccountAction(dialog, login, OpenLdapPasswordPolicyDto.AccountAction.UNLOCK, "openldap.account_unlock")));
    }

    private Button openLdapAccountAction(Dialog dialog, String login, OpenLdapPasswordPolicyDto.AccountAction action, String label) {
        return new Button(text(label), event -> confirm(label, text(label + "_confirm", login), () ->
                update(() -> directory.changeOpenLdapAccountLock(login, action), () -> {
                    dialog.close();
                    openOpenLdapPasswordPolicy(login);
                })));
    }

    private void openOpenLdapPasswordDialog(String resetLogin, Runnable afterChange) {
        boolean self = resetLogin == null;
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(self ? text("openldap.password_change") : text("openldap.password_reset_for", resetLogin));
        PasswordField current = new PasswordField(text("openldap.password_current"));
        PasswordField replacement = new PasswordField(text("openldap.password_new"));
        PasswordField confirmation = new PasswordField(text("openldap.password_confirm"));
        for (PasswordField field : java.util.List.of(current, replacement, confirmation)) {
            field.setMaxLength(1024);
            field.setRequired(true);
            field.setWidthFull();
        }
        confirmation.setErrorMessage(text("openldap.password_mismatch"));
        Span status = new Span();
        status.getElement().setAttribute("role", "status");
        var fields = new VerticalLayout();
        if (self) fields.add(current);
        fields.add(replacement, confirmation, status);
        dialog.add(fields);
        dialog.setWidth("30rem");

        Button save = new Button(text("freeipa.save"), event -> {
            String password = replacement.getValue();
            current.setInvalid(self && current.getValue().isBlank());
            replacement.setInvalid(password.isBlank());
            confirmation.setInvalid(!password.equals(confirmation.getValue()));
            if (current.isInvalid() || replacement.isInvalid() || confirmation.isInvalid()) return;
            update(() -> {
                if (self) directory.changeOpenLdapPassword(new OpenLdapPasswordChangeDto.Change(current.getValue(), password));
                else directory.resetOpenLdapPassword(resetLogin, new OpenLdapPasswordChangeDto.Reset(password));
            }, () -> {
                dialog.close();
                afterChange.run();
            }, "openldap.password_rejected", status::setText);
        });
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()), save);
        dialog.open();
    }

    void addManagerControls(VerticalLayout fields, String name, Map<String, List<String>> details, Runnable reload) {
        if (!groupTab || !freeIpa || !canModify) return;
        for (String key : List.of("membermanager_user", "membermanager_group")) {
            for (String value : details.getOrDefault(key, List.of())) {
                var remove = new Button(text("freeipa.remove_member_manager"), event ->
                        update(() -> directory.changeFreeIpaMemberManager(name, value,
                                key.equals("membermanager_group"), false), reload));
                fields.add(new HorizontalLayout(new Span(text("freeipa.group_detail." + key)), new Span(value), remove));
            }
        }
        var manager = new TextField(text("freeipa.member_manager_name"));
        manager.setValueChangeMode(com.vaadin.flow.data.value.ValueChangeMode.EAGER);
        var managerGroup = new Checkbox(text("freeipa.member_manager_is_group"));
        var add = new Button(text("freeipa.add_member_manager"), event ->
                update(() -> directory.changeFreeIpaMemberManager(name, manager.getValue(),
                        managerGroup.getValue(), true), reload));
        add.setEnabled(false);
        manager.addValueChangeListener(event -> add.setEnabled(!event.getValue().isBlank()));
        fields.add(manager, managerGroup, add);
    }

    private void renameOpenLdapUser(String login) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.rename_user"));
        TextField name = requiredText("openldap.user_login", 256);
        name.setValue(login);
        dialog.add(new VerticalLayout(name, new Span(text("openldap.user_rename_references"))));
        Button save = new Button(text("freeipa.save"), event -> {
            name.setInvalid(name.getValue().isBlank());
            if (name.isInvalid()) return;
            update(() -> directory.renameOpenLdapUser(login, new OpenLdapUserDto.Rename(name.getValue())), () -> {
                dialog.close();
                resetSearch.run();
            });
        });
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()), save);
        dialog.open();
    }

    private void createOpenLdapUser() {
        OpenLdapUserDto.Profile profile;
        try {
            profile = directory.openLdapUserProfile();
        } catch (RestClientException exception) {
            Notification.show(text("openldap.read_error"));
            return;
        }

        boolean posix = "posixAccount".equals(profile.objectClass());
        boolean cnLogin = "cn".equals(profile.loginAttribute());
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.create_user"));
        TextField login = requiredText("openldap.user_login", 256);
        TextField commonName = requiredText("openldap.common_name", 256);
        TextField surname = requiredText("openldap.surname", 256);
        TextField home = requiredText("openldap.home_directory", 1024);
        IntegerField uid = new IntegerField(text("openldap.uid_number"));
        IntegerField gid = new IntegerField(text("openldap.gid_number"));
        for (IntegerField number : java.util.List.of(uid, gid)) {
            number.setMin(0);
            number.setRequiredIndicatorVisible(true);
        }

        var fields = new VerticalLayout(commonName);
        if (!cnLogin) fields.addComponentAtIndex(0, login);
        if (posix) fields.add(uid, gid, home);
        else fields.add(surname);
        dialog.add(fields, new Span(text("openldap.user_no_password")));
        Button save = new Button(text("freeipa.create"), event -> {
            String name = cnLogin ? commonName.getValue() : login.getValue();
            login.setInvalid(!cnLogin && name.isBlank());
            commonName.setInvalid(commonName.getValue().isBlank());
            surname.setInvalid(!posix && surname.getValue().isBlank());
            uid.setInvalid(posix && (uid.getValue() == null || uid.getValue() < 0));
            gid.setInvalid(posix && (gid.getValue() == null || gid.getValue() < 0));
            home.setInvalid(posix && !home.getValue().startsWith("/"));
            if (login.isInvalid() || commonName.isInvalid() || surname.isInvalid()
                    || uid.isInvalid() || gid.isInvalid() || home.isInvalid()) return;
            var user = new OpenLdapUserDto(name, commonName.getValue(), posix ? null : surname.getValue(),
                    posix ? uid.getValue() : null, posix ? gid.getValue() : null, posix ? home.getValue() : null);
            updateWithReadback(() -> directory.createOpenLdapUser(user), () -> {
                dialog.close();
                resetSearch.run();
            }, () -> userReadback(name));
        });
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()), save);
        dialog.open();
    }

    private TextField requiredText(String label, int maxLength) {
        TextField field = new TextField(text(label));
        field.setMaxLength(maxLength);
        field.setRequired(true);
        return field;
    }

    private void renameOpenLdapGroup(String currentName) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.rename_group"));
        TextField name = requiredText("freeipa.name", 255);
        name.setValue(currentName);
        dialog.add(name);
        Button save = new Button(text("freeipa.save"), event -> {
            name.setInvalid(name.getValue().isBlank());
            if (name.isInvalid()) return;
            update(() -> directory.renameOpenLdapGroup(currentName, new OpenLdapGroupDto.Rename(name.getValue())), () -> {
                dialog.close();
                resetSearch.run();
            }, "openldap.group_change_conflict", Notification::show);
        });
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()), save);
        dialog.open();
    }

    private void createOpenLdapGroup() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.create_group"));
        TextField name = new TextField(text("freeipa.name"));
        name.setRequired(true);
        name.setMaxLength(255);
        Select<OpenLdapGroupDto.Type> type = new Select<>();
        type.setLabel(text("openldap.group_type"));
        type.setItems(OpenLdapGroupDto.Type.values());
        type.setItemLabelGenerator(OpenLdapGroupDto.Type::objectClass);
        type.setValue(OpenLdapGroupDto.Type.NAMES);
        IntegerField gid = new IntegerField(text("openldap.gid_number"));
        gid.setMin(0);
        gid.setVisible(false);
        TextField member = new TextField(text("openldap.initial_member"));
        member.setRequired(true);
        member.setMaxLength(2048);
        type.addValueChangeListener(event -> {
            boolean posix = event.getValue() == OpenLdapGroupDto.Type.POSIX;
            gid.setVisible(posix);
            gid.setRequiredIndicatorVisible(posix);
            member.setRequired(!posix);
        });
        dialog.add(new VerticalLayout(name, type, gid, member));
        Button save = new Button(text("freeipa.create"), event -> {
            boolean posix = type.getValue() == OpenLdapGroupDto.Type.POSIX;
            name.setInvalid(name.isEmpty() || name.getValue().isBlank());
            gid.setInvalid(posix && (gid.getValue() == null || gid.getValue() < 0));
            member.setInvalid(!posix && member.getValue().isBlank());
            if (name.isInvalid() || gid.isInvalid() || member.isInvalid()) return;
            var group = new OpenLdapGroupDto(name.getValue(), type.getValue(), posix ? gid.getValue() : null,
                    member.getValue().isBlank() ? null : member.getValue());
            update(() -> directory.createOpenLdapGroup(group), () -> {
                dialog.close();
                resetSearch.run();
            });
        });
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()), save);
        dialog.open();
    }

    private void openCapabilities() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.capabilities"));
        dialog.setWidth("min(36rem, 95vw)");
        dialog.getFooter().add(new Button(text("openldap.schema_close"), event -> dialog.close()));
        try {
            var capabilities = directory.openLdapCapabilities();
            var profile = directory.openLdapUserProfile();
            var base = capabilities.organizationalUnitBaseDn();
            var details = new VerticalLayout(
                    new Span(text("openldap.capability_profile", profile.objectClass(), profile.loginAttribute())),
                    new Span(text("openldap.capability_base", base == null ? text("openldap.not_configured") : base)),
                    new Span(text("openldap.capability_ou", text(capabilities.manageOrganizationalUnits() ? "common.yes" : "common.no"))),
                    new Span(text("openldap.capability_policy", text(capabilities.managePasswordPolicies() ? "common.yes" : "common.no"))),
                    new Span(text("openldap.capability_acl")));
            details.setPadding(false);
            details.getStyle().set("overflow-wrap", "anywhere");
            dialog.add(details);
        } catch (RestClientException exception) {
            dialog.add(new Span(text("openldap.read_error")));
        }
        dialog.open();
    }

    private void openSchema() {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.schema"));
        dialog.setWidth("min(64rem, 95vw)");
        dialog.getFooter().add(new Button(text("openldap.schema_close"), event -> dialog.close()));
        try {
            var schema = directory.openLdapSchema();
            Tab classes = new Tab(text("openldap.schema_classes"));
            Tab attributes = new Tab(text("openldap.schema_attributes"));
            Tabs sections = new Tabs(classes, attributes);
            TextField filter = new TextField(text("freeipa.search"));
            filter.setClearButtonVisible(true);
            filter.setValueChangeMode(com.vaadin.flow.data.value.ValueChangeMode.EAGER);

            Grid<String> definitions = new Grid<>();
            definitions.addThemeVariants(com.vaadin.flow.component.grid.GridVariant.WRAP_CELL_CONTENT);
            definitions.addColumn(value -> value).setHeader(text("openldap.schema_definition"));
            definitions.setHeight("min(25rem, 50vh)");
            Runnable update = () -> {
                var values = sections.getSelectedTab() == classes ? schema.objectClasses() : schema.attributeTypes();
                String term = filter.getValue().strip().toLowerCase(java.util.Locale.ROOT);
                definitions.setItems(values.stream()
                        .filter(value -> value.toLowerCase(java.util.Locale.ROOT).contains(term)).toList());
            };
            sections.addSelectedChangeListener(event -> update.run());
            filter.addValueChangeListener(event -> update.run());
            dialog.add(new Span(schema.dn()), sections, filter, definitions);
            update.run();
        } catch (HttpClientErrorException.NotFound exception) {
            dialog.add(new Span(text("openldap.schema_unavailable")));
        } catch (RestClientException exception) {
            dialog.add(new Span(text("openldap.read_error")));
        }
        dialog.open();
    }

    private void openEffectiveMembers() {
        var group = memberGroup.get();
        if (group == null) return;
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.effective_members") + " · " + group.name());
        dialog.setWidth("min(55rem, 95vw)");
        try {
            var result = directory.effectiveOpenLdapMembers(group.name());
            if (result.partial()) dialog.add(new Span(text("openldap.effective_members_partial")));
            Grid<OpenLdapMembershipDto.Member> list = new Grid<>();
            list.addColumn(OpenLdapMembershipDto.Member::value).setHeader(text("openldap.member"));
            list.addColumn(member -> member.type().name()).setHeader(text("openldap.member_type"));
            list.setItems(result.members());
            list.setHeight("20rem");
            dialog.add(list);
        } catch (RestClientException exception) {
            dialog.add(new Span(text("openldap.read_error")));
        }
        dialog.getFooter().add(new Button(text("openldap.schema_close"), event -> dialog.close()));
        dialog.open();
    }

    void edit(String name, Runnable reload) {
        if (!canModify || !UiAuthorization.isAdmin()) return;
        try {
            var saved = DirectoryEditor.afterSave(groupTab, this::text, reload);
            var dialog = new LdapEntryEditor(catalog, this::text, saved).build(groupTab, name);
            dialog.open();
        } catch (RestClientException ex) {
            Notification.show(text(catalog.errorKey(ex)));
        }
    }

    private void createFreeIpaEntry() {
        if (groupTab) {
            createFreeIpaGroup();
            return;
        }
        Map<String, AbstractField<?, String>> fields = new LinkedHashMap<>();
        TextField name = new TextField(text("freeipa.name"));
        TextField firstName = new TextField(text("freeipa.first_name"));
        TextField lastName = new TextField(text("freeipa.last_name"));
        name.setRequired(true);
        firstName.setRequired(true);
        lastName.setRequired(true);
        fields.put("name", name);
        fields.put("firstName", firstName);
        fields.put("lastName", lastName);
        editDialog("freeipa.create", fields, values -> {
            String identifier = values.remove("name");
            directory.create("users", identifier, values);
        }, resetSearch);
    }

    private void createFreeIpaGroup() {
        var dialog = new Dialog();
        dialog.setHeaderTitle(text("freeipa.create"));
        var name = new TextField(text("freeipa.name"));
        name.setRequired(true);
        var description = new TextField(text("freeipa.description"));
        var posix = new Checkbox(text("freeipa.posix_group"), true);
        var gid = new TextField(text("freeipa.group_detail.gidnumber"));
        gid.setMaxLength(10);
        posix.addValueChangeListener(event -> gid.setEnabled(event.getValue()));
        var form = new VerticalLayout(name, description, posix, gid);
        dialog.add(form);
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()),
                new Button(text("freeipa.save"), event -> {
                    name.setInvalid(name.getValue().isBlank());
                    if (name.isInvalid()) return;
                    String value = gid.getValue().strip();
                    Long gidNumber = null;
                    if (gid.isEnabled() && !value.isEmpty()) {
                        if (!value.matches("[0-9]{1,10}") || Long.parseLong(value) < 1
                                || Long.parseLong(value) > 4294967294L) {
                            gid.setErrorMessage(text("freeipa.write_invalid"));
                            gid.setInvalid(true);
                            return;
                        }
                        gidNumber = Long.valueOf(value);
                    }
                    gid.setInvalid(false);
                    var settings = new FreeIpaGroupSettings(description.getValue(), posix.getValue(), gidNumber);
                    update(() -> directory.createFreeIpaGroup(name.getValue(), settings), () -> {
                        dialog.close();
                        resetSearch.run();
                    });
                }));
        dialog.open();
    }

    private void restoreFreeIpaUser() {
        var name = new TextField(text("freeipa.user_detail.uid"));
        name.setRequired(true);
        editDialog("freeipa.restore_user", Map.of("name", name),
                values -> directory.restoreFreeIpaUser(values.get("name")), resetSearch);
    }

    private void resetPassword() {
        var entry = DirectoryList.singleSelection(entries);
        if (entry == null) return;
        PasswordField password = new PasswordField(text("freeipa.password"));
        password.setRequired(true);
        editDialog("freeipa.password", Map.of("password", password),
                values -> directory.updateUser("password", entry.name(), values), refresh);
    }

    private void deleteEntry() {
        var entry = DirectoryList.singleSelection(entries);
        if (entry == null) return;
        String collection = groupTab ? "groups" : "users";
        confirm("freeipa.delete", text("freeipa.confirm_delete", entry.name()),
                () -> update(() -> directory.delete(collection, entry.name()), refresh));
    }

    private void editDialog(String action, Map<String, AbstractField<?, String>> fields,
                            Consumer<Map<String, String>> save, Runnable afterSave) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text(action));
        VerticalLayout form = new VerticalLayout();
        fields.values().forEach(form::add);
        dialog.add(form);
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()),
                new Button(text("freeipa.save"), event -> {
                    Map<String, String> values = new LinkedHashMap<>();
                    for (var entry : fields.entrySet()) {
                        var field = entry.getValue();
                        if (field instanceof TextField input) {
                            input.setInvalid(input.isRequired() && input.getValue().isBlank());
                            if (input.isInvalid()) return;
                        }
                        values.put(entry.getKey(), field.getValue());
                    }
                    Runnable done = () -> {
                        dialog.close();
                        afterSave.run();
                    };
                    if ("freeipa.create".equals(action)) {
                        String login = values.get("name");
                        updateWithReadback(() -> save.accept(values), done, () -> userReadback(login));
                    } else {
                        update(() -> save.accept(values), done);
                    }
                }));
        dialog.open();
    }

    private void changeAccount(boolean disabled) {
        var account = DirectoryList.singleSelection(entries);
        if (account == null) return;
        String action = disabled ? "freeipa.disable" : "freeipa.enable";
        confirm(action, text(disabled ? "freeipa.confirm_disable" : "freeipa.confirm_enable", account.name()),
                () -> update(() -> directory.setDisabled(account.name(), disabled), refresh));
    }

    private void addMember() {
        var group = memberGroup.get();
        if (group == null) return;
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("freeipa.add_member_to", group.name()));
        TextField member = new TextField(text(freeIpa ? "freeipa.member_name" : "openldap.member"));
        member.setMaxLength(freeIpa ? 255 : 2048);
        member.setRequired(true);
        Checkbox nestedGroup = new Checkbox(text("freeipa.nested_group"));
        dialog.add(freeIpa ? new VerticalLayout(member, nestedGroup) : new VerticalLayout(member));
        Button cancel = new Button(text("freeipa.cancel"), event -> dialog.close());
        Button add = new Button(text("freeipa.add_member"), event -> {
            if (member.getValue().isBlank()) {
                member.setInvalid(true);
                return;
            }
            updateWithReadback(() -> {
                if (freeIpa) directory.addMember(group.name(), member.getValue(), nestedGroup.getValue());
                else directory.changeOpenLdapGroupMember(group.name(), true, Map.of("member", member.getValue()));
            }, () -> {
                dialog.close();
                reloadMembers.accept(group);
            }, () -> "directory.membership_unconfirmed");
        });
        dialog.getFooter().add(cancel, add);
        dialog.open();
    }

    private void removeMember() {
        var group = memberGroup.get();
        var member = members.asSingleSelect().getValue();
        String memberDn = member == null ? null : member.name();
        if (group == null || memberDn == null) return;
        confirm("freeipa.remove_member", text("freeipa.confirm_remove", memberDn, group.name()),
                () -> updateWithReadback(() -> {
                      if (freeIpa) directory.removeMember(group.name(), memberDn);
                      else directory.changeOpenLdapGroupMember(group.name(), false, Map.of("member", memberDn));
                  }, () -> reloadMembers.accept(group), () -> "directory.membership_unconfirmed"));
    }

    private void confirm(String action, String message, Runnable operation) {
        ConfirmDialog dialog = new ConfirmDialog();
        dialog.setHeader(text(action));
        dialog.setText(message);
        dialog.setCancelable(true);
        dialog.setCancelText(text("freeipa.cancel"));
        dialog.setConfirmText(text(action));
        dialog.addConfirmListener(event -> operation.run());
        dialog.open();
    }

    private void update(Runnable operation, Runnable refresh) {
        update(operation, refresh, provider + ".write_rejected", Notification::show);
    }

    private String userReadback(String login) {
        return DirectoryWriteRecovery.userMessage(() -> {
            var details = catalog.details(false, login);
            return details != null && !details.isEmpty();
        });
    }

    private void updateWithReadback(Runnable operation, Runnable refresh, Supplier<String> readback) {
        update(operation, refresh, provider + ".write_rejected", Notification::show, readback);
    }

    private void update(Runnable operation, Runnable refresh, String conflictMessage, Consumer<String> showError) {
        update(operation, refresh, conflictMessage, showError, null);
    }

    private void update(Runnable operation, Runnable refresh, String conflictMessage, Consumer<String> showError,
                        Supplier<String> readback) {
        try {
            operation.run();
        } catch (RestClientException failure) {
            if (readback != null && DirectoryWriteRecovery.uncertain(failure)) {
                String key = readback.get();
                refresh.run();
                Notification.show(text(key), 10000, Notification.Position.MIDDLE);
                return;
            }
            if (!(failure instanceof HttpClientErrorException exception)) {
                showError.accept(text(DirectoryBrowseService.writeErrorKey(failure, provider + ".write_error")));
                return;
            }
            String key = switch (exception.getStatusCode().value()) {
                case 400 -> provider + ".write_invalid";
                case 403 -> provider + ".write_denied";
                case 404 -> provider + ".write_missing";
                case 409 -> conflictMessage;
                case 401, 429 -> catalog.errorKey(exception);
                default -> provider + ".write_error";
            };
            showError.accept(text(key));
            return;
        }
        refresh.run();
        Notification.show(text(provider + ".write_done"));
    }

    private String text(String key, Object... args) {
        return messages.getMessage(key, args, locale.getCurrentLocale());
    }
}
