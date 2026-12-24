package com.sysadminanywhere.views.management;

import com.sysadminanywhere.common.directory.dto.DirectorySearchResult.Entry;
import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.security.UiAuthorization;
import com.sysadminanywhere.service.DirectoryBrowseService.CatalogAdapter;
import com.sysadminanywhere.service.DirectoryBrowseService.LdapCatalog;
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.router.QueryParameters;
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

import java.util.Map;
import java.util.Comparator;
import com.sysadminanywhere.service.DirectoryBrowseService.CatalogPage;
import java.net.URI;

public final class CatalogListController {
    private final boolean groups;
    private final LdapBulkAccounts bulk;
    private final CatalogAdapter adapter;
    private final MessageSource messages;
    private final LocaleService locale;
    private final TextField search;
    private final DirectoryList list;
    private final Span status = new Span();
    private final LdapDirectoryActions actions;
    private CatalogCard card;
    private final Grid<Entry> entries = new Grid<>();
    private final Button nextPage;
    private final VerticalLayout membership = new VerticalLayout();
    private final H3 memberTitle = new H3();
    private final Span memberStatus = new Span();
    private Entry memberGroup;
    private final Grid<Entry> members = new Grid<>();
    private final Button nextMembers;
    private DirectoryReturn pending;
    private String activeSearch = "";
    private final CatalogSnapshot searchSnapshot = new CatalogSnapshot();
    private final CatalogSnapshot memberSnapshot = new CatalogSnapshot();
    private final CatalogPages pages = new CatalogPages();
    private final CatalogPages memberPages = new CatalogPages();
    private final Button previousPage;
    private final Button previousMembers;

    public CatalogListController(boolean groups, CatalogAdapter adapter, AuthenticatedUser user,
                                 MessageSource messages, LocaleService locale) {
        this.groups = groups;
        this.adapter = adapter;
        this.messages = messages;
        this.locale = locale;
        var ldap = adapter instanceof LdapCatalog catalog ? catalog : null;
        boolean entra = ldap == null;

        var filters = new DirectoryList.Filters(text(entra ? "entra.search_hint" : groups ? "common.cn" : "catalog.login"),
                text("common.reset"), text("common.search"), this::search);
        search = filters.nameField();
        filters.enableEnterSearch();
        search.setClearButtonVisible(true);
        search.setMaxLength(256);
        previousPage = new Button(text("catalog.previous_page"), event -> load(pages.previous()));
        previousPage.setVisible(false);
        filters.addAction(previousPage);
        nextPage = new Button(text("catalog.next_page"), event -> load(pages.next()));
        nextPage.setVisible(false);
        filters.addAction(nextPage);
        entries.getElement().setAttribute("aria-label", text(groups ? "main_layout.groups" : "main_layout.users"));
        bulk = !groups && ldap != null && UiAuthorization.isAdmin()
                ? new LdapBulkAccounts(entries, ldap.client(), ldap.provider(), this::text, this::search) : null;
        var nameColumn = DirectoryList.configureGrid(entries, groups, text(entra ? "common.name" : groups ? "common.cn" : "catalog.login"), entra ? Entry::displayName : Entry::name,
                Entry::disabled);
        if (!entra) sortable(nameColumn, "name", Entry::name);
        if (!groups && !entra) {
            sortable(entries.addColumn(Entry::displayName).setHeader(text("catalog.display_name")).setAutoWidth(true),
                    "display", Entry::displayName);
        }
        var detailColumn = entries.addColumn(Entry::detail).setHeader(text(groups ? "common.description"
                : entra ? "entra.sign_in_name" : "catalog.email")).setAutoWidth(true);
        if (!entra) sortable(detailColumn, "detail", Entry::detail);
        if (!groups && ldap != null && ldap.provider().equals("freeipa")) {
            var stateColumn = entries.addColumn(entry -> text(stateKey(entry.disabled())))
                    .setHeader(text("freeipa.account_status")).setAutoWidth(true);
            sortable(stateColumn, "state", entry -> text(stateKey(entry.disabled())));
        }
        entries.setMinHeight("14rem");
        entries.getElement().getStyle().set("flex", "1 0 14rem");
        entries.setSelectionMode(Grid.SelectionMode.SINGLE);
        status.getElement().setAttribute("role", "status");
        list = new DirectoryList(text("common.filters"), filters, status, entries);

        previousMembers = new Button(text("catalog.previous_page"),
                event -> loadMembers(memberGroup, memberPages.previous()));
        previousMembers.setVisible(false);
        nextMembers = new Button(text("catalog.next_page"),
                event -> loadMembers(memberGroup, memberPages.next()));
        if (groups) {
            setupGrid(members, text("catalog.member_name"));
            members.addColumn(Entry::displayName).setHeader(text(entra ? "common.name"
                    : ldap.provider().equals("freeipa") ? "freeipa.member_dn" : "openldap.member")).setAutoWidth(true);
            if (entra) {
                members.addColumn(Entry::detail).setHeader(text("entra.object_type")).setAutoWidth(true);
            }
            members.setHeight("16rem");
            memberStatus.getElement().setAttribute("role", "status");
            membership.setPadding(false);
            membership.setVisible(false);
            nextMembers.setVisible(false);
            membership.add(memberTitle, memberStatus, members, previousMembers, nextMembers);
            entries.asSingleSelect().addValueChangeListener(event -> loadMembers(event.getValue(), null));
        }
        actions = ldap == null ? null : new LdapDirectoryActions(ldap, groups, entries, members, membership, this::search, () -> {
                search.clear();
                search();
            }, () -> memberGroup, entry -> {
                if (card != null) card.reload();
                else loadMembers(entry, null);
            }, user, messages, locale);
        var details = new Button(text("common.details"), event -> {
            Entry entry = entries.asSingleSelect().getValue();
            if (entry == null) return;
            entries.getUI().ifPresent(ui -> {
                String route = CatalogCard.route(groups);
                var parameters = QueryParameters.simple(Map.of("details", entry.name()));
                if (ldap != null) {
                    var state = DirectoryReturn.capture(entries, ldap.provider(), route, activeSearch,
                            search.getValue(), null, null, pages.index(), entry.name());
                    parameters = DirectoryReturn.cardParameters(state.remember(ui), entry.name());
                }
                ui.navigate(route, parameters);
            });
        });
        details.setEnabled(false);
        entries.asSingleSelect().addValueChangeListener(event -> details.setEnabled(event.getValue() != null));
        filters.addAction(details);
        entries.addItemDoubleClickListener(event -> {
            entries.select(event.getItem());
            details.click();
        });
        if (actions != null) list.add(actions);
        if (groups) list.add(membership);
        if (ldap != null) entries.addSortListener(event -> {
            if (event.isFromClient()) load(null);
        });
        list.addAttachListener(event -> {
            var state = pending;
            pending = null;
            if (state == null) search();
            else restore(state);
        });
    }

    private static void sortable(Grid.Column<Entry> column, String key, java.util.function.Function<Entry, String> value) {
        column.setKey(key).setComparator(Comparator.comparing(value, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
    }

    private CatalogPage sortedSearch() {
        var result = adapter.search(groups, activeSearch, null);
        if (entries.getSortOrder().isEmpty()) return result;
        var order = entries.getSortOrder().getFirst();
        var comparator = order.getSorted().getComparator(order.getDirection());
        return new CatalogPage(result.entries().stream().sorted(comparator).toList(), null, result.limitReached());
    }

    void restore(DirectoryReturn state) {
        search.setValue(state.draft());
        activeSearch = state.query();
        state.restoreSort(entries);
        load(null, state);
    }

    static String stateKey(Boolean disabled) {
        if (disabled == null) return "catalog.unknown";
        return disabled ? "freeipa.disabled" : "freeipa.enabled";
    }

    public boolean showingCard() {
        return card != null;
    }

    public Component content(QueryParameters parameters) {
        var ids = parameters.getParameters().get("details");
        if (ids == null) {
            if (groups && card != null) {
                loadMembers(null, null);
                list.add(membership);
            }
            if (adapter instanceof LdapCatalog ldap) {
                pending = DirectoryReturn.find(parameters, ldap.provider(), CatalogCard.route(groups));
            }
            card = null;
            return list;
        }
        card = new CatalogCard(adapter, actions, groups, ids.size() == 1 ? ids.getFirst() : "",
                DirectoryReturn.listParameters(parameters), this::text,
                (id, name) -> {
                    loadMembers(new Entry(id, name, "", null), null);
                    return membership;
                });
        return card;
    }

    public DirectoryList list() {
        return list;
    }

    public MenuBar menu() {
        if (card != null) return card.menu();
        var menu = new MenuBar();
        menu.addItem(text("common.refresh"), event -> search());
        if (bulk != null) bulk.addTo(menu);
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
        load(page, null);
    }

    private void load(URI page, DirectoryReturn state) {
        try {
            var result = adapter instanceof LdapCatalog
                    ? searchSnapshot.page(page, this::sortedSearch)
                    : adapter.search(groups, activeSearch, page);
            if (state != null) {
                int target = searchSnapshot.pageOf(state.name(), state.position());
                for (int i = 0; i < target; i++) {
                    pages.loaded(page, result.next());
                    page = result.next();
                    result = searchSnapshot.page(page, this::sortedSearch);
                }
            }
            if (bulk != null) bulk.reset();
            entries.deselectAll();
            entries.setItems(result.entries());
            if (state != null) {
                var rows = entries.getListDataView().getItems().toList();
                var selected = rows.stream().filter(row -> row.name().equals(state.name())).findFirst();
                if (selected.isPresent()) {
                    entries.select(selected.get());
                    state.focus(entries, rows.indexOf(selected.get()));
                } else search.focus();
            }
            pages.loaded(page, result.next());
            previousPage.setVisible(pages.hasPrevious());
            nextPage.setVisible(pages.next() != null);
            status.setText(result.limitReached() ? text("catalog.limit")
                    : result.entries().isEmpty() ? text("catalog.no_results") : "");
        } catch (RestClientException | OAuth2AuthorizationException exception) {
            if (page == null) {
                if (bulk != null) bulk.reset();
                entries.deselectAll();
                entries.setItems();
                pages.loaded(null, null);
                previousPage.setVisible(false);
                nextPage.setVisible(false);
            }
            status.setText(text(adapter.errorKey(exception)));
        }
    }

    private void loadMembers(Entry group, URI page) {
        memberGroup = group;
        membership.setVisible(group != null);
        if (group == null) {
            memberSnapshot.clear();
            members.deselectAll();
            members.setItems();
            memberPages.loaded(null, null);
            previousMembers.setVisible(false);
            nextMembers.setVisible(false);
            memberStatus.setText("");
            memberTitle.setText("");
            return;
        }
        String title = text("catalog.members", group.displayName());
        memberTitle.setText(title);
        members.getElement().setAttribute("aria-label", title);
        try {
            var result = adapter instanceof LdapCatalog
                    ? memberSnapshot.page(page, () -> adapter.members(group.name(), null))
                    : adapter.members(group.name(), page);
            members.deselectAll();
            members.setItems(result.entries());
            memberPages.loaded(page, result.next());
            previousMembers.setVisible(memberPages.hasPrevious());
            nextMembers.setVisible(memberPages.next() != null);
            memberStatus.setText(result.entries().isEmpty() ? text("catalog.no_members") : "");
        } catch (RestClientException | OAuth2AuthorizationException exception) {
            if (page == null) {
                members.deselectAll();
                members.setItems();
                memberPages.loaded(null, null);
                previousMembers.setVisible(false);
                nextMembers.setVisible(false);
            }
            memberStatus.setText(text(adapter.errorKey(exception)));
        }
    }
}
