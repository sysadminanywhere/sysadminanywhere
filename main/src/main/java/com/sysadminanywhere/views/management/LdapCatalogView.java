package com.sysadminanywhere.views.management;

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
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H3;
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
import java.util.Map;
import java.util.function.Consumer;
import com.vaadin.flow.router.HasDynamicTitle;
import org.springframework.context.MessageSource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

abstract class LdapCatalogView extends VerticalLayout implements HasDynamicTitle {
    private final LdapCatalogClient directory;
    private final boolean freeIpa;
    private final boolean canModify;
    private final String provider;
    private final MessageSource messages;
    private final LocaleService locale;
    private final Tab users;
    private final Tab groups;
    private final Tabs tabs;
    private final TextField query = new TextField();
    private final Grid<DirectorySearchResult.Entry> entries = new Grid<>();
    private final Grid<String> members = new Grid<>();
    private final VerticalLayout memberPanel = new VerticalLayout();
    private final H3 memberTitle = new H3();
    private final Span status = new Span();
    private final Span memberStatus = new Span();
    private final Grid.Column<DirectorySearchResult.Entry> displayName;
    private final Grid.Column<DirectorySearchResult.Entry> detail;
    private final Grid.Column<DirectorySearchResult.Entry> accountStatus;
    private final HorizontalLayout accountActions;
    private final Button disableAccount;
    private final Button enableAccount;
    private final Button removeMember;
    private OpenLdapCapabilities openLdapCapabilities;

    LdapCatalogView(LdapCatalogClient directory, MessageSource messages, LocaleService locale,
                    AuthenticatedUser authenticatedUser, boolean freeIpa) {
        this.directory = directory;
        this.messages = messages;
        this.locale = locale;
        this.freeIpa = freeIpa;
        this.canModify = freeIpa && UiAuthorization.isAdmin();
        this.provider = freeIpa ? "freeipa" : "openldap";

        users = new Tab(text("main_layout.users"));
        groups = new Tab(text("main_layout.groups"));
        tabs = new Tabs(users, groups);

        query.setLabel(text("freeipa.search"));
        query.setClearButtonVisible(true);
        query.setMaxLength(256);
        Button search = new Button(text("freeipa.search"), event -> search());
        search.addClickShortcut(Key.ENTER);
        HorizontalLayout searchBar = new HorizontalLayout(query, search);
        searchBar.setAlignItems(Alignment.END);
        searchBar.setFlexGrow(1, query);
        searchBar.setWidthFull();

        entries.addColumn(DirectorySearchResult.Entry::name).setHeader(text("freeipa.name"));
        displayName = entries.addColumn(DirectorySearchResult.Entry::displayName)
                .setHeader(text("freeipa.display_name"));
        detail = entries.addColumn(DirectorySearchResult.Entry::detail);
        accountStatus = freeIpa ? entries.addColumn(this::accountStatus).setHeader(text("freeipa.account_status")) : null;
        entries.setHeight("22rem");
        enableAccount = new Button(text("freeipa.enable"), event -> changeAccount(false));
        disableAccount = new Button(text("freeipa.disable"), event -> changeAccount(true));
        accountActions = new HorizontalLayout(enableAccount, disableAccount);
        accountActions.setVisible(false);
        entries.asSingleSelect().addValueChangeListener(event -> selectionChanged(event.getValue()));

        members.addColumn(value -> value).setHeader(text(freeIpa ? "freeipa.member_dn" : "openldap.member"));
        members.setHeight("16rem");
        memberPanel.setPadding(false);
        memberPanel.setWidthFull();
        memberPanel.add(memberTitle, memberStatus, members);
        if (!freeIpa) {
            memberPanel.add(new Button(text("openldap.effective_members"), event -> openEffectiveMembers()));
        }
        Button addMember = new Button(text("freeipa.add_member"), event -> addMember());
        removeMember = new Button(text("freeipa.remove_member"), event -> removeMember());
        removeMember.setVisible(false);
        if (UiAuthorization.isAdmin()) {
            members.asSingleSelect().addValueChangeListener(event -> removeMember.setVisible(event.getValue() != null));
            memberPanel.add(new HorizontalLayout(addMember, removeMember));
        }
        memberPanel.setVisible(false);

        status.getElement().setAttribute("role", "status");
        memberStatus.getElement().setAttribute("role", "status");
        Button signOut = new Button(text("freeipa.sign_out"), event -> authenticatedUser.logout());
        HorizontalLayout heading = new HorizontalLayout(tabs, signOut);
        if (!freeIpa) {
            heading.addComponentAtIndex(1, new Button(text("openldap.schema"), event -> openSchema()));
            Button browseOu = new Button(text("openldap.browse_ou"), event -> {
                if (openLdapCapabilities != null && openLdapCapabilities.organizationalUnitBaseDn() != null) {
                    openOrganizationalUnits(openLdapCapabilities.organizationalUnitBaseDn());
                }
            });
            browseOu.setVisible(false);
            addAttachListener(event -> configureOpenLdapOuButton(browseOu));
            heading.addComponentAtIndex(2, browseOu);
            heading.addComponentAtIndex(3, new Button(text("openldap.password_change"), event ->
                    openOpenLdapPasswordDialog(null, authenticatedUser::logout)));
        }
        heading.setWidthFull();
        heading.setJustifyContentMode(JustifyContentMode.BETWEEN);
        tabs.addSelectedChangeListener(event -> {
            query.clear();
            search(event.getSelectedTab() == groups);
        });

        add(heading, searchBar, status, entries);
        if (freeIpa) {
            var details = new Button(text("freeipa.entry_details"), event -> openFreeIpaDetails());
            details.setVisible(false);
            entries.asSingleSelect().addValueChangeListener(event -> details.setVisible(event.getValue() != null));
            add(details);
        }
        if (canModify) {
            add(new HorizontalLayout(new Button(text("freeipa.policies"), event ->
                    new FreeIpaPasswordPoliciesDialog(directory, this::text).open()),
                    new Button(text("freeipa.hbac"), event -> new FreeIpaHbacDialog(directory, this::text).open()),
                    new Button(text("freeipa.sudo"), event -> new FreeIpaSudoDialog(directory, this::text).open())));
            var restore = new Button(text("freeipa.restore_user"), event -> restoreFreeIpaUser());
            tabs.addSelectedChangeListener(event -> restore.setVisible(tabs.getSelectedTab() == users));
            add(new HorizontalLayout(new Button(text("freeipa.create"), event -> editEntry(null)), restore),
                    accountActions);
            Button edit = new Button(text("freeipa.edit"), event -> editEntry(entries.asSingleSelect().getValue()));
            Button delete = new Button(text("freeipa.delete"), event -> deleteEntry());
            Button reset = new Button(text("freeipa.password"), event -> resetPassword());
            var preserve = new Button(text("freeipa.preserve_user"), event -> {
                var account = entries.asSingleSelect().getValue();
                if (account == null) return;
                confirm("freeipa.preserve_user", text("freeipa.confirm_preserve_user", account.name()),
                        () -> update(() -> directory.preserveFreeIpaUser(account.name()), this::search));
            });
            var selectedActions = new HorizontalLayout(edit, delete, preserve, reset);
            selectedActions.setVisible(false);
            entries.asSingleSelect().addValueChangeListener(event -> {
                selectedActions.setVisible(event.getValue() != null);
                preserve.setVisible(tabs.getSelectedTab() == users);
                reset.setVisible(tabs.getSelectedTab() == users);
            });
            add(selectedActions);
        }
        if (!freeIpa && UiAuthorization.isAdmin()) {
            Button createGroup = new Button(text("openldap.create_group"), event -> createOpenLdapGroup());
            Button createUser = new Button(text("openldap.create_user"), event -> createOpenLdapUser());
            createGroup.setVisible(false);
            tabs.addSelectedChangeListener(event -> {
                createGroup.setVisible(event.getSelectedTab() == groups);
                createUser.setVisible(event.getSelectedTab() == users);
            });
            Button editGroup = new Button(text("openldap.edit_description"), event -> {
                var group = entries.asSingleSelect().getValue();
                if (group == null) return;
                editOpenLdapDescription(group.detail(), description -> directory.updateOpenLdapGroupDescription(
                        group.name(), description), () -> search(true));
            });
            editGroup.setVisible(false);
            entries.asSingleSelect().addValueChangeListener(event ->
                    editGroup.setVisible(tabs.getSelectedTab() == groups && event.getValue() != null));
            Button editUser = new Button(text("openldap.edit_user"), event -> {
                var user = entries.asSingleSelect().getValue();
                if (user != null) editOpenLdapUser(user.name());
            });
            editUser.setVisible(false);
            entries.asSingleSelect().addValueChangeListener(event ->
                    editUser.setVisible(tabs.getSelectedTab() == users && event.getValue() != null));
            Button resetPassword = new Button(text("openldap.password_reset"), event -> {
                var user = entries.asSingleSelect().getValue();
                if (user != null) openOpenLdapPasswordDialog(user.name(), () -> {});
            });
            resetPassword.setVisible(false);
            entries.asSingleSelect().addValueChangeListener(event ->
                    resetPassword.setVisible(tabs.getSelectedTab() == users && event.getValue() != null));
            Button renameGroup = new Button(text("openldap.rename_group"), event -> {
                var group = entries.asSingleSelect().getValue();
                if (group != null) renameOpenLdapGroup(group.name());
            });
            Button deleteGroup = new Button(text("openldap.delete_group"), event -> {
                var group = entries.asSingleSelect().getValue();
                if (group == null) return;
                confirm("openldap.delete_group", text("openldap.delete_group_confirm", group.name()),
                        () -> update(() -> directory.deleteOpenLdapGroup(group.name()), () -> search(true),
                                "openldap.group_change_conflict", Notification::show));
            });
            renameGroup.setVisible(false);
            deleteGroup.setVisible(false);
            entries.asSingleSelect().addValueChangeListener(event -> {
                boolean groupSelected = tabs.getSelectedTab() == groups && event.getValue() != null;
                renameGroup.setVisible(groupSelected);
                deleteGroup.setVisible(groupSelected);
            });
            Button renameUser = new Button(text("openldap.rename_user"), event -> {
                var user = entries.asSingleSelect().getValue();
                if (user != null) renameOpenLdapUser(user.name());
            });
            Button deleteUser = new Button(text("openldap.delete_user"), event -> {
                var user = entries.asSingleSelect().getValue();
                if (user == null) return;
                confirm("openldap.delete_user", text("openldap.delete_user_confirm", user.name()),
                        () -> update(() -> directory.deleteOpenLdapUser(user.name()), () -> search(false)));
            });
            renameUser.setVisible(false);
            deleteUser.setVisible(false);
            entries.asSingleSelect().addValueChangeListener(event -> {
                boolean userSelected = tabs.getSelectedTab() == users && event.getValue() != null;
                renameUser.setVisible(userSelected);
                deleteUser.setVisible(userSelected);
            });
            add(new HorizontalLayout(createGroup, createUser, editGroup, renameGroup, deleteGroup,
                    editUser, renameUser, resetPassword, deleteUser));
        }
        if (!freeIpa) {
            Button policy = new Button(text("openldap.password_policy"), event -> {
                var user = entries.asSingleSelect().getValue();
                if (user != null) openOpenLdapPasswordPolicy(user.name());
            });
            policy.setVisible(false);
            entries.asSingleSelect().addValueChangeListener(event ->
                    policy.setVisible(tabs.getSelectedTab() == users && event.getValue() != null));
            add(policy);
        }
        add(memberPanel);
        addAttachListener(event -> search());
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

    private void openOpenLdapPasswordPolicy(String login) {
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
            if (openLdapCapabilities != null && openLdapCapabilities.managePasswordPolicies()) {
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

    private void openFreeIpaDetails() {
        var entry = entries.asSingleSelect().getValue();
        if (entry != null) openFreeIpaDetails(entry, tabs.getSelectedTab() == groups);
    }

    private void openFreeIpaDetails(DirectorySearchResult.Entry entry, boolean group) {
        try {
            var details = group ? directory.freeIpaGroupDetails(entry.name()) : directory.freeIpaUserDetails(entry.name());
            var dialog = new Dialog();
            dialog.setHeaderTitle(entry.name());
            var fields = new VerticalLayout();
            details.forEach((attribute, values) -> {
                var label = new Span(
                        text("freeipa." + (group ? "group" : "user") + "_detail." + attribute));
                label.getStyle().set("font-weight", "600");
                var row = new VerticalLayout();
                row.setPadding(false);
                row.setSpacing(false);
                row.add(label);
                values.forEach(value -> {
                    if (group && canModify && attribute.startsWith("membermanager_")) {
                        var remove = new Button(text("freeipa.remove_member_manager"), event ->
                                update(() -> directory.changeFreeIpaMemberManager(entry.name(), value,
                                        attribute.equals("membermanager_group"), false), () -> {
                                    dialog.close();
                                    openFreeIpaDetails(entry, true);
                                }));
                        row.add(new HorizontalLayout(new Span(value), remove));
                    } else {
                        row.add(new Span(value));
                    }
                });
                fields.add(row);
            });
            if (details.isEmpty()) fields.add(new Span(text("freeipa.no_entry_details")));
            if (group && canModify) {
                var manager = new TextField(text("freeipa.member_manager_name"));
                var managerGroup = new Checkbox(text("freeipa.member_manager_is_group"));
                var add = new Button(text("freeipa.add_member_manager"), event ->
                        update(() -> directory.changeFreeIpaMemberManager(entry.name(), manager.getValue(),
                                managerGroup.getValue(), true), () -> {
                            dialog.close();
                            openFreeIpaDetails(entry, true);
                        }));
                add.setEnabled(false);
                manager.addValueChangeListener(event -> add.setEnabled(!event.getValue().isBlank()));
                fields.add(manager, managerGroup, add);
            }
            dialog.add(fields);
            dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()));
            dialog.open();
        } catch (RestClientException exception) {
            Notification.show(text("freeipa.read_error"));
        }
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
                query.clear();
                search(false);
            });
        });
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()), save);
        dialog.open();
    }

    private void editOpenLdapUser(String login) {
        OpenLdapUserDto.Details details;
        try {
            details = directory.openLdapUserDetails(login);
        } catch (RestClientException exception) {
            Notification.show(text("openldap.read_error"));
            return;
        }
        boolean posix = "posixAccount".equals(details.profile().objectClass());
        boolean cnLogin = "cn".equals(details.profile().loginAttribute());
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text("openldap.edit_user"));
        TextField commonName = requiredText("openldap.common_name", 256);
        commonName.setValue(details.attributes().commonName());
        commonName.setReadOnly(cnLogin);
        TextField detail = requiredText(posix ? "openldap.home_directory" : "openldap.surname", posix ? 1024 : 256);
        detail.setValue(posix ? details.attributes().homeDirectory() : details.attributes().surname());
        dialog.add(new VerticalLayout(commonName, detail));
        Button save = new Button(text("freeipa.save"), event -> {
            commonName.setInvalid(!cnLogin && commonName.getValue().isBlank());
            detail.setInvalid(posix ? !detail.getValue().startsWith("/") : detail.getValue().isBlank());
            if (commonName.isInvalid() || detail.isInvalid()) return;
            var attributes = new OpenLdapUserDto.Attributes(cnLogin ? null : commonName.getValue(),
                    posix ? null : detail.getValue(), posix ? detail.getValue() : null);
            update(() -> directory.updateOpenLdapUserAttributes(login, attributes), () -> {
                dialog.close();
                search(false);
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
            update(() -> directory.createOpenLdapUser(user), () -> {
                dialog.close();
                query.clear();
                search(false);
            });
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
                query.clear();
                search(true);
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
                query.clear();
                search(true);
            });
        });
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()), save);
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

    private void search() {
        search(tabs.getSelectedTab() == groups);
    }

    private void search(boolean groupTab) {
        entries.deselectAll();
        entries.setItems();
        memberPanel.setVisible(false);
        displayName.setVisible(!groupTab);
        if (accountStatus != null) accountStatus.setVisible(!groupTab);
        detail.setHeader(text(groupTab ? "freeipa.description" : "freeipa.email"));

        try {
            DirectorySearchResult result = groupTab ? directory.groups(provider, query.getValue())
                    : directory.users(provider, query.getValue());
            entries.setItems(result.entries());
            if (result.limitReached()) {
                status.setText(text("freeipa.limit"));
            } else if (result.entries().isEmpty()) {
                status.setText(text("freeipa.no_results"));
            } else {
                status.setText(groupTab ? text("freeipa.select_group") : "");
            }
        } catch (RestClientException exception) {
            status.setText(text(provider + ".read_error"));
        }
    }

    private String accountStatus(DirectorySearchResult.Entry account) {
        return text(Boolean.TRUE.equals(account.disabled()) ? "freeipa.disabled" : "freeipa.enabled");
    }

    private void selectionChanged(DirectorySearchResult.Entry entry) {
        boolean userSelected = canModify && tabs.getSelectedTab() == users && entry != null;
        accountActions.setVisible(userSelected);
        if (userSelected) {
            boolean disabled = Boolean.TRUE.equals(entry.disabled());
            enableAccount.setVisible(disabled);
            disableAccount.setVisible(!disabled);
        }
        showMembers(entry);
    }

    private void openEffectiveMembers() {
        var group = entries.asSingleSelect().getValue();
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

    private void showMembers(DirectorySearchResult.Entry group) {
        boolean show = tabs.getSelectedTab() == groups && group != null;
        memberPanel.setVisible(show);
        if (!show) return;

        memberTitle.setText(text("freeipa.members", group.name()));
        members.deselectAll();
        members.setItems();
        try {
            var result = directory.members(provider, group.name());
            members.setItems(result);
            memberStatus.setText(result.isEmpty() ? text("freeipa.no_members") : "");
        } catch (RestClientException exception) {
            memberStatus.setText(text(provider + ".read_error"));
        }
    }

    private void editEntry(DirectorySearchResult.Entry entry) {
        if (tabs.getSelectedTab() == groups) {
            editFreeIpaGroup(entry);
            return;
        }
        if (entry != null) {
            editFreeIpaUser(entry.name());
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
        });
    }

    private void editFreeIpaGroup(DirectorySearchResult.Entry entry) {
        boolean create = entry == null;
        String existingGid = "";
        if (!create) {
            try {
                var values = directory.freeIpaGroupDetails(entry.name()).get("gidnumber");
                if (values != null && !values.isEmpty()) existingGid = values.getFirst();
            } catch (RestClientException exception) {
                Notification.show(text("freeipa.read_error"));
                return;
            }
        }

        var dialog = new Dialog();
        dialog.setHeaderTitle(text(create ? "freeipa.create" : "freeipa.edit"));
        var name = new TextField(text("freeipa.name"));
        name.setRequired(true);
        var description = new TextField(text("freeipa.description"));
        if (!create && entry.detail() != null) description.setValue(entry.detail());
        var posix = new Checkbox(text(create ? "freeipa.posix_group" : "freeipa.convert_posix_group"), create);
        var gid = new TextField(text("freeipa.group_detail.gidnumber"));
        gid.setMaxLength(10);
        gid.setValue(existingGid);
        boolean hasGid = !existingGid.isEmpty();
        posix.setVisible(!hasGid);
        gid.setEnabled(hasGid || create);
        posix.addValueChangeListener(event -> gid.setEnabled(event.getValue()));
        String originalGid = existingGid;
        var form = new VerticalLayout(description, posix, gid);
        if (create) form.addComponentAsFirst(name);
        dialog.add(form);
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()),
                new Button(text("freeipa.save"), event -> {
                    String value = gid.getValue().strip();
                    Long gidNumber = null;
                    if (gid.isEnabled() && !value.isEmpty() && !value.equals(originalGid)) {
                        if (!value.matches("[0-9]{1,10}") || Long.parseLong(value) < 1
                                || Long.parseLong(value) > 4294967294L) {
                            gid.setErrorMessage(text("freeipa.write_invalid"));
                            gid.setInvalid(true);
                            return;
                        }
                        gidNumber = Long.valueOf(value);
                    }
                    gid.setInvalid(false);
                    Boolean posixSetting = create ? posix.getValue() : posix.getValue() ? Boolean.TRUE : null;
                    var settings = new FreeIpaGroupSettings(description.getValue(), posixSetting, gidNumber);
                    update(() -> {
                        if (create) directory.createFreeIpaGroup(name.getValue(), settings);
                        else directory.updateGroup(entry.name(), settings);
                    }, () -> {
                        dialog.close();
                        search(true);
                    });
                }));
        dialog.open();
    }

    private void editFreeIpaUser(String name) {
        try {
            var details = directory.freeIpaUserDetails(name);
            Map<String, AbstractField<?, String>> fields = new LinkedHashMap<>();
            Map<String, String> original = new LinkedHashMap<>();
            for (String attribute : java.util.List.of("givenname", "sn", "cn", "mail", "homedirectory", "loginshell")) {
                var values = details.getOrDefault(attribute, java.util.List.of());
                if (values.size() > 1) continue;
                String value = values.isEmpty() ? "" : values.getFirst();
                var field = new TextField(text("freeipa.user_detail." + attribute));
                field.setMaxLength(1024);
                field.setValue(value);
                fields.put(attribute, field);
                original.put(attribute, value);
            }
            editDialog("freeipa.edit", fields, changes -> {
                changes.entrySet().removeIf(change -> change.getValue().equals(original.get(change.getKey())));
                if (!changes.isEmpty()) directory.updateUser("attributes", name, changes);
            });
        } catch (RestClientException exception) {
            Notification.show(text("freeipa.read_error"));
        }
    }

    private void restoreFreeIpaUser() {
        var name = new TextField(text("freeipa.user_detail.uid"));
        name.setRequired(true);
        editDialog("freeipa.restore_user", Map.of("name", name),
                values -> directory.restoreFreeIpaUser(values.get("name")));
    }

    private void resetPassword() {
        var entry = entries.asSingleSelect().getValue();
        if (entry == null) return;
        PasswordField password = new PasswordField(text("freeipa.password"));
        password.setRequired(true);
        editDialog("freeipa.password", Map.of("password", password),
                values -> directory.updateUser("password", entry.name(), values));
    }

    private void deleteEntry() {
        var entry = entries.asSingleSelect().getValue();
        if (entry == null) return;
        String collection = tabs.getSelectedTab() == groups ? "groups" : "users";
        confirm("freeipa.delete", text("freeipa.confirm_delete", entry.name()),
                () -> update(() -> directory.delete(collection, entry.name()), this::search));
    }

    private void editDialog(String action, Map<String, AbstractField<?, String>> fields,
                            Consumer<Map<String, String>> save) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(text(action));
        VerticalLayout form = new VerticalLayout();
        fields.values().forEach(form::add);
        dialog.add(form);
        dialog.getFooter().add(new Button(text("freeipa.cancel"), event -> dialog.close()),
                new Button(text("freeipa.save"), event -> {
                    Map<String, String> values = new LinkedHashMap<>();
                    fields.forEach((key, field) -> values.put(key, field.getValue()));
                    update(() -> save.accept(values), () -> {
                        dialog.close();
                        search();
                    });
                }));
        dialog.open();
    }

    private void changeAccount(boolean disabled) {
        var account = entries.asSingleSelect().getValue();
        if (account == null) return;
        String action = disabled ? "freeipa.disable" : "freeipa.enable";
        confirm(action, text(disabled ? "freeipa.confirm_disable" : "freeipa.confirm_enable", account.name()),
                () -> update(() -> directory.setDisabled(account.name(), disabled), this::search));
    }

    private void addMember() {
        var group = entries.asSingleSelect().getValue();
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
            update(() -> {
                if (freeIpa) directory.addMember(group.name(), member.getValue(), nestedGroup.getValue());
                else directory.changeOpenLdapGroupMember(group.name(), true, Map.of("member", member.getValue()));
            }, () -> {
                dialog.close();
                showMembers(group);
            });
        });
        dialog.getFooter().add(cancel, add);
        dialog.open();
    }

    private void removeMember() {
        var group = entries.asSingleSelect().getValue();
        String memberDn = members.asSingleSelect().getValue();
        if (group == null || memberDn == null) return;
        confirm("freeipa.remove_member", text("freeipa.confirm_remove", memberDn, group.name()),
                () -> update(() -> {
                      if (freeIpa) directory.removeMember(group.name(), memberDn);
                      else directory.changeOpenLdapGroupMember(group.name(), false, Map.of("member", memberDn));
                  }, () -> showMembers(group)));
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

    private void update(Runnable operation, Runnable refresh, String conflictMessage, Consumer<String> showError) {
        try {
            operation.run();
        } catch (HttpClientErrorException exception) {
            String key = switch (exception.getStatusCode().value()) {
                case 400 -> provider + ".write_invalid";
                case 403 -> provider + ".write_denied";
                case 404 -> provider + ".write_missing";
                case 409 -> conflictMessage;
                default -> provider + ".write_error";
            };
            showError.accept(text(key));
            return;
        } catch (RestClientException exception) {
            showError.accept(text(provider + ".write_error"));
            return;
        }
        refresh.run();
        Notification.show(text(provider + ".write_done"));
    }

    private String text(String key, Object... args) {
        return messages.getMessage(key, args, locale.getCurrentLocale());
    }

    @Override
    public String getPageTitle() {
        return freeIpa ? "FreeIPA" : "OpenLDAP";
    }
}
