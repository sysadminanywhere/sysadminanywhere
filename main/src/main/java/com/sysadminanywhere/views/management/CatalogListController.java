package com.sysadminanywhere.views.management;

import com.sysadminanywhere.common.directory.dto.DirectorySearchResult.Entry;
import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.domain.MenuHelper;
import com.sysadminanywhere.security.UiAuthorization;
import com.sysadminanywhere.service.DirectoryBrowseService.CatalogAdapter;
import com.sysadminanywhere.service.DirectoryBrowseService.LdapCatalog;
import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.service.CatalogReports;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.notification.Notification;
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
import java.util.List;
import java.util.Objects;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.server.StreamResource;
import com.sysadminanywhere.service.ReportQueryService;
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
    private final Anchor export = new Anchor();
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
        boolean selectable = entra || UiAuthorization.isAdmin();

        var filters = new DirectoryList.Filters(text(entra ? "entra.search_hint" : groups ? "common.cn" : "catalog.login"),
                text("common.reset"), text("common.search"), this::search);
        search = filters.nameField();
        if (entra) filters.enableEnterSearch();
        else {
            filters.enableFieldSearch();
            DirectoryList.enableKeyboardOpen(entries);
        }
        search.setClearButtonVisible(true);
        search.setMaxLength(256);
        previousPage = new Button(text("catalog.previous_page"), event -> load(pages.previous()));
        previousPage.setVisible(false);
        filters.addAction(previousPage);
        nextPage = new Button(text("catalog.next_page"), event -> load(pages.next()));
        nextPage.setVisible(false);
        filters.addAction(nextPage);
        if (!entra) {
            export.addAttachListener(event -> updateExport());
            export.setText(text("report_parameters.csv"));
            export.getElement().setAttribute("download", true);
            export.setVisible(false);
            filters.addAction(export);
            if (groups && ldap != null) {
                filters.addAction(new Button(text("catalog.membership_report"), event -> membershipReport(ldap)));
            }
        }
        entries.getElement().setAttribute("aria-label", text(groups ? "main_layout.groups" : "main_layout.users"));
        bulk = !groups && ldap != null && UiAuthorization.isAdmin()
                ? new LdapBulkAccounts(entries, ldap.client(), ldap.provider(), this::text, this::search) : null;
        var nameColumn = DirectoryList.configureGrid(entries, groups, text(entra ? "common.name" : groups ? "common.cn" : "catalog.login"), entra ? Entry::displayName : Entry::name,
                Entry::disabled);
        if (!entra) sortable(nameColumn, "name", Entry::name);
        if (!groups && !entra) {
            sortable(entries.addColumn(entry -> DirectoryList.valueOrUnknown(entry.displayName(), text("catalog.unknown"))).setHeader(text("catalog.display_name")).setAutoWidth(true),
                    "display", Entry::displayName);
        }
        var detailColumn = entries.addColumn(entry -> entra ? entry.detail() : DirectoryList.valueOrUnknown(entry.detail(), text("catalog.unknown"))).setHeader(text(groups ? "common.description"
                : entra ? "entra.sign_in_name" : "catalog.email")).setAutoWidth(true);
        if (!entra) sortable(detailColumn, "detail", Entry::detail);
        if (!groups && ldap != null && ldap.provider().equals("freeipa")) {
            var stateColumn = entries.addColumn(entry -> text(stateKey(entry.disabled())))
                    .setHeader(text("catalog.account_status")).setAutoWidth(true);
            sortable(stateColumn, "state", entry -> text(stateKey(entry.disabled())));
        }
        entries.setMinHeight("14rem");
        entries.getElement().getStyle().set("flex", "1 0 14rem");
        if (entra) entries.setSelectionMode(Grid.SelectionMode.SINGLE);
        else DirectoryList.configureSelection(entries);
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
            if (selectable) {
                entries.addSelectionListener(event -> refreshMembers(DirectoryList.singleSelection(entries)));
            }
        }
        actions = ldap == null ? null : new LdapDirectoryActions(ldap, groups, entries, members, membership, this::search, () -> {
                search.clear();
                search();
            }, () -> memberGroup, entry -> {
                if (card != null) card.reload();
                else refreshMembers(entry);
            }, user, messages, locale);
        if (selectable) {
            var details = new Button(text("common.details"), event -> openCard(DirectoryList.singleSelection(entries)));
            details.setEnabled(false);
            entries.addSelectionListener(event -> details.setEnabled(DirectoryList.singleSelection(entries) != null));
            filters.addAction(details);
        }
        if (entra) {
            entries.addItemDoubleClickListener(event -> {
                entries.select(event.getItem());
                openCard(event.getItem());
            });
        } else {
            entries.addItemClickListener(event -> openCard(event.getItem()));
        }
        if (actions != null) list.add(actions);
        if (groups) list.add(membership);
        if (ldap != null) entries.addSortListener(event -> {
            if (event.isFromClient()) refreshSearch();
        });
        list.addAttachListener(event -> {
            var state = pending;
            pending = null;
            if (state == null) search();
            else restore(state);
        });
    }

    private void openCard(Entry entry) {
        if (entry == null) return;
        entries.getUI().ifPresent(ui -> {
            String route = CatalogCard.route(groups);
            var parameters = QueryParameters.simple(Map.of("details", entry.name()));
            if (adapter instanceof LdapCatalog ldap) {
                var state = DirectoryReturn.capture(entries, ldap.provider(), route, activeSearch,
                        search.getValue(), null, null, pages.index(), entry.name());
                parameters = DirectoryReturn.cardParameters(state.remember(ui), entry.name());
            }
            ui.navigate(route, parameters);
        });
    }

    private static void sortable(Grid.Column<Entry> column, String key, java.util.function.Function<Entry, String> value) {
        column.setKey(key).setComparator(Comparator.comparing(value, Comparator.nullsLast(String.CASE_INSENSITIVE_ORDER)));
    }

    private CatalogPage sortedSearch() {
        var result = adapter.search(groups, activeSearch, null);
        var identified = DirectoryList.identified(result.entries(), Entry::name);
        if (identified.size() != result.entries().size()) {
            result = new CatalogPage(identified, result.next(), result.limitReached(), true);
        }
        if (entries.getSortOrder().isEmpty()) return result;
        var order = entries.getSortOrder().getFirst();
        var comparator = order.getSorted().getComparator(order.getDirection());
        return new CatalogPage(result.entries().stream().sorted(comparator).toList(), null, result.limitReached(), result.omittedIdentifiers());
    }

    void restore(DirectoryReturn state) {
        search.setValue(state.draft());
        activeSearch = state.query();
        state.restoreSort(entries);
        searchSnapshot.clear();
        load(null, state);
    }

    static String stateKey(Boolean disabled) {
        if (disabled == null) return "catalog.unknown";
        return disabled ? "catalog.disabled" : "catalog.enabled";
    }

    public boolean showingCard() {
        return card != null;
    }

    public Component content(QueryParameters parameters) {
        var ids = parameters.getParameters().get("details");
        if (ids == null) {
            if (groups && card != null) {
                refreshMembers(null);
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
                    refreshMembers(new Entry(id, name, "", null));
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
        if (adapter instanceof LdapCatalog) menu.setI18n(new MenuBar.MenuBarI18n().setMoreOptions(text("common.more_options")));
        if (actions == null) {
            menu.addItem(text("common.refresh"), event -> search());
        } else {
            MenuHelper.createIconItem(menu, "/icons/refresh.svg", text("common.refresh"), event -> search());
            if (UiAuthorization.isAdmin()) {
                MenuHelper.createIconItem(menu, "/icons/plus.svg", text("common.new"), event -> actions.create());
                if (adapter instanceof LdapCatalog ldap) {
                    MenuHelper.createIconItem(menu, "/icons/import.svg", text("common.import"),
                            event -> new LdapImportDialog(ldap, groups, this::text, this::search).open());
                }
            }
        }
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
        refreshSearch();
    }

    private void refreshSearch() {
        searchSnapshot.clear();
        load(null);
    }

    private void load(URI page) {
        load(page, null);
    }

    private void membershipReport(LdapCatalog ldap) {
        try {
            var report = ldap.client().membershipReport(ldap.provider());
            byte[] data = CatalogReports.membershipCsv(report).getBytes(StandardCharsets.UTF_8);
            var file = new StreamResource("group-membership.csv", () -> new ByteArrayInputStream(data));
            file.setContentType("text/csv; charset=UTF-8");
            file.setCacheTime(0);
            Anchor download = new Anchor(file, text("report_parameters.csv"));
            download.getElement().setAttribute("download", true);
            Dialog dialog = new Dialog();
            dialog.setHeaderTitle(text("catalog.membership_report"));
            dialog.add(new VerticalLayout(new Span(text("catalog.membership_scope")), download));
            dialog.getFooter().add(new Button(text("common.close"), event -> dialog.close()));
            dialog.open();
        } catch (RestClientException | IllegalStateException failure) {
            Notification.show(text("catalog.membership_failed"), 8000, Notification.Position.MIDDLE);
        }
    }

    private void updateExport() {
        var data = searchSnapshot.exportable();
        export.setVisible(data != null);
        if (data == null) {
            export.removeHref();
            return;
        }
        var headers = groups ? List.of(text("common.cn"), text("common.description"))
                : List.of(text("catalog.login"), text("catalog.display_name"), text("catalog.email"));
        String csv = ReportQueryService.csv(headers, data.entries().stream().map(row -> groups
                ? List.of(row.name(), Objects.toString(row.detail(), ""))
                : List.of(row.name(), Objects.toString(row.displayName(), ""), Objects.toString(row.detail(), ""))));
        byte[] bytes = csv.getBytes(StandardCharsets.UTF_8);
        var file = new StreamResource(groups ? "groups.csv" : "users.csv", () -> new ByteArrayInputStream(bytes));
        file.setContentType("text/csv; charset=UTF-8");
        file.setCacheTime(0);
        export.setHref(file);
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
            entries.deselectAll();
            entries.setItems(result.entries());
            if (export.isAttached() && page == null) updateExport();
            if (state != null) {
                var rows = entries.getListDataView().getItems().toList();
                var selected = rows.stream().filter(row -> row.name().equals(state.name())).findFirst();
                if (selected.isPresent()) {
                    state.focus(entries, rows.indexOf(selected.get()));
                } else search.focus();
            }
            pages.loaded(page, result.next());
            previousPage.setVisible(pages.hasPrevious());
            nextPage.setVisible(pages.next() != null);
            DirectoryList.feedback(status, DirectoryList.resultMessage(result.entries().isEmpty(), false,
                    result.limitReached(), result.omittedIdentifiers(), this::text), false);
        } catch (RestClientException | OAuth2AuthorizationException exception) {
            if (page == null) {
                entries.deselectAll();
                entries.setItems();
                if (adapter instanceof LdapCatalog) {
                    searchSnapshot.clear();
                    if (export.isAttached()) updateExport();
                }
                pages.loaded(null, null);
                previousPage.setVisible(false);
                nextPage.setVisible(false);
            }
            DirectoryList.feedback(status, text(adapter.errorKey(exception)), true);
        }
    }

    private void refreshMembers(Entry group) {
        memberSnapshot.clear();
        loadMembers(group, null);
    }

    private void loadMembers(Entry group, URI page) {
        memberGroup = group;
        membership.setVisible(group != null);
        if (group == null) {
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
            DirectoryList.feedback(memberStatus, DirectoryList.resultMessage(result.entries().isEmpty(), true,
                    result.limitReached(), result.omittedIdentifiers(), this::text), false);
        } catch (RestClientException | OAuth2AuthorizationException exception) {
            if (page == null) {
                members.deselectAll();
                members.setItems();
                memberPages.loaded(null, null);
                previousMembers.setVisible(false);
                nextMembers.setVisible(false);
            }
            DirectoryList.feedback(memberStatus, text(adapter.errorKey(exception)), true);
        }
    }
}
