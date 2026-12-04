package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import com.sysadminanywhere.common.directory.dto.OpenLdapGroupDto;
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
        }
        heading.setWidthFull();
        heading.setJustifyContentMode(JustifyContentMode.BETWEEN);
        tabs.addSelectedChangeListener(event -> {
            query.clear();
            search(event.getSelectedTab() == groups);
        });

        add(heading, searchBar, status, entries);
        if (canModify) {
            add(new HorizontalLayout(new Button(text("freeipa.policies"), event ->
                    new FreeIpaPasswordPoliciesDialog(directory, this::text).open()),
                    new Button(text("freeipa.hbac"), event -> new FreeIpaHbacDialog(directory, this::text).open()),
                    new Button(text("freeipa.sudo"), event -> new FreeIpaSudoDialog(directory, this::text).open())));
            add(new Button(text("freeipa.create"), event -> editEntry(null)), accountActions);
            Button edit = new Button(text("freeipa.edit"), event -> editEntry(entries.asSingleSelect().getValue()));
            Button delete = new Button(text("freeipa.delete"), event -> deleteEntry());
            Button reset = new Button(text("freeipa.password"), event -> resetPassword());
            var selectedActions = new HorizontalLayout(edit, delete, reset);
            selectedActions.setVisible(false);
            entries.asSingleSelect().addValueChangeListener(event -> {
                selectedActions.setVisible(event.getValue() != null);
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
            add(new HorizontalLayout(createGroup, createUser));
        }
        add(memberPanel);
        addAttachListener(event -> search());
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
        boolean group = tabs.getSelectedTab() == groups;
        boolean create = entry == null;
        Map<String, AbstractField<?, String>> fields = new LinkedHashMap<>();
        TextField name = new TextField(text("freeipa.name"));
        name.setRequired(true);
        if (create) fields.put("name", name);
        if (group || !create) {
            String key = group ? "description" : "email";
            TextField detailField = new TextField(text("freeipa." + key));
            if (!create && entry.detail() != null) detailField.setValue(entry.detail());
            fields.put(key, detailField);
        } else {
            TextField firstName = new TextField(text("freeipa.first_name"));
            TextField lastName = new TextField(text("freeipa.last_name"));
            firstName.setRequired(true);
            lastName.setRequired(true);
            fields.put("firstName", firstName);
            fields.put("lastName", lastName);
        }
        editDialog(create ? "freeipa.create" : "freeipa.edit", fields, values -> {
            if (create) {
                String identifier = values.remove("name");
                directory.create(group ? "groups" : "users", identifier, values);
            } else if (group) {
                directory.updateGroup(entry.name(), values);
            } else {
                directory.updateUser("email", entry.name(), values);
            }
        });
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
        try {
            operation.run();
        } catch (HttpClientErrorException exception) {
            String key = switch (exception.getStatusCode().value()) {
                case 400 -> provider + ".write_invalid";
                case 403 -> provider + ".write_denied";
                case 404 -> provider + ".write_missing";
                case 409 -> provider + ".write_rejected";
                default -> provider + ".write_error";
            };
            Notification.show(text(key));
            return;
        } catch (RestClientException exception) {
            Notification.show(text(provider + ".write_error"));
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
