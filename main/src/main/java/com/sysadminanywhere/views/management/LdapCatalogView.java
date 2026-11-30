package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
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
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.component.textfield.TextField;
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

        members.addColumn(dn -> dn).setHeader(text("freeipa.member_dn"));
        members.setHeight("16rem");
        memberPanel.setPadding(false);
        memberPanel.setWidthFull();
        memberPanel.add(memberTitle, memberStatus, members);
        Button addMember = new Button(text("freeipa.add_member"), event -> addMember());
        removeMember = new Button(text("freeipa.remove_member"), event -> removeMember());
        removeMember.setVisible(false);
        if (canModify) {
            members.asSingleSelect().addValueChangeListener(event -> removeMember.setVisible(event.getValue() != null));
            memberPanel.add(new HorizontalLayout(addMember, removeMember));
        }
        memberPanel.setVisible(false);

        status.getElement().setAttribute("role", "status");
        memberStatus.getElement().setAttribute("role", "status");
        Button signOut = new Button(text("freeipa.sign_out"), event -> authenticatedUser.logout());
        HorizontalLayout heading = new HorizontalLayout(tabs, signOut);
        heading.setWidthFull();
        heading.setJustifyContentMode(JustifyContentMode.BETWEEN);
        tabs.addSelectedChangeListener(event -> {
            query.clear();
            search();
        });

        add(heading, searchBar, status, entries);
        if (canModify) add(accountActions);
        add(memberPanel);
        addAttachListener(event -> search());
    }

    private void search() {
        boolean groupTab = tabs.getSelectedTab() == groups;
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
        TextField member = new TextField(text("freeipa.member_name"));
        member.setMaxLength(255);
        member.setRequired(true);
        Checkbox nestedGroup = new Checkbox(text("freeipa.nested_group"));
        dialog.add(new VerticalLayout(member, nestedGroup));
        Button cancel = new Button(text("freeipa.cancel"), event -> dialog.close());
        Button add = new Button(text("freeipa.add_member"), event -> {
            if (member.getValue().isBlank()) {
                member.setInvalid(true);
                return;
            }
            update(() -> directory.addMember(group.name(), member.getValue(), nestedGroup.getValue()), () -> {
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
                () -> update(() -> directory.removeMember(group.name(), memberDn), () -> showMembers(group)));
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
                case 400 -> "freeipa.write_invalid";
                case 403 -> "freeipa.write_denied";
                case 404 -> "freeipa.write_missing";
                case 409 -> "freeipa.write_rejected";
                default -> "freeipa.write_error";
            };
            Notification.show(text(key));
            return;
        } catch (RestClientException exception) {
            Notification.show(text("freeipa.write_error"));
            return;
        }
        refresh.run();
        Notification.show(text("freeipa.write_done"));
    }

    private String text(String key, Object... args) {
        return messages.getMessage(key, args, locale.getCurrentLocale());
    }

    @Override
    public String getPageTitle() {
        return freeIpa ? "FreeIPA" : "OpenLDAP";
    }
}
