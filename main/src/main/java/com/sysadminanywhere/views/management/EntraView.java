package com.sysadminanywhere.views.management;

import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.service.EntraGraphService;
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.tabs.Tab;
import com.vaadin.flow.component.tabs.Tabs;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Route;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.MessageSource;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.net.URI;

@Route(EntraView.ROUTE)
@RolesAllowed({"ADMIN", "READER"})
public class EntraView extends VerticalLayout implements HasDynamicTitle {
    public static final String ROUTE = "management/entra";

    private final EntraGraphService graph;
    private final MessageSource messages;
    private final LocaleService locale;
    private final Tab groups;
    private final Tabs tabs;
    private final TextField search = new TextField();
    private final Grid<EntraGraphService.Row> entries = new Grid<>();
    private final Grid<EntraGraphService.Row> members = new Grid<>();
    private final Grid.Column<EntraGraphService.Row> detail;
    private final Span status = new Span();
    private final Span membershipStatus = new Span();
    private final H3 membershipTitle = new H3();
    private final VerticalLayout membership = new VerticalLayout();
    private final Button nextPage;
    private final Button nextMembers;
    private String activeSearch = "";
    private URI next;
    private URI memberNext;

    public EntraView(ObjectProvider<EntraGraphService> services, MessageSource messages, LocaleService locale,
                     AuthenticatedUser user) {
        this.graph = services.getIfAvailable();
        this.messages = messages;
        this.locale = locale;

        groups = new Tab(text("main_layout.groups"));
        tabs = new Tabs(new Tab(text("main_layout.users")), groups);
        Button signOut = new Button(text("freeipa.sign_out"), event -> user.logout());
        HorizontalLayout heading = new HorizontalLayout(tabs, signOut);
        heading.setWidthFull();
        heading.setJustifyContentMode(JustifyContentMode.BETWEEN);

        search.setLabel(text("entra.search_hint"));
        search.setMaxLength(256);
        search.setClearButtonVisible(true);
        Button searchButton = new Button(text("freeipa.search"), event -> search());
        searchButton.addClickShortcut(Key.ENTER);
        nextPage = new Button(text("entra.next_page"), event -> load(next));
        nextPage.setVisible(false);
        var searchBar = new HorizontalLayout(search, searchButton, nextPage);
        searchBar.setAlignItems(Alignment.END);
        searchBar.setFlexGrow(1, search);
        searchBar.setWidthFull();

        entries.addColumn(EntraGraphService.Row::name).setHeader(text("freeipa.name"));
        detail = entries.addColumn(EntraGraphService.Row::detail);
        entries.setHeight("22rem");
        entries.asSingleSelect().addValueChangeListener(event -> loadMembers(event.getValue(), null));
        members.addColumn(EntraGraphService.Row::name).setHeader(text("freeipa.name"));
        members.addColumn(EntraGraphService.Row::detail).setHeader(text("entra.object_type"));
        members.setHeight("16rem");
        nextMembers = new Button(text("entra.next_page"),
                event -> loadMembers(entries.asSingleSelect().getValue(), memberNext));
        nextMembers.setVisible(false);
        membership.add(membershipTitle, membershipStatus, members, nextMembers);
        membership.setVisible(false);
        membership.setPadding(false);
        status.getElement().setAttribute("role", "status");
        membershipStatus.getElement().setAttribute("role", "status");
        tabs.addSelectedChangeListener(event -> {
            search.clear();
            search();
        });
        add(heading, searchBar, status, entries, membership);
        addAttachListener(event -> {
            if (graph != null) search();
        });
    }

    private void search() {
        activeSearch = search.getValue();
        load(null);
    }

    private void load(URI page) {
        boolean groupTab = tabs.getSelectedTab() == groups;
        entries.deselectAll();
        membership.setVisible(false);
        detail.setHeader(text(groupTab ? "freeipa.description" : "entra.sign_in_name"));
        try {
            var result = graph.search(groupTab, activeSearch, page);
            entries.setItems(result.rows());
            next = result.next();
            nextPage.setVisible(next != null);
            status.setText(result.rows().isEmpty() ? text("freeipa.no_results") : "");
        } catch (RestClientException | OAuth2AuthorizationException exception) {
            if (page == null) {
                entries.setItems();
                next = null;
                nextPage.setVisible(false);
            }
            status.setText(error(exception));
        }
    }

    private void loadMembers(EntraGraphService.Row group, URI page) {
        boolean show = tabs.getSelectedTab() == groups && group != null;
        membership.setVisible(show);
        if (!show) return;
        membershipTitle.setText(text("freeipa.members", group.name()));
        try {
            var result = graph.members(group.id(), page);
            members.setItems(result.rows());
            memberNext = result.next();
            nextMembers.setVisible(memberNext != null);
            membershipStatus.setText(result.rows().isEmpty() ? text("freeipa.no_members") : "");
        } catch (RestClientException | OAuth2AuthorizationException exception) {
            if (page == null) {
                members.setItems();
                memberNext = null;
                nextMembers.setVisible(false);
            }
            membershipStatus.setText(error(exception));
        }
    }

    private String error(RuntimeException error) {
        if (error instanceof OAuth2AuthorizationException || error instanceof HttpClientErrorException.Unauthorized) {
            return text("entra.session_expired");
        }
        if (error instanceof HttpClientErrorException.Forbidden) return text("entra.access_denied");
        return text("entra.read_error");
    }

    private String text(String key, Object... args) {
        return messages.getMessage(key, args, locale.getCurrentLocale());
    }

    @Override
    public String getPageTitle() {
        return "Microsoft Entra ID";
    }
}
