package com.sysadminanywhere.views.management;

import com.sysadminanywhere.domain.MenuHelper;
import com.sysadminanywhere.security.UiAuthorization;
import com.sysadminanywhere.service.DirectoryBrowseService.CatalogAdapter;
import com.sysadminanywhere.service.DirectoryBrowseService.EntraCatalog;
import com.sysadminanywhere.service.DirectoryBrowseService.LdapCatalog;
import com.sysadminanywhere.views.management.groups.GroupsView;
import com.sysadminanywhere.views.management.users.UsersView;
import com.vaadin.flow.component.avatar.Avatar;
import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.component.formlayout.FormLayout;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.H5;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.html.ListItem;
import com.vaadin.flow.component.html.UnorderedList;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.oauth2.core.OAuth2AuthorizationException;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;

final class CatalogCard extends VerticalLayout {
    private final CatalogAdapter adapter;
    private final LdapDirectoryActions actions;
    private final boolean groups;
    private final String id;
    private final QueryParameters back;
    private final Function<String, String> labels;
    private final BiFunction<String, String, VerticalLayout> membership;
    private final MenuBar menu = new MenuBar();
    private final Span error = new Span();

    CatalogCard(CatalogAdapter adapter, LdapDirectoryActions actions, boolean groups, String id, QueryParameters back,
                Function<String, String> labels, BiFunction<String, String, VerticalLayout> membership) {
        this.membership = membership;
        this.adapter = adapter;
        this.actions = actions;
        this.groups = groups;
        this.id = id;
        this.back = back;
        this.labels = labels;
        if (adapter instanceof LdapCatalog) {
            menu.setI18n(new MenuBar.MenuBarI18n().setMoreOptions(text("common.more_options")));
        }
        setWidthFull();
        getStyle().set("overflow", "auto");
        error.getElement().setAttribute("role", "alert");
        error.addClassName("directory-load-error");
        reload();
    }

    static String route(boolean groups) {
        return groups ? GroupsView.ROUTE : UsersView.ROUTE;
    }

    MenuBar menu() {
        return menu;
    }

    private String text(String key) {
        return labels.apply(key);
    }

    private void fail(String key) {
        error.setText(text(key));
        error.setVisible(true);
    }

    void reload() {
        removeAll();
        menu.removeAll();
        menu.addItem(text(groups ? "groups_view.title" : "users_view.title"),
                event -> getUI().ifPresent(ui -> ui.navigate(route(groups), back)));
        boolean loaded = loadDetails();
        if (loaded && actions != null && UiAuthorization.isAdmin()) addEditItem();
        MenuHelper.createIconItem(menu, "/icons/refresh.svg", text("common.refresh"), event -> reload());
        if (!loaded) return;
        if (adapter instanceof EntraCatalog cloud && cloud.graph().canEdit(groups)) addEditItem();
        if (!groups && adapter instanceof LdapCatalog ldap && "openldap".equals(ldap.provider())) {
            menu.addItem(text("openldap.password_policy"), event -> actions.openOpenLdapPasswordPolicy(id));
        }
    }

    private void addEditItem() {
        MenuHelper.createIconItem(menu, "/icons/pencil.svg", text("common.edit"), event -> edit());
    }

    private boolean loadDetails() {
        error.setVisible(false);
        add(error);
        if (id.isBlank()) {
            fail("catalog.missing");
            return false;
        }
        try {
            var data = adapter.details(groups, id);
            if (data == null || data.isEmpty()) {
                fail("catalog.missing");
                return false;
            }
            String name = data.getOrDefault("displayName", data.getOrDefault("cn", List.of()))
                    .stream().filter(value -> !value.isBlank()).findFirst().orElse(id);
            add(header(name, data), cardFields(data));
            if (groups) add(membership.apply(id, name));
            if (actions != null) actions.addManagerControls(this, id, data, this::reload);
            return true;
        } catch (RestClientException | OAuth2AuthorizationException ex) {
            fail(adapter.errorKey(ex));
            return false;
        }
    }

    private HorizontalLayout header(String name, Map<String, List<String>> data) {
        var header = new HorizontalLayout();
        header.setWidthFull();
        header.setAlignItems(Alignment.CENTER);
        if (!groups) {
            var avatar = new Avatar(name);
            avatar.setThemeName("xlarge");
            header.add(avatar);
        }
        var heading = new VerticalLayout(new H3(name));
        heading.setPadding(false);
        heading.getStyle().set("min-width", "0").set("overflow-wrap", "anywhere");
        if (groups) {
            for (String description : data.getOrDefault("description", List.of())) {
                if (!description.isBlank()) heading.add(new H5(description));
            }
        }
        if (!name.equals(id)) heading.add(new Span(id));
        header.add(heading);
        return header;
    }

    private void edit() {
        if (actions != null) {
            actions.edit(id, this::reload);
            return;
        }
        if (!(adapter instanceof EntraCatalog cloud) || !cloud.graph().canEdit(groups)) return;
        try {
            var profile = cloud.graph().editable(groups, UUID.fromString(id));
            var saved = DirectoryEditor.afterSave(groups, labels, this::reload);
            EntraEntryEditor.build(cloud, profile, labels, saved).open();
        } catch (AccessDeniedException ex) {
            fail("entra.edit_unavailable");
        } catch (RestClientException | OAuth2AuthorizationException ex) {
            fail(adapter.errorKey(ex));
        }
    }

    private FormLayout cardFields(Map<String, List<String>> attributes) {
        var fields = new FormLayout();
        if (adapter instanceof LdapCatalog ldap && "freeipa".equals(ldap.provider())) {
            var keys = groups
                    ? List.of("cn", "gidnumber", "memberindirect_user",
                            "memberindirect_group", "membermanager_user", "membermanager_group", "memberof_group", "memberofindirect_group")
                    : List.of("cn", "uid", "givenname", "sn", "mail", "telephonenumber", "title", "manager",
                            "uidnumber", "gidnumber", "homedirectory", "loginshell", "memberof_group", "memberofindirect_group");
            for (String key : keys) {
                if (key.startsWith("membermanager_") && UiAuthorization.isAdmin()) continue;
                String label = "freeipa." + (groups ? "group" : "user") + "_detail." + key;
                var values = attributes.getOrDefault(key, List.of());
                if (values.isEmpty()) continue;
                if (key.startsWith("member")) {
                    var items = new UnorderedList();
                    items.getElement().setAttribute("aria-label", text(label));
                    values.forEach(value -> items.add(new ListItem(value)));
                    fields.addFormItem(items, text(label));
                } else {
                    values.forEach(value -> fields.add(field(label, value)));
                }
            }
            return fields;
        }
        for (String attribute : List.of("displayName", "userPrincipalName", "givenName", "surname", "cn", "uid", "sn", "mail", "description", "uidNumber",
                "gidNumber", "homeDirectory", "dn", "objectClass", "id")) {
            if (groups && attribute.equals("description")) continue;
            String label = switch (attribute) {
                case "id" -> "common.id";
                case "userPrincipalName" -> "entra.sign_in_name";
                case "displayName" -> "catalog.display_name";
                case "givenName" -> "catalog.given_name";
                case "surname" -> "catalog.surname";
                case "cn" -> "openldap.common_name";
                case "uid" -> "openldap.uid";
                case "sn" -> "catalog.surname";
                case "mail" -> "catalog.email";
                case "description" -> "common.description";
                case "uidNumber" -> "openldap.uid_number";
                case "gidNumber" -> "openldap.gid_number";
                case "homeDirectory" -> "openldap.home_directory";
                case "dn" -> "openldap.dn";
                default -> "openldap.schema_classes";
            };
            for (String value : attributes.getOrDefault(attribute, List.of())) fields.add(field(label, value));
        }
        return fields;
    }

    private TextField field(String key, String value) {
        var field = new TextField(text(key));
        field.setWidthFull();
        field.setValue(value == null || value.isBlank() ? text("catalog.unknown") : value);
        field.setReadOnly(true);
        return field;
    }

}
