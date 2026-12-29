package com.sysadminanywhere.views.management.groups;

import com.sysadminanywhere.control.MenuControl;
import com.sysadminanywhere.security.UiAuthorization;
import com.sysadminanywhere.domain.MenuHelper;
import com.sysadminanywhere.common.directory.model.GroupEntry;
import com.sysadminanywhere.common.directory.dto.BulkOperationResult;
import com.sysadminanywhere.service.GroupsService;
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.dependency.Uses;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.vaadin.flow.component.menubar.MenuBar;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.upload.Upload;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.Route;
import com.sysadminanywhere.security.AuthenticatedUser;
import com.sysadminanywhere.service.DirectoryBrowseService;
import com.sysadminanywhere.views.management.CatalogListController;
import com.sysadminanywhere.views.management.DirectoryList;
import com.sysadminanywhere.views.management.DirectoryReturn;
import com.vaadin.flow.spring.data.VaadinSpringDataHelpers;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.context.MessageSource;
import org.springframework.data.domain.PageRequest;

@RolesAllowed({"ADMIN", "READER"})
@Route(GroupsView.ROUTE)
@Uses(Icon.class)
@Uses(Upload.class)
public class GroupsView extends Div implements MenuControl, HasDynamicTitle, BeforeEnterObserver {
    public static final String ROUTE = "management/groups";

    private final Span directoryError = new Span();
    private Grid<GroupEntry> grid;

    private final Filters filters;
    private String appliedFilter = "";
    private final GroupsService groupsService;
    private final MessageSource messageSource;
    private final LocaleService localeService;
    private final DirectoryBrowseService browsing;
    private final CatalogListController catalog;

    public GroupsView(GroupsService groupsService, MessageSource messageSource, LocaleService localeService,
                      AuthenticatedUser authenticatedUser, DirectoryBrowseService browsing) {
        this.groupsService = groupsService;
        this.messageSource = messageSource;
        this.localeService = localeService;
        this.browsing = browsing;

        setSizeFull();
        addClassNames("gridwith-filters-view");

        if (browsing.catalog() != null) {
            catalog = new CatalogListController(true, browsing.catalog(), authenticatedUser, messageSource, localeService);
            filters = null;
            return;
        }
        catalog = null;
        filters = new Filters(() -> refreshGrid(), groupsService, messageSource, localeService);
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

        MenuHelper.createIconItem(menuBar,"/icons/refresh.svg", getMessage("common.refresh"), menuItemClickEvent -> {
            refreshGrid();
        });

        if (!UiAuthorization.isAdmin()) return menuBar;
        MenuHelper.createIconItem(menuBar, "/icons/plus.svg", getMessage("common.new"), event -> {
            addDialog(this::refreshGrid).open();
        });
        MenuHelper.createIconItem(menuBar, "/icons/import.svg", getMessage("common.import"), event -> {
            new ImportGroupDialog(groupsService, messageSource, localeService, this::refreshGrid).open();
        });
        MenuHelper.createIconItem(menuBar, "/icons/trash.svg", getMessage("common.delete"), event -> confirmBulkDelete());

        return menuBar;
    }

    private Dialog addDialog(Runnable onSearch) {
        return new AddGroupDialog(groupsService, messageSource, localeService, onSearch);
    }

    public static class Filters extends DirectoryList.Filters {

        private final GroupsService groupsService;
        private final MessageSource messageSource;
        private final LocaleService localeService;

        private final ComboBox<String> availability;

        public Filters(Runnable onSearch, GroupsService groupsService, MessageSource messageSource, LocaleService localeService) {
            super(messageSource.getMessage("common.cn", null, localeService.getCurrentLocale()),
                    messageSource.getMessage("common.reset", null, localeService.getCurrentLocale()),
                    messageSource.getMessage("common.search", null, localeService.getCurrentLocale()), onSearch);
            this.groupsService = groupsService;
            this.messageSource = messageSource;
            this.localeService = localeService;

            this.availability = new ComboBox<>(getMessage("common.filters"));
            availability.setItems(getMessage("common.all"), getMessage("groups_view.global_security"), getMessage("groups_view.global_distribution"), getMessage("groups_view.domain_security"), getMessage("groups_view.domain_distribution"), getMessage("groups_view.universal_security"), getMessage("groups_view.universal_distribution"), getMessage("groups_view.built_in"));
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

            if (aiFilter != null && !aiFilter.isBlank()) {
                return aiFilter;
            }

            if (!cn.isEmpty()) {
                searchFilters += "(cn=" + cn.getValue() + "*)";
            }

            if (!availability.isEmpty()) {
                String value = availability.getValue();
                if (value.equalsIgnoreCase(getMessage("groups_view.global_security")))
                    searchFilters += "(groupType=-2147483646)";
                else if (value.equalsIgnoreCase(getMessage("groups_view.global_distribution")))
                    searchFilters += "(groupType=2)";
                else if (value.equalsIgnoreCase(getMessage("groups_view.domain_security")))
                    searchFilters += "(groupType=-2147483644)";
                else if (value.equalsIgnoreCase(getMessage("groups_view.domain_distribution")))
                    searchFilters += "(groupType=4)";
                else if (value.equalsIgnoreCase(getMessage("groups_view.universal_security")))
                    searchFilters += "(groupType=-2147483640)";
                else if (value.equalsIgnoreCase(getMessage("groups_view.universal_distribution")))
                    searchFilters += "(groupType=2)";
                else if (value.equalsIgnoreCase(getMessage("groups_view.built_in")))
                    searchFilters += "(groupType=-2147483643)";
            }

            return searchFilters;
        }

    }

    private Component createGrid() {
        grid = new Grid<>(GroupEntry.class, false);
        DirectoryList.configureSelection(grid);
        DirectoryList.enableKeyboardOpen(grid);
        DirectoryList.configureGrid(grid, true, getMessage("common.cn"), GroupEntry::getCn, group -> false);
        grid.addColumn(row -> DirectoryList.valueOrUnknown(row.getDescription(), getMessage("catalog.unknown")))
                .setKey("description").setSortProperty("description").setHeader(getMessage("common.description")).setAutoWidth(true);

        var positions = new java.util.WeakHashMap<GroupEntry, Integer>();
        grid.addItemClickListener(item -> {
            grid.getUI().ifPresent(ui -> {
                String name = item.getItem().getCn();
                String key = DirectoryReturn.capture(grid, "AD", ROUTE, appliedFilter, filters.nameField().getValue(),
                        filters.availability.getValue(), filters.aiFilter,
                        positions.getOrDefault(item.getItem(), 0), name).remember(ui);
                ui.navigate(ROUTE + "/" + name + "/details", DirectoryReturn.listParameters(key));
            });
        });

        grid.setItems(query -> {
            try {
                var page = browsing.activeDirectory().groups(
                        PageRequest.of(query.getPage(), query.getPageSize(), VaadinSpringDataHelpers.toSpringDataSort(query)),
                        appliedFilter);
                var rows = DirectoryList.identified(page.getContent(), GroupEntry::getCn);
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
            BulkOperationResult result = groupsService.bulkDelete(new java.util.ArrayList<>(grid.getSelectedItems()));
            int updated = result == null ? 0 : result.getUpdated();
            int failed = result == null || result.getFailures() == null ? selectedCount : result.getFailures().size();
            grid.deselectAll();
            refreshGrid();
            Notification notification = Notification.show(getMessage(failed == 0 ? "bulk.success" : "bulk.error", updated));
            notification.addThemeVariants(failed == 0 ? NotificationVariant.LUMO_SUCCESS : NotificationVariant.LUMO_ERROR);
            dialog.close();
        });
        confirm.addThemeVariants(ButtonVariant.LUMO_PRIMARY, ButtonVariant.LUMO_ERROR);
        dialog.getFooter().add(cancel, confirm);
        dialog.open();
    }

    public String getPageTitle() {
        if (catalog != null && catalog.showingCard()) return getMessage("group_details_view.title");
        return getMessage("groups_view.title");
    }

}
