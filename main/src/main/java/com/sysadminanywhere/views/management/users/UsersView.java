package com.sysadminanywhere.views.management.users;

import com.sysadminanywhere.common.directory.model.UserEntry;
import com.sysadminanywhere.common.directory.model.GroupEntry;
import com.sysadminanywhere.common.directory.dto.BulkOperationResult;
import com.sysadminanywhere.control.MenuControl;
import com.sysadminanywhere.security.UiAuthorization;
import com.sysadminanywhere.domain.MenuHelper;
import com.sysadminanywhere.model.Settings;
import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.service.SettingsService;
import com.sysadminanywhere.service.UsersService;
import com.sysadminanywhere.service.DirectoryBrowseService;
import com.sysadminanywhere.views.management.CatalogListController;
import com.sysadminanywhere.views.management.DirectoryList;
import com.sysadminanywhere.views.management.DirectoryReturn;
import com.sysadminanywhere.service.GroupsService;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.dependency.Uses;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.contextmenu.MenuItem;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouteAlias;
import com.vaadin.flow.spring.data.VaadinSpringDataHelpers;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.context.MessageSource;
import org.springframework.data.domain.PageRequest;

import java.util.List;


@RolesAllowed({"ADMIN", "READER"})
@Route(UsersView.ROUTE)
@RouteAlias("management/entra")
@RouteAlias("management/freeipa")
@RouteAlias("management/openldap")
@Uses(Icon.class)
@Uses(Upload.class)
public class UsersView extends Div implements MenuControl, HasDynamicTitle, BeforeEnterObserver {
    public static final String ROUTE = "management/users";

    private final Span directoryError = new Span();
    private Grid<UserEntry> grid;

    private final Filters filters;
    private String appliedFilter = "";
    private final UsersService usersService;
    private final GroupsService groupsService;
    private final MessageSource messageSource;
    private final LocaleService localeService;

    private final AuthenticatedUser authenticatedUser;
    private final SettingsService settingsService;
    private final DirectoryBrowseService browsing;
    private final CatalogListController catalog;

    private Settings settings;

    public UsersView(UsersService usersService, GroupsService groupsService, AuthenticatedUser authenticatedUser,
                     SettingsService settingsService, MessageSource messageSource, LocaleService localeService,
                     DirectoryBrowseService browsing) {
        this.usersService = usersService;
        this.groupsService = groupsService;
        this.settingsService = settingsService;
        this.authenticatedUser = authenticatedUser;
        this.messageSource = messageSource;
        this.localeService = localeService;
        this.browsing = browsing;

        setSizeFull();
        addClassNames("gridwith-filters-view");

        if (browsing.catalog() != null) {
            catalog = new CatalogListController(false, browsing.catalog(), authenticatedUser, messageSource, localeService);
            filters = null;
            return;
        }
        catalog = null;
        filters = new Filters(() -> refreshGrid(), usersService, authenticatedUser, settingsService, messageSource, localeService);
        filters.enableFieldSearch();
        directoryError.addClassName("directory-load-error");
        directoryError.setVisible(false);
        add(new DirectoryList(getMessage("common.filters"), filters, directoryError, createGrid()));
    }

    private String getMessage(String key) {
        return messageSource.getMessage(key, null, localeService.getCurrentLocale());
    }

    private String getMessage(String key, Object... arguments) {
        return messageSource.getMessage(key, arguments, localeService.getCurrentLocale());
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        if (catalog == null) {
            var state = DirectoryReturn.find(event.getLocation().getQueryParameters(), "AD", ROUTE);
            if (state != null) {
                appliedFilter = state.query();
                filters.nameField().setValue(state.draft());
                filters.availability.setValue(state.availability());
                filters.setAiFilter(state.aiFilter());
                state.restoreSort(grid);
                grid.addAttachListener(attach -> {
                    grid.getLazyDataView().setItemCountEstimate(state.position() + 2 * grid.getPageSize());
                    state.focus(grid, state.position());
                });
            }
            return;
        }
        removeAll();
        add(catalog.content(event.getLocation().getQueryParameters()));
    }

    @Override
    public MenuBar getMenu() {
        if (catalog != null) return catalog.menu();
        MenuBar menuBar = new MenuBar();
        menuBar.setI18n(new MenuBar.MenuBarI18n().setMoreOptions(getMessage("common.more_options")));

        MenuHelper.createIconItem(menuBar, "/icons/refresh.svg", getMessage("common.refresh"), menuItemClickEvent -> {
            refreshGrid();
        });

        if (!UiAuthorization.isAdmin()) return menuBar;
        MenuHelper.createIconItem(menuBar, "/icons/plus.svg", getMessage("common.new"), event -> {
            addDialog(this::refreshGrid).open();
        });

        MenuHelper.createIconItem(menuBar, "/icons/import.svg", getMessage("common.import"), event -> {
            importDialog(this::refreshGrid).open();
        });

        MenuItem actions = menuBar.addItem(getMessage("common.actions"));
        actions.getSubMenu().addItem(getMessage("users_view.bulk_enable"), event -> confirmBulkAccountState(false));
        actions.getSubMenu().addItem(getMessage("users_view.bulk_disable"), event -> confirmBulkAccountState(true));
        actions.getSubMenu().addItem(getMessage("bulk.add_to_group"), event -> confirmBulkGroupMembership(false));
        actions.getSubMenu().addItem(getMessage("bulk.remove_from_group"), event -> confirmBulkGroupMembership(true));
        actions.getSubMenu().addItem(getMessage("common.delete"), event -> confirmBulkDelete());

        return menuBar;
    }

    private Dialog addDialog(Runnable onSearch) {
        return new AddUserDialog(usersService, messageSource, localeService, authenticatedUser, settingsService, onSearch);
    }

    private Dialog importDialog(Runnable onSearch) {
        return new ImportUserDialog(usersService, messageSource, localeService, onSearch);
    }

    public static class Filters extends DirectoryList.Filters {

        private final UsersService usersService;
        private final MessageSource messageSource;
        private final LocaleService localeService;

        private final AuthenticatedUser authenticatedUser;
        private final SettingsService settingsService;

        private Settings settings;

        private final ComboBox<String> availability;

        public Filters(Runnable onSearch, UsersService usersService, AuthenticatedUser authenticatedUser, SettingsService settingsService, MessageSource messageSource, LocaleService localeService) {
            super(messageSource.getMessage("common.cn", null, localeService.getCurrentLocale()),
                    messageSource.getMessage("common.reset", null, localeService.getCurrentLocale()),
                    messageSource.getMessage("common.search", null, localeService.getCurrentLocale()), onSearch);
            this.usersService = usersService;
            this.settingsService = settingsService;
            this.authenticatedUser = authenticatedUser;
            this.messageSource = messageSource;
            this.localeService = localeService;

            this.availability = new ComboBox<>(getMessage("common.filters"));
            availability.setItems(getMessage("common.all"), getMessage("common.disabled"), getMessage("common.locked"), getMessage("common.expired"), getMessage("common.never_expires"));
            availability.setValue(getMessage("common.all"));

            addFilter(availability);
        }

        @Override
        protected void resetAdditionalFilters() {
            availability.setValue(getMessage("common.all"));
            setAiFilter(null);
        }

        private String aiFilter;

        private void setAiFilter(String filter) {
            this.aiFilter = filter;
        }

        private String getMessage(String key) {
            return messageSource.getMessage(key, null, localeService.getCurrentLocale());
        }

        public String getFilters() {
            String searchFilters = "";

            // Use AI filter if available
            if (aiFilter != null && !aiFilter.isBlank()) {
                return aiFilter;
            }

            if (!cn.isEmpty()) {
                searchFilters += "(cn=" + cn.getValue() + "*)";
            }
            if (!availability.isEmpty()) {
                if (availability.getValue().equalsIgnoreCase(getMessage("common.disabled")))
                    searchFilters += "(userAccountControl:1.2.840.113556.1.4.803:=2)";
                if (availability.getValue().equalsIgnoreCase(getMessage("common.locked")))
                    searchFilters += "(lockoutTime>=1)";
                if (availability.getValue().equalsIgnoreCase(getMessage("common.expired")))
                    searchFilters += "(accountExpires<=127818648000000000)";
                if (availability.getValue().equalsIgnoreCase(getMessage("common.never_expires")))
                    searchFilters += "(userAccountControl:1.2.840.113556.1.4.803:=65536)";
            }

            return searchFilters;
        }

    }

    private Component createGrid() {
        grid = new Grid<>(UserEntry.class, false);
        DirectoryList.configureSelection(grid);
        DirectoryList.enableKeyboardOpen(grid);
        DirectoryList.configureGrid(grid, false, getMessage("common.cn"), UserEntry::getCn, UserEntry::isDisabled);
        grid.addColumn(row -> DirectoryList.valueOrUnknown(row.getDescription(), getMessage("catalog.unknown")))
                .setKey("description").setSortProperty("description").setHeader(getMessage("common.description")).setAutoWidth(true);

        var positions = new java.util.WeakHashMap<UserEntry, Integer>();
        grid.addItemClickListener(item -> {
            grid.getUI().ifPresent(ui -> {
                String name = item.getItem().getCn();
                String key = DirectoryReturn.capture(grid, "AD", ROUTE, appliedFilter, filters.nameField().getValue(),
                        filters.availability.getValue(), filters.aiFilter,
                        positions.getOrDefault(item.getItem(), 0), name).remember(ui);
                String segment = org.springframework.web.util.UriUtils.encodePathSegment(name, java.nio.charset.StandardCharsets.UTF_8);
                ui.navigate(ROUTE + "/" + segment + "/details", DirectoryReturn.listParameters(key));
            });
        });

        grid.setItems(query -> {
            try {
                var page = browsing.activeDirectory().users(
                        PageRequest.of(query.getPage(), query.getPageSize(), VaadinSpringDataHelpers.toSpringDataSort(query)),
                        appliedFilter);
                var rows = DirectoryList.identified(page.getContent(), UserEntry::getCn);
                DirectoryList.feedback(directoryError, DirectoryList.resultMessage(
                        query.getOffset() == 0 && rows.isEmpty(), false, false,
                        rows.size() != page.getNumberOfElements(), this::getMessage), false);
                for (int i = 0; i < rows.size(); i++) positions.put(rows.get(i), query.getOffset() + i);
                return rows.stream();
            } catch (RuntimeException exception) {
                org.slf4j.LoggerFactory.getLogger(getClass()).warn("Directory load failed", exception);
                DirectoryList.feedback(directoryError, getMessage(
                        DirectoryBrowseService.directoryErrorKey(exception, "directory.unavailable")), true);
                return java.util.stream.Stream.empty();
            }
        });

        return grid;
    }

    private void refreshGrid() {
        String query = filters.getFilters();
        if (!query.equals(appliedFilter)) {
            grid.deselectAll();
            appliedFilter = query;
            grid.scrollToStart();
        }
        grid.getDataProvider().refreshAll();
    }

    private void confirmBulkAccountState(boolean disabled) {
        if (grid == null || grid.getSelectedItems().isEmpty()) {
            Notification.show(getMessage("users_view.bulk_no_selection"));
            return;
        }

        int selectedCount = grid.getSelectedItems().size();
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(getMessage(disabled ? "users_view.bulk_disable" : "users_view.bulk_enable"));
        dialog.add(new H3(getMessage("users_view.bulk_confirm_title")));
        dialog.add(new Paragraph(getMessage("users_view.bulk_confirm_text", new Object[]{selectedCount})));

        Button cancel = new Button(getMessage("common.cancel"), event -> dialog.close());
        Button confirm = new Button(getMessage("common.execute"), event -> {
            try {
                BulkOperationResult result = usersService.bulkChangeAccountStatus(
                        new java.util.ArrayList<>(grid.getSelectedItems()), disabled);
                int updated = result == null ? 0 : result.getUpdated();
                int failed = result == null || result.getFailures() == null ? selectedCount : result.getFailures().size();
                grid.deselectAll();
                refreshGrid();
                Notification notification;
                if (failed == 0) {
                    notification = Notification.show(
                            getMessage("users_view.bulk_success", new Object[]{updated}));
                    notification.addThemeVariants(NotificationVariant.LUMO_SUCCESS);
                } else {
                    notification = Notification.show(
                            getMessage("users_view.bulk_error", new Object[]{updated}));
                    notification.addThemeVariants(NotificationVariant.LUMO_ERROR);
                }
            } catch (Exception exception) {
                Notification notification = Notification.show(
                        getMessage("users_view.bulk_error", new Object[]{0}));
                notification.addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
            dialog.close();
        });
        confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(cancel, confirm);
        dialog.open();
    }

    private void confirmBulkDelete() {
        if (grid == null || grid.getSelectedItems().isEmpty()) {
            Notification.show(getMessage("bulk.no_selection"));
            return;
        }
        int selectedCount = grid.getSelectedItems().size();
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(getMessage("common.delete"));
        dialog.add(new Paragraph(getMessage("bulk.delete_confirm_text", selectedCount)));
        Button cancel = new Button(getMessage("common.cancel"), event -> dialog.close());
        Button confirm = new Button(getMessage("common.execute"), event -> {
            try {
                BulkOperationResult result = usersService.bulkDelete(new java.util.ArrayList<>(grid.getSelectedItems()));
                int updated = result == null ? 0 : result.getUpdated();
                int failed = result == null || result.getFailures() == null ? selectedCount : result.getFailures().size();
                grid.deselectAll();
                refreshGrid();
                Notification notification = Notification.show(getMessage(failed == 0 ? "bulk.success" : "bulk.error", updated));
                notification.addThemeVariants(failed == 0 ? NotificationVariant.LUMO_SUCCESS : NotificationVariant.LUMO_ERROR);
            } catch (Exception exception) {
                Notification notification = Notification.show(getMessage("bulk.error", 0));
                notification.addThemeVariants(NotificationVariant.LUMO_ERROR);
            }
            dialog.close();
        });
        confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
        dialog.getFooter().add(cancel, confirm);
        dialog.open();
    }

    private void confirmBulkGroupMembership(boolean remove) {
        if (grid == null || grid.getSelectedItems().isEmpty()) {
            Notification.show(getMessage("bulk.no_selection"));
            return;
        }
        ComboBox<GroupEntry> groups = new ComboBox<>(getMessage("bulk.group_label"));
        groups.setWidthFull();
        List<GroupEntry> availableGroups = groupsService.getAll("", "cn", "distinguishedName");
        groups.setItems(availableGroups == null ? java.util.List.of() : availableGroups);
        groups.setItemLabelGenerator(group -> group.getCn() + " (" + group.getDistinguishedName() + ")");
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(getMessage(remove ? "bulk.remove_from_group" : "bulk.add_to_group"));
        dialog.add(new Paragraph(getMessage("bulk.group_confirm_text", grid.getSelectedItems().size())));
        dialog.add(new Paragraph(getMessage("bulk.preview", grid.getSelectedItems().stream()
                .map(UserEntry::getCn).limit(20).collect(java.util.stream.Collectors.joining(", ")))));
        dialog.add(groups);
        Button cancel = new Button(getMessage("common.cancel"), event -> dialog.close());
        Button confirm = new Button(getMessage("common.execute"), event -> {
            if (groups.getValue() == null) {
                Notification.show(getMessage("bulk.group_required"));
                return;
            }
            List<String> dns = grid.getSelectedItems().stream().map(UserEntry::getDistinguishedName)
                    .filter(name -> name != null && !name.isBlank()).toList();
            BulkOperationResult result = usersService.getLdapService().bulkChangeMembers(
                    dns, groups.getValue().getDistinguishedName(), remove);
            int updated = result == null ? 0 : result.getUpdated();
            int failed = result == null || result.getFailures() == null ? dns.size() : result.getFailures().size();
            Notification notification = Notification.show(getMessage(failed == 0 ? "bulk.success" : "bulk.error", updated));
            notification.addThemeVariants(failed == 0 ? NotificationVariant.LUMO_SUCCESS : NotificationVariant.LUMO_ERROR);
            grid.deselectAll();
            dialog.close();
        });
        confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(cancel, confirm);
        dialog.open();
    }

    public String getPageTitle() {
        if (catalog != null && catalog.showingCard()) return getMessage("user_details_view.title");
        return getMessage("users_view.title");
    }

}
