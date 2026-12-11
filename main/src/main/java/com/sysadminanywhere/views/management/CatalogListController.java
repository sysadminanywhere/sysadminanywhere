package com.sysadminanywhere.views.management;

import com.sysadminanywhere.common.directory.dto.DirectorySearchResult.Entry;
import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.service.DirectoryBrowseService.CatalogAdapter;
import com.sysadminanywhere.service.DirectoryBrowseService.LdapCatalog;
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.theme.lumo.LumoUtility;
import org.springframework.context.MessageSource;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.client.RestClientException;

import java.net.URI;

public final class CatalogListController {
    private final boolean groups;
    private final CatalogAdapter adapter;
    private final MessageSource messages;
    private final LocaleService locale;
    private final TextField search;
    private final DirectoryList list;
    private final Span status = new Span();
    private final Grid<Entry> entries = new Grid<>();
    private final Button nextPage;
    private final VerticalLayout membership = new VerticalLayout();
    private final H3 memberTitle = new H3();
    private final Span memberStatus = new Span();
    private final Grid<Entry> members = new Grid<>();
    private final Button nextMembers;
    private String activeSearch = "";
    private URI next;
    private URI memberNext;

    public CatalogListController(boolean groups, CatalogAdapter adapter, AuthenticatedUser user,
                                 MessageSource messages, LocaleService locale) {
        this.groups = groups;
        this.adapter = adapter;
        this.messages = messages;
        this.locale = locale;
        var ldap = adapter instanceof LdapCatalog catalog ? catalog : null;
        boolean entra = ldap == null;

        var filters = new DirectoryList.Filters(text(entra ? "entra.search_hint" : "common.cn"),
                text("common.reset"), text("common.search"), this::search);
        search = filters.nameField();
        filters.enableEnterSearch();
        search.setClearButtonVisible(true);
        search.setMaxLength(256);
        nextPage = new Button(text("entra.next_page"), event -> load(next));
        nextPage.setVisible(false);
        filters.addAction(nextPage);
        entries.getElement().setAttribute("aria-label", text(groups ? "main_layout.groups" : "main_layout.users"));
        DirectoryList.configureGrid(entries, groups, text("common.cn"), entra ? Entry::displayName : Entry::name,
                entry -> Boolean.TRUE.equals(entry.disabled()));
        if (!groups && !entra) {
            entries.addColumn(Entry::displayName).setHeader(text("freeipa.display_name")).setAutoWidth(true);
        }
        entries.addColumn(Entry::detail).setHeader(text(groups ? "common.description"
                : entra ? "entra.sign_in_name" : "freeipa.email")).setAutoWidth(true);
        if (!groups && ldap != null && ldap.provider().equals("freeipa")) {
            entries.addColumn(entry -> text(Boolean.TRUE.equals(entry.disabled()) ? "freeipa.disabled" : "freeipa.enabled"))
                    .setHeader(text("freeipa.account_status")).setAutoWidth(true);
        }
        entries.setMinHeight("14rem");
        entries.getElement().getStyle().set("flex", "1 0 14rem");
        entries.setSelectionMode(groups || ldap != null ? Grid.SelectionMode.SINGLE : Grid.SelectionMode.NONE);
        status.getElement().setAttribute("role", "status");
        list = new DirectoryList(text("common.filters"), filters, status, entries);

        nextMembers = new Button(text("entra.next_page"),
                event -> loadMembers(entries.asSingleSelect().getValue(), memberNext));
        if (groups) {
            setupGrid(members, text("freeipa.member_name"));
            members.addColumn(Entry::displayName).setHeader(text(entra ? "freeipa.name"
                    : ldap.provider().equals("freeipa") ? "freeipa.member_dn" : "openldap.member")).setAutoWidth(true);
            if (entra) {
                members.addColumn(Entry::detail).setHeader(text("entra.object_type")).setAutoWidth(true);
            }
            members.setHeight("16rem");
            memberStatus.getElement().setAttribute("role", "status");
            membership.setPadding(false);
            membership.setVisible(false);
            nextMembers.setVisible(false);
            membership.add(memberTitle, memberStatus, members, nextMembers);
            entries.asSingleSelect().addValueChangeListener(event -> loadMembers(event.getValue(), null));
        }
        if (ldap != null) {
            var actions = new LdapDirectoryActions(ldap, groups, entries, members, membership, this::search, () -> {
                search.clear();
                search();
            }, entry -> loadMembers(entry, null), user, messages, locale);
            list.add(actions);
        }
        if (groups) list.add(membership);
        list.addAttachListener(event -> search());
    }

    public DirectoryList list() {
        return list;
    }

    public MenuBar menu() {
        var menu = new MenuBar();
        menu.addItem(text("common.refresh"), event -> search());
        return menu;
    }

    private static void setupGrid(Grid<Entry> grid, String label) {
        grid.setWidthFull();
        grid.getElement().setAttribute("aria-label", label);
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        grid.addClassNames(LumoUtility.Border.TOP, LumoUtility.BorderColor.CONTRAST_10);
    }

    private String text(String key, Object... args) {
        return messages.getMessage(key, args, locale.getCurrentLocale());
    }

    private void search() {
        activeSearch = search.getValue();
        load(null);
    }

    private void load(URI page) {
        try {
            var result = adapter.search(groups, activeSearch, page);
            entries.deselectAll();
            entries.setItems(result.entries());
            next = result.next();
            nextPage.setVisible(next != null);
            status.setText(result.limitReached() ? text("freeipa.limit")
                    : result.entries().isEmpty() ? text("freeipa.no_results") : "");
        } catch (RestClientException | OAuth2AuthorizationException exception) {
            if (page == null) {
                entries.deselectAll();
                entries.setItems();
                next = null;
                nextPage.setVisible(false);
            }
            status.setText(text(adapter.errorKey(exception)));
        }
    }

    private void loadMembers(Entry group, URI page) {
        membership.setVisible(group != null);
        if (group == null) return;
        String title = text("freeipa.members", group.displayName());
        memberTitle.setText(title);
        members.getElement().setAttribute("aria-label", title);
        try {
            var result = adapter.members(group.name(), page);
            members.deselectAll();
            members.setItems(result.entries());
            memberNext = result.next();
            nextMembers.setVisible(memberNext != null);
            memberStatus.setText(result.entries().isEmpty() ? text("freeipa.no_members") : "");
        } catch (RestClientException | OAuth2AuthorizationException exception) {
            if (page == null) {
                members.deselectAll();
                members.setItems();
                memberNext = null;
                nextMembers.setVisible(false);
            }
            memberStatus.setText(text(adapter.errorKey(exception)));
        }
    }
}
