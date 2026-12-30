package com.sysadminanywhere.views.management;

import com.sysadminanywhere.control.MobileFiltersToggle;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Key;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.SvgIcon;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.data.renderer.ComponentRenderer;
import com.vaadin.flow.theme.lumo.LumoUtility;

import java.util.function.Function;


public final class DirectoryList extends VerticalLayout {
    public static <T> java.util.List<T> identified(java.util.List<T> rows, Function<T, String> identifier) {
        return rows.stream().filter(java.util.Objects::nonNull).filter(row -> {
            String name = identifier.apply(row);
            return name != null && !name.isBlank();
        }).toList();
    }

    public static String valueOrUnknown(String value, String unknown) {
        return value == null || value.isBlank() ? unknown : value;
    }

    public static void feedback(Span target, String message, boolean error) {
        target.getElement().setAttribute("role", error ? "alert" : "status");
        target.setText(message);
        target.setVisible(!message.isEmpty());
    }

    public static String resultMessage(boolean empty, boolean members, boolean limited, boolean omitted,
                                       Function<String, String> text) {
        String warning = limited ? text.apply("catalog.limit") : "";
        if (omitted) warning = (warning + " " + text.apply("catalog.omitted_identifiers")).strip();
        return warning.isEmpty() && empty ? text.apply(members ? "catalog.no_members" : "catalog.no_results") : warning;
    }

    public static void configureSelection(Grid<?> grid) {
        grid.setSelectionMode(com.sysadminanywhere.security.UiAuthorization.isAdmin()
                ? Grid.SelectionMode.MULTI : Grid.SelectionMode.NONE);
    }

    static <T> T singleSelection(Grid<T> grid) {
        var items = grid.getSelectedItems();
        return items.size() == 1 ? items.iterator().next() : null;
    }

    public DirectoryList(String filtersLabel, Filters filters, Component status, Component grid) {
        super(new MobileFiltersToggle(filtersLabel, filters), filters, status, grid);
        setSizeFull();
    }

    public static void enableKeyboardOpen(Grid<?> grid) {
        // Reuse item-click routing. Leave editors and header shortcuts to Grid.
        grid.getElement().executeJs("""
                const handleKey = event => {
                    const space = event.key === ' ';
                    if ((!space && event.key !== 'Enter') || event.isComposing ||
                        event.ctrlKey || event.altKey || event.metaKey || event.shiftKey) return;
                    const cell = event.composedPath()[0];
                    if (!cell.matches?.('td[part~="body-cell"]')) return;
                    // Grid synthesizes an item click on Space keyup. Only toggle the row checkbox.
                    event.preventDefault();
                    event.stopPropagation();
                    if (event.type !== 'keydown' || event.repeat) return;
                    const cells = cell.parentElement.cells;
                    const content = cells[0].querySelector('slot')?.assignedElements()[0];
                    const checkbox = content?.querySelector('vaadin-checkbox');
                    if (space) checkbox?.click();
                    else cells[checkbox ? 1 : 0]?.click();
                };
                this.addEventListener('keydown', handleKey, true);
                this.addEventListener('keyup', handleKey, true);
                """);
    }

    public static <T> Grid.Column<T> configureGrid(Grid<T> grid, boolean groups, String header, Function<T, String> name,
                                         Function<T, Boolean> disabled) {
        grid.addThemeVariants(GridVariant.LUMO_ROW_STRIPES, GridVariant.LUMO_NO_BORDER);
        grid.addClassNames(LumoUtility.Border.TOP, LumoUtility.BorderColor.CONTRAST_10);
        return grid.addColumn(new ComponentRenderer<>(entry -> {
            var icon = new SvgIcon(groups ? "icons/group.svg" : "icons/user.svg");
            Boolean state = groups ? null : disabled.apply(entry);
            if (state == null) icon.setColor("grey");
            else icon.addClassName(state ? "disabled-object-icon" : "enabled-object-icon");
            String label = java.util.Objects.toString(name.apply(entry), "");
            var row = new HorizontalLayout(icon, new Span(label));
            row.getElement().setAttribute("data-directory-entry", label);
            row.setAlignItems(FlexComponent.Alignment.CENTER);
            return row;
        })).setHeader(header).setAutoWidth(true);
    }

    public static class Filters extends Div {
        protected final TextField cn;
        private final Div actions = new Div();
        private final Button searchButton;

        public Filters(String name, String reset, String search, Runnable onSearch) {
            cn = new TextField(name);
            setWidthFull();
            addClassName("filter-layout");
            addClassNames(LumoUtility.Padding.Horizontal.LARGE, LumoUtility.Padding.Vertical.MEDIUM,
                    LumoUtility.BoxSizing.BORDER);
            var resetButton = new Button(reset, event -> {
                cn.clear();
                resetAdditionalFilters();
                onSearch.run();
            });
            resetButton.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
            searchButton = new Button(search, event -> onSearch.run());
            searchButton.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            actions.add(resetButton, searchButton);
            actions.addClassNames(LumoUtility.Gap.SMALL, "actions");
            add(cn, actions);
        }

        protected void resetAdditionalFilters() {}

        protected void addFilter(Component filter) {
            addComponentAtIndex(getComponentCount() - 1, filter);
        }

        void addAction(Component action) {
            actions.add(action);
        }

        public void enableFieldSearch() {
            searchButton.addClickShortcut(Key.ENTER).listenOn(cn);
        }

        void enableEnterSearch() {
            searchButton.addClickShortcut(Key.ENTER);
        }

        public TextField nameField() {
            return cn;
        }
    }
}
