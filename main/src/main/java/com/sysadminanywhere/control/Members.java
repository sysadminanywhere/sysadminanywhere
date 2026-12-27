package com.sysadminanywhere.control;

import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.H5;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import org.springframework.context.MessageSource;

import java.util.List;

public class Members extends VerticalLayout {

    private final Grid<String> grid = new Grid<>();
    private final H5 title = new H5();
    private final Span empty;
    private final MessageSource messages;
    private final LocaleService locale;

    public Members(MessageSource messages, LocaleService locale) {
        this.messages = messages;
        this.locale = locale;
        setPadding(false);
        grid.setHeight("16rem");
        grid.setSelectionMode(Grid.SelectionMode.NONE);
        grid.addColumn(value -> value).setHeader(messages.getMessage("freeipa.member_dn", null, locale.getCurrentLocale()));
        empty = new Span(messages.getMessage("catalog.no_members", null, locale.getCurrentLocale()));
        empty.getElement().setAttribute("role", "status");
        add(title, empty, grid);
        setVisible(false);
    }

    public void update(String name, List<String> members) {
        String label = messages.getMessage("catalog.members", new Object[]{name}, locale.getCurrentLocale());
        title.setText(label);
        grid.getElement().setAttribute("aria-label", label);
        List<String> values = members == null ? List.of() : members;
        grid.setItems(values);
        grid.setVisible(!values.isEmpty());
        empty.setVisible(values.isEmpty());
        setVisible(true);
    }
}
