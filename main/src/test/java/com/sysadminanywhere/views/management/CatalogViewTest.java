package com.sysadminanywhere.views.management;

import com.sysadminanywhere.client.directory.LdapCatalogClient;
import com.sysadminanywhere.common.directory.DirectoryProvider;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult.Entry;
import com.sysadminanywhere.common.directory.dto.DirectorySearchResult;
import com.sysadminanywhere.config.I18nConfiguration;
import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.service.DirectoryBrowseService;
import com.sysadminanywhere.service.EntraGraphService;
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.avatar.Avatar;
import com.vaadin.flow.component.html.H5;
import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.Location;
import com.vaadin.flow.server.VaadinSession;
import com.vaadin.flow.data.provider.SortDirection;
import com.vaadin.flow.component.combobox.ComboBox;
import com.sysadminanywhere.service.UsersService;
import com.sysadminanywhere.service.GroupsService;
import com.sysadminanywhere.service.SettingsService;
import com.sysadminanywhere.views.management.groups.GroupsView;
import com.sysadminanywhere.views.management.groups.GroupDetailsView;
import com.sysadminanywhere.views.management.users.UserDetailsView;
import com.sysadminanywhere.views.management.users.UsersView;
import com.vaadin.flow.component.textfield.TextField;
import java.util.Map;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Span;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.client.HttpClientErrorException;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CatalogViewTest {
    @AfterEach
    void clearAuthentication() {
        SecurityContextHolder.clearContext();
    }

    @ParameterizedTest
    @EnumSource(DirectoryProvider.class)
    void selectedProviderControlsAvailableViewsAndBulkMenu(DirectoryProvider provider) {
        @SuppressWarnings("unchecked")
        ObjectProvider<EntraGraphService> graph = mock(ObjectProvider.class);
        when(graph.getObject()).thenReturn(mock(EntraGraphService.class));
        var adapter = new DirectoryBrowseService(provider, null, null, mock(LdapCatalogClient.class), graph).catalog();
        if (provider == DirectoryProvider.AD) {
            assertNull(adapter);
            verify(graph, never()).getObject();
            return;
        }
        var locale = mock(LocaleService.class);
        var messages = new I18nConfiguration(locale).messageSource();
        for (Locale language : List.of(Locale.ENGLISH, Locale.forLanguageTag("ru"))) {
            when(locale.getCurrentLocale()).thenReturn(language);
            for (boolean admin : List.of(false, true)) {
                SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                        "test", null, AuthorityUtils.createAuthorityList(admin ? "ROLE_ADMIN" : "ROLE_READER")));
                for (boolean groups : List.of(false, true)) {
                    var view = new CatalogListController(groups, adapter, mock(AuthenticatedUser.class), messages, locale);
                    assertEquals(admin && !groups && provider != DirectoryProvider.ENTRA_ID ? 2 : 1,
                            view.menu().getItems().size());
                    String title = messages.getMessage("common.details", null, language);
                    var button = children(view.list()).filter(Button.class::isInstance).map(Button.class::cast)
                            .filter(b -> title.equals(b.getText())).findFirst().orElseThrow();
                    assertFalse(button.isEnabled());
                    var grid = children(view.list()).filter(Grid.class::isInstance).map(Grid.class::cast)
                            .findFirst().orElseThrow();
                    assertNotNull(grid.asSingleSelect());
                }
            }
        }
    }

    private static DirectoryList list(boolean groups, DirectoryBrowseService.CatalogAdapter adapter) {
        var locale = mock(LocaleService.class);
        var messages = new I18nConfiguration(locale).messageSource();
        when(locale.getCurrentLocale()).thenReturn(Locale.ENGLISH);
        return new CatalogListController(groups, adapter, mock(AuthenticatedUser.class), messages, locale).list();
    }

    private static Button button(Component view, String name) {
        return children(view).filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> name.equals(b.getText())).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private static Grid<Entry> grid(Component view, int index) {
        return (Grid<Entry>) children(view).filter(Grid.class::isInstance).skip(index).findFirst().orElseThrow();
    }

    @Test
    void graphNavigationUsesIdsAndClearsSelectionEvenForIdenticalDisplayNames() {
        var graph = mock(EntraGraphService.class);
        @SuppressWarnings("unchecked")
        ObjectProvider<EntraGraphService> services = mock(ObjectProvider.class);
        when(services.getObject()).thenReturn(graph);
        var adapter = new DirectoryBrowseService(DirectoryProvider.ENTRA_ID, null, null, null, services).catalog();
        var next = URI.create("https://graph.microsoft.com/v1.0/users?$skiptoken=second");
        when(graph.search(false, "", null)).thenReturn(new EntraGraphService.Page(
                List.of(new EntraGraphService.Row("id-1", "Alex", "one@example.test")), next));
        when(graph.search(false, "", next)).thenReturn(new EntraGraphService.Page(
                List.of(new EntraGraphService.Row("id-2", "Alex", "two@example.test")), null));
        var view = list(false, adapter);
        var users = grid(view, 0);
        button(view, "Search").click();
        users.select(users.getListDataView().getItem(0));
        assertTrue(button(view, "Details").isEnabled());
        button(view, "Next page").click();
        assertEquals("id-2", users.getListDataView().getItem(0).name());
        assertFalse(button(view, "Details").isEnabled());
        assertFalse(button(view, "Next page").isVisible());
        button(view, "Previous page").click();
        assertEquals("id-1", users.getListDataView().getItem(0).name());
        assertFalse(button(view, "Previous page").isVisible());
    }

    @ParameterizedTest
    @EnumSource(value = DirectoryProvider.class, names = {"OPENLDAP", "FREEIPA"})
    void deniedGroupDoesNotShowMembersFromPreviousGroup(DirectoryProvider provider) {
        String key = provider.name().toLowerCase(Locale.ROOT);
        var client = mock(LdapCatalogClient.class);
        var visible = new Entry("visible", "First", "", null);
        var restricted = new Entry("restricted", "Second", "", null);
        when(client.groups(key, "", 1000)).thenReturn(new DirectorySearchResult(List.of(visible, restricted), true));
        when(client.members(key, "visible")).thenReturn(List.of("alice"));
        when(client.members(key, "restricted")).thenThrow(HttpClientErrorException.create(
                HttpStatus.FORBIDDEN, "", HttpHeaders.EMPTY, null, null));
        var view = list(true, new DirectoryBrowseService.LdapCatalog(client, key));
        button(view, "Search").click();
        assertTrue(children(view).filter(Span.class::isInstance).map(Span.class::cast)
                .anyMatch(span -> span.getText().contains("Refine")));
        var groups = grid(view, 0);
        groups.select(visible);
        assertEquals("alice", grid(view, 1).getListDataView().getItem(0).name());
        groups.select(restricted);
        assertEquals(0, grid(view, 1).getListDataView().getItemCount());
        assertTrue(children(view).filter(Span.class::isInstance).map(Span.class::cast)
                .anyMatch(span -> span.getText().startsWith("Access denied")));
        button(view, "Search").click();
        assertTrue(groups.getSelectedItems().isEmpty());
    }

    @Test
    void ldapPagingKeepsOneSearchSnapshotAndRefreshesOnNewQuery() {
        var client = mock(LdapCatalogClient.class);
        var rows = java.util.stream.IntStream.range(0, 201)
                .mapToObj(i -> new Entry("login" + i, "Alex", "", null)).toList();
        when(client.users("openldap", "", 1000)).thenReturn(new DirectorySearchResult(rows, false),
                new DirectorySearchResult(List.of(), false));
        var view = list(false, new DirectoryBrowseService.LdapCatalog(client, "openldap"));
        var users = grid(view, 0);
        button(view, "Search").click();
        assertEquals(100, users.getListDataView().getItemCount());
        users.select(rows.getFirst());
        button(view, "Next page").click();
        assertTrue(users.getSelectedItems().isEmpty());
        assertEquals("login100", users.getListDataView().getItem(0).name());
        button(view, "Next page").click();
        assertEquals(1, users.getListDataView().getItemCount());
        assertFalse(button(view, "Next page").isVisible());
        button(view, "Previous page").click();
        assertEquals("login100", users.getListDataView().getItem(0).name());
        verify(client).users("openldap", "", 1000);
        button(view, "Search").click();
        assertEquals(0, users.getListDataView().getItemCount());
        assertFalse(button(view, "Previous page").isVisible());
        assertFalse(button(view, "Next page").isVisible());
    }

    @Test
    void openLdapCardUsesFreshReadAndDoesNotMaskPartialSearchAfterDenial() {
        var client = mock(LdapCatalogClient.class);
        var row = new Entry("sam", "Sam", "old@example.test", null);
        when(client.users("openldap", "", 1000)).thenReturn(new DirectorySearchResult(List.of(row), true));
        when(client.openLdapCard("sam", false)).thenThrow(HttpClientErrorException.create(
                HttpStatus.FORBIDDEN, "", HttpHeaders.EMPTY, null, null));
        var locale = mock(LocaleService.class);
        when(locale.getCurrentLocale()).thenReturn(Locale.ENGLISH);
        var controller = new CatalogListController(false, new DirectoryBrowseService.LdapCatalog(client, "openldap"),
                mock(AuthenticatedUser.class), new I18nConfiguration(locale).messageSource(), locale);
        var view = controller.list();
        button(view, "Search").click();
        grid(view, 0).select(row);
        var card = controller.content(QueryParameters.simple(Map.of("details", row.name())));
        verify(client).openLdapCard("sam", false);
        assertTrue(children(card).filter(Span.class::isInstance).map(Span.class::cast)
                .anyMatch(span -> span.isVisible() && span.getText().startsWith("Access denied")));
        var messages = children(view).filter(Span.class::isInstance).map(Span.class::cast)
                .filter(Span::isVisible).map(Span::getText).toList();
        assertTrue(messages.stream().anyMatch(value -> value.contains("Refine")));
    }

    @Test
    void cardPreservesMultipleValuesAndOnlyDisplaysReadOnlyKnownFields() {
        var locale = mock(LocaleService.class);
        when(locale.getCurrentLocale()).thenReturn(Locale.ENGLISH);
        var adapter = new DirectoryBrowseService.LdapCatalog(mock(LdapCatalogClient.class), "openldap");
        var controller = new CatalogListController(false, adapter, mock(AuthenticatedUser.class),
                new I18nConfiguration(locale).messageSource(), locale);
        when(adapter.client().openLdapCard("sam", false)).thenReturn(Map.of("mail", List.of("a", "b"),
                "userPassword", List.of("excluded"), "gidNumber", List.of("52")));
        var layout = controller.content(QueryParameters.simple(Map.of("details", "sam")));
        var fields = children(layout).filter(TextField.class::isInstance).map(TextField.class::cast).toList();
        assertEquals(List.of("a", "b", "52"), fields.stream().map(field -> field.getValue()).toList());
        assertTrue(fields.stream().allMatch(field -> field.isReadOnly()));
    }

    @ParameterizedTest
    @EnumSource(value = DirectoryProvider.class, mode = EnumSource.Mode.EXCLUDE, names = "AD")
    void cardsReloadByIdAndClearStaleDataOnMissingEntry(DirectoryProvider provider) {
        var client = mock(LdapCatalogClient.class);
        var graph = mock(EntraGraphService.class);
        var locale = mock(LocaleService.class);
        when(locale.getCurrentLocale()).thenReturn(Locale.ENGLISH);
        String id = "218683df-17af-422a-a388-71d78cb95faa";
        for (boolean group : List.of(false, true)) {
            if (group) when(graph.members(id, null)).thenReturn(new EntraGraphService.Page(List.of(), null));
            var profile = Map.of("cn", List.of("Lab"), "mail", List.of("one", "two"),
                    "description", List.of("Team", "Second"));
            var adapter = switch (provider) {
                case FREEIPA -> {
                    if (group) when(client.freeIpaGroupDetails(id)).thenReturn(profile, Map.of());
                    else when(client.freeIpaUserDetails(id)).thenReturn(profile, Map.of());
                    yield new DirectoryBrowseService.LdapCatalog(client, "freeipa");
                }
                case OPENLDAP -> {
                    when(client.openLdapCard(id, group)).thenReturn(profile, Map.of());
                    yield new DirectoryBrowseService.LdapCatalog(client, "openldap");
                }
                case ENTRA_ID -> {
                    when(graph.details(group, id)).thenReturn(Map.of("displayName", List.of("Lab"), "description", List.of("Team", "Second")), Map.of());
                    yield new DirectoryBrowseService.EntraCatalog(graph);
                }
                default -> throw new AssertionError();
            };
            var controller = new CatalogListController(group, adapter, mock(AuthenticatedUser.class),
                    new I18nConfiguration(locale).messageSource(), locale);
            var card = (CatalogCard) controller.content(QueryParameters.simple(Map.of("details", id)));
            assertTrue(controller.showingCard());
            assertEquals(2, controller.menu().getItems().size());
            assertTrue(children(card).anyMatch(TextField.class::isInstance));
            assertEquals(!group, children(card).anyMatch(Avatar.class::isInstance));
            assertEquals(group ? List.of("Team", "Second") : List.of(), children(card)
                    .filter(H5.class::isInstance).map(H5.class::cast).map(H5::getText).toList());
            assertEquals(group, children(card).anyMatch(Grid.class::isInstance));
            card.reload();
            assertFalse(children(card).anyMatch(Grid.class::isInstance));
            assertFalse(children(card).anyMatch(H5.class::isInstance));
            assertFalse(children(card).anyMatch(TextField.class::isInstance));
            assertSame(controller.list(), controller.content(QueryParameters.empty()));
            assertFalse(controller.showingCard());
        }
    }

    @Test
    void freeIpaMembershipsUseSeparateListsForDirectAndIndirectGroups() {
        var client = mock(LdapCatalogClient.class);
        when(client.freeIpaUserDetails("sam")).thenReturn(Map.of(
                "memberof_group", List.of("one", "two"), "memberofindirect_group", List.of("parent")));
        var locale = mock(LocaleService.class);
        when(locale.getCurrentLocale()).thenReturn(Locale.ENGLISH);
        var controller = new CatalogListController(false, new DirectoryBrowseService.LdapCatalog(client, "freeipa"),
                mock(AuthenticatedUser.class), new I18nConfiguration(locale).messageSource(), locale);
        var card = controller.content(QueryParameters.simple(Map.of("details", "sam")));
        var lists = children(card).filter(item -> item.getElement().getTag().equals("ul")).toList();
        assertEquals(List.of("Direct groups", "Indirect groups"), lists.stream()
                .map(item -> item.getElement().getAttribute("aria-label")).toList());
        assertEquals(List.of("one", "two", "parent"), lists.stream().flatMap(Component::getChildren)
                .map(item -> item.getElement().getText()).toList());
    }

    @Test
    void returnUsesFreshSortedSnapshotAndNeverSelectsAnotherEntry() {
        var client = mock(LdapCatalogClient.class);
        var rows = java.util.stream.IntStream.range(0, 215)
                .mapToObj(i -> new Entry("name%03d".formatted(i), "Display", "", null)).toList();
        when(client.users("openldap", "name", 1000)).thenReturn(new DirectorySearchResult(rows, false),
                new DirectorySearchResult(rows.subList(120, 215), false));
        var locale = mock(LocaleService.class);
        when(locale.getCurrentLocale()).thenReturn(Locale.ENGLISH);
        var controller = new CatalogListController(false, new DirectoryBrowseService.LdapCatalog(client, "openldap"),
                mock(AuthenticatedUser.class), new I18nConfiguration(locale).messageSource(), locale);
        var view = controller.list();
        var users = grid(view, 0);
        var state = new DirectoryReturn("openldap", "management/users", "name", "draft", null, null,
                "name", com.vaadin.flow.data.provider.SortDirection.DESCENDING, 1, "name007");
        controller.restore(state);
        assertEquals("name014", users.getListDataView().getItem(0).name());
        assertEquals("name007", users.asSingleSelect().getValue().name());
        assertEquals("draft", children(view).filter(TextField.class::isInstance)
                .map(TextField.class::cast).findFirst().orElseThrow().getValue());
        button(view, "Previous page").click();
        assertEquals("name114", users.getListDataView().getItem(0).name());
        controller.restore(state);
        assertTrue(users.getSelectedItems().isEmpty());
        assertFalse(button(view, "Previous page").isVisible());
        assertEquals(95, users.getListDataView().getItemCount());
    }

    @Test
    void returnKeysAreBoundedAndIsolatedByListAndProvider() {
        var history = new DirectoryReturn.History();
        var state = new DirectoryReturn("freeipa", "management/groups", "filter", "filter", null, null,
                null, null, 2, "staff");
        var key = history.save(state);
        assertSame(state, history.find(key, "freeipa", "management/groups"));
        assertNull(history.find(key, "openldap", "management/groups"));
        assertNull(history.find(key, "freeipa", "management/users"));
        var params = DirectoryReturn.listParameters(DirectoryReturn.cardParameters(key, "staff"));
        assertEquals(Map.of("list", List.of(key)), params.getParameters());
        for (int i = 0; i < 32; i++) history.save(state);
        assertNull(history.find(key, "freeipa", "management/groups"));
    }

    @Test
    void activeDirectoryViewsRestoreNameAvailabilityAndDescriptionOrder() {
        var locale = mock(LocaleService.class);
        when(locale.getCurrentLocale()).thenReturn(Locale.ENGLISH);
        var messages = new I18nConfiguration(locale).messageSource();
        var user = mock(AuthenticatedUser.class);
        var groups = mock(GroupsService.class);
        var browsing = mock(DirectoryBrowseService.class);
        var session = mock(VaadinSession.class);
        var history = new DirectoryReturn.History();
        when(session.getAttribute(DirectoryReturn.History.class)).thenReturn(history);
        var previous = VaadinSession.getCurrent();
        try {
            for (boolean group : List.of(false, true)) {
                Component page = group ? new GroupsView(groups, messages, locale, user, browsing)
                        : new UsersView(mock(UsersService.class), groups, user, mock(SettingsService.class),
                                messages, locale, browsing);
                String route = CatalogCard.route(group);
                String filter = messages.getMessage(group ? "groups_view.global_security" : "common.disabled",
                        null, Locale.ENGLISH);
                var state = new DirectoryReturn("AD", route, "(cn=Al*)", "Al", filter, null,
                        "description", SortDirection.DESCENDING, 121, "Alice");
                var event = mock(BeforeEnterEvent.class);
                when(event.getLocation()).thenReturn(new Location(route,
                        QueryParameters.simple(Map.of("list", history.save(state)))));
                VaadinSession.setCurrent(session);
                ((BeforeEnterObserver) page).beforeEnter(event);
                VaadinSession.setCurrent(previous);
                assertEquals("Al", children(page).filter(TextField.class::isInstance)
                        .map(TextField.class::cast).findFirst().orElseThrow().getValue());
                assertEquals(filter, children(page).filter(ComboBox.class::isInstance)
                        .map(ComboBox.class::cast).findFirst().orElseThrow().getValue());
                var order = grid(page, 0).getSortOrder().getFirst();
                assertEquals("description", order.getSorted().getKey());
                assertEquals(SortDirection.DESCENDING, order.getDirection());
            }
        } finally {
            VaadinSession.setCurrent(previous);
        }
    }

    @Test
    void activeDirectoryReaderOnlyGetsReturnActionOnCards() {
        var locale = mock(LocaleService.class);
        when(locale.getCurrentLocale()).thenReturn(Locale.ENGLISH);
        var messages = new I18nConfiguration(locale).messageSource();
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "test", null, AuthorityUtils.createAuthorityList("ROLE_READER")));
        var user = new UserDetailsView(mock(UsersService.class), messages, locale);
        var group = new GroupDetailsView(mock(GroupsService.class), messages, locale);
        assertEquals(List.of("Users"), user.getMenu().getItems().stream().map(item -> item.getText()).toList());
        assertEquals(List.of("Groups"), group.getMenu().getItems().stream().map(item -> item.getText()).toList());
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                "test", null, AuthorityUtils.createAuthorityList("ROLE_ADMIN")));
        assertTrue(user.getMenu().getItems().size() > 1);
        assertTrue(group.getMenu().getItems().size() > 1);
    }

    private static Stream<Component> children(Component parent) {
        return Stream.concat(Stream.of(parent), parent.getChildren().flatMap(CatalogViewTest::children));
    }
}
