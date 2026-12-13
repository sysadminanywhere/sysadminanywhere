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
        var view = list(false, new DirectoryBrowseService.LdapCatalog(client, "openldap"));
        button(view, "Search").click();
        grid(view, 0).select(row);
        button(view, "Details").click();
        verify(client).openLdapCard("sam", false);
        var messages = children(view).filter(Span.class::isInstance).map(Span.class::cast)
                .filter(Span::isVisible).map(Span::getText).toList();
        assertTrue(messages.stream().anyMatch(value -> value.startsWith("Access denied")));
        assertTrue(messages.stream().anyMatch(value -> value.contains("Refine")));
    }

    @Test
    void cardPreservesMultipleValuesAndOnlyDisplaysReadOnlyKnownFields() {
        var locale = mock(LocaleService.class);
        when(locale.getCurrentLocale()).thenReturn(Locale.ENGLISH);
        var adapter = new DirectoryBrowseService.LdapCatalog(mock(LdapCatalogClient.class), "openldap");
        var controller = new CatalogListController(false, adapter, mock(AuthenticatedUser.class),
                new I18nConfiguration(locale).messageSource(), locale);
        var layout = controller.cardFields(java.util.Map.of("mail", List.of("a", "b"),
                "userPassword", List.of("excluded"), "gidNumber", List.of("52")));
        var fields = layout.getChildren().map(com.vaadin.flow.component.textfield.TextField.class::cast).toList();
        assertEquals(List.of("a", "b", "52"), fields.stream().map(field -> field.getValue()).toList());
        assertTrue(fields.stream().allMatch(field -> field.isReadOnly()));
    }

    private static Stream<Component> children(Component parent) {
        return Stream.concat(Stream.of(parent), parent.getChildren().flatMap(CatalogViewTest::children));
    }
}
