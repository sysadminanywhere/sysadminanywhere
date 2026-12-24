package com.sysadminanywhere.views.management;

import com.vaadin.flow.component.UI;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridSortOrder;
import com.vaadin.flow.data.provider.SortDirection;
import com.vaadin.flow.router.Location;
import com.vaadin.flow.router.QueryParameters;
import com.vaadin.flow.server.VaadinSession;

import java.io.Serializable;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The list URL carries a session-local reference instead of the filter values. */
public record DirectoryReturn(String provider, String route, String query, String draft, String availability,
                              String aiFilter, String sort, SortDirection direction, int position, String name)
        implements Serializable {
    private static final String PARAM = "list";

    static final class History implements Serializable {
        private final LinkedHashMap<String, DirectoryReturn> states = new LinkedHashMap<>();

        String save(DirectoryReturn state) {
            String key = UUID.randomUUID().toString();
            states.put(key, state);
            if (states.size() > 32) states.pollFirstEntry();
            return key;
        }

        DirectoryReturn find(String key, String provider, String route) {
            var state = states.get(key);
            return state != null && state.provider.equals(provider) && state.route.equals(route) ? state : null;
        }
    }

    public static <T> DirectoryReturn capture(Grid<T> grid, String provider, String route, String query,
                                              String draft, String availability, String aiFilter, int position, String name) {
        var order = grid.getSortOrder().isEmpty() ? null : grid.getSortOrder().getFirst();
        return new DirectoryReturn(provider, route, query, draft, availability, aiFilter,
                order == null ? null : order.getSorted().getKey(), order == null ? null : order.getDirection(),
                position, name);
    }

    public String remember(UI ui) {
        var session = ui.getSession();
        var history = session.getAttribute(History.class);
        if (history == null) {
            history = new History();
            session.setAttribute(History.class, history);
        }
        String key = history.save(this);
        ui.getPage().getHistory().replaceState(null, new Location(route, listParameters(key)));
        return key;
    }

    static QueryParameters cardParameters(String key, String id) {
        return QueryParameters.simple(Map.of(PARAM, key, "details", id));
    }

    public static QueryParameters listParameters(String key) {
        return QueryParameters.simple(Map.of(PARAM, key));
    }

    public static QueryParameters listParameters(QueryParameters parameters) {
        return parameters.getSingleParameter(PARAM).map(DirectoryReturn::listParameters)
                .orElse(QueryParameters.empty());
    }

    public static DirectoryReturn find(QueryParameters parameters, String provider, String route) {
        var session = VaadinSession.getCurrent();
        if (session == null) return null;
        var history = session.getAttribute(History.class);
        return history == null ? null : history.find(parameters.getSingleParameter(PARAM).orElse(null), provider, route);
    }

    public <T> void restoreSort(Grid<T> grid) {
        if (sort == null) return;
        var column = grid.getColumnByKey(sort);
        if (column != null && column.isSortable()) grid.sort(java.util.List.of(new GridSortOrder<>(column, direction)));
    }

    public void focus(Grid<?> grid, int index) {
        if (index < 0) return;
        grid.scrollToIndex(index);
        // Virtual rows and their Flow renderers can arrive in separate updates.
        grid.getElement().executeJs("""
                const grid = this;
                const start = performance.now();
                const initial = document.activeElement;
                function focusEntry() {
                    if (!grid.isConnected || document.activeElement !== initial) return;
                    const entry = Array.from(grid.querySelectorAll('[data-directory-entry]'))
                        .find(node => node.dataset.directoryEntry === $0 && node.getClientRects().length);
                    if (entry) {
                        const cell = entry.closest('vaadin-grid-cell-content')?.assignedSlot?.parentElement;
                        if (cell?.matches('[part~="body-cell"]')) cell.focus({preventScroll:true});
                        else grid.focus({preventScroll:true});
                    } else if (performance.now() - start < 4000) {
                        requestAnimationFrame(focusEntry);
                    }
                }
                requestAnimationFrame(focusEntry);
                """, name);
    }
}
