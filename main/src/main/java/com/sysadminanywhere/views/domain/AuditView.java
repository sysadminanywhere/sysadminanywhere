package com.sysadminanywhere.views.domain;

import com.sysadminanywhere.common.directory.dto.AuditDto;
import com.sysadminanywhere.service.LdapService;
import com.sysadminanywhere.service.LocaleService;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.Text;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Div;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.icon.Icon;
import com.sysadminanywhere.service.DirectoryBrowseService;
import com.sysadminanywhere.views.management.DirectoryList;
import com.vaadin.flow.component.orderedlayout.FlexComponent;
import com.vaadin.flow.component.orderedlayout.FlexLayout;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.spring.data.VaadinSpringDataHelpers;
import com.vaadin.flow.theme.lumo.LumoUtility;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.context.MessageSource;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

@RolesAllowed({"ADMIN", "READER"})
@Route(value = "domain/audit")
public class AuditView extends Div implements HasDynamicTitle {

    private String id;

    private Grid<AuditDto> grid;
    private final Span status = new Span();

    private final AuditView.Filters filters;
    private final LdapService ldapService;
    private final MessageSource messageSource;
    private final LocaleService localeService;

    public AuditView(LdapService ldapService, MessageSource messageSource, LocaleService localeService) {
        this.ldapService = ldapService;
        this.messageSource = messageSource;
        this.localeService = localeService;
        setSizeFull();
        addClassNames("gridwith-filters-view");

        filters = new AuditView.Filters(() -> refreshGrid(), ldapService, messageSource, localeService);
        VerticalLayout layout = new VerticalLayout(createMobileFilters(), filters, status, createGrid());
        layout.setSizeFull();
        add(layout);
    }

    private String getMessage(String key) {
        return messageSource.getMessage(key, null, localeService.getCurrentLocale());
    }

    private HorizontalLayout createMobileFilters() {
        // Mobile version
        HorizontalLayout mobileFilters = new HorizontalLayout();
        mobileFilters.setWidthFull();
        mobileFilters.addClassNames(LumoUtility.Padding.MEDIUM, LumoUtility.BoxSizing.BORDER,
                LumoUtility.AlignItems.CENTER);
        mobileFilters.addClassName("mobile-filters");

        Icon mobileIcon = new Icon("lumo", "plus");
        Span filtersHeading = new Span(getMessage("common.filters"));
        mobileFilters.add(mobileIcon, filtersHeading);
        mobileFilters.setFlexGrow(1, filtersHeading);
        mobileFilters.addClickListener(e -> {
            if (filters.getClassNames().contains("visible")) {
                filters.removeClassName("visible");
                mobileIcon.getElement().setAttribute("icon", "lumo:plus");
            } else {
                filters.addClassName("visible");
                mobileIcon.getElement().setAttribute("icon", "lumo:minus");
            }
        });
        return mobileFilters;
    }

    public static class Filters extends Div {

        private final LdapService ldapService;
        private final MessageSource messageSource;
        private final LocaleService localeService;

        private final TextField name;
        private final TextField distinguishedName;
        private final ComboBox<String> action;
        private final DatePicker startDate;
        private final DatePicker endDate;

        public Filters(Runnable onSearch, LdapService ldapService, MessageSource messageSource, LocaleService localeService) {
            this.ldapService = ldapService;
            this.messageSource = messageSource;
            this.localeService = localeService;

            this.name = new TextField(getMessage("audit_view.name"));
            this.distinguishedName = new TextField(getMessage("audit_view.distinguished_name"));
            this.action = new ComboBox<>(getMessage("audit_view.action"));
            this.startDate = new DatePicker(getMessage("audit_view.date"));
            this.endDate = new DatePicker();

            action.setItems("All", "Changed", "Created");
            action.setItemLabelGenerator(code -> getMessage(switch (code) {
                case "Changed" -> "audit_view.changed";
                case "Created" -> "audit_view.created";
                default -> "common.all";
            }));
            action.setValue("All");

            startDate.setValue(LocalDate.now());

            setWidthFull();
            addClassName("filter-layout");
            addClassNames(LumoUtility.Padding.Horizontal.LARGE, LumoUtility.Padding.Vertical.MEDIUM,
                    LumoUtility.BoxSizing.BORDER);

            // Action buttons
            Button resetBtn = new Button(getMessage("common.reset"));
            resetBtn.addThemeVariants(ButtonVariant.LUMO_TERTIARY);
            resetBtn.addClickListener(e -> {
                name.clear();
                distinguishedName.clear();

                action.clear();
                action.setValue("All");

                startDate.clear();
                startDate.setValue(LocalDate.now());

                endDate.clear();

                onSearch.run();
            });
            Button searchBtn = new Button(getMessage("common.search"));
            searchBtn.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
            searchBtn.addClickListener(e -> onSearch.run());

            Div actions = new Div(resetBtn, searchBtn);
            actions.addClassName(LumoUtility.Gap.SMALL);
            actions.addClassName("actions");

            add(name, distinguishedName, createDateRangeFilter(), actions);
        }

        private String getMessage(String key) {
            return messageSource.getMessage(key, null, localeService.getCurrentLocale());
        }

        private Component createDateRangeFilter() {
            startDate.setPlaceholder(getMessage("common.from"));
            endDate.setPlaceholder(getMessage("common.to"));

            startDate.setAriaLabel(getMessage("common.from_date"));
            endDate.setAriaLabel(getMessage("common.to"));

            FlexLayout dateRangeComponent = new FlexLayout(startDate, new Text(" – "), endDate);
            dateRangeComponent.setAlignItems(FlexComponent.Alignment.BASELINE);
            dateRangeComponent.addClassName(LumoUtility.Gap.XSMALL);

            return dateRangeComponent;
        }

        public Map<String, String> getFilters() {
            Map<String, String> filters = new HashMap<>();
            filters.put("name", name.getValue());
            filters.put("distinguishedName", distinguishedName.getValue());
            if (!action.isEmpty() && !"All".equals(action.getValue())) {
                filters.put("action", action.getValue());
            }

            if(startDate.getValue() != null)
                filters.put("startDate", startDate.getValue().toString());

            if(endDate.getValue() != null)
                filters.put("endDate", endDate.getValue().toString());

            return filters;
        }
    }

    private Component createGrid() {
        grid = new Grid<>(AuditDto.class, false);
        grid.addColumn(row -> value(row.getName())).setHeader(getMessage("audit_view.name")).setAutoWidth(true);
        grid.addColumn(row -> value(row.getDistinguishedName())).setHeader(getMessage("audit_view.distinguished_name")).setAutoWidth(true);
        grid.addColumn(row -> value(row.getAction())).setHeader(getMessage("audit_view.action")).setAutoWidth(true);
        grid.addColumn(row -> value(row.getObjectClass())).setHeader(getMessage("audit_view.object_class")).setAutoWidth(true);
        grid.addColumn(row -> value(row.getWhenChanged())).setHeader(getMessage("audit_view.when_changed")).setAutoWidth(true);

        grid.addItemClickListener(event -> showAuditDetails(event.getItem()));

        grid.setItems(query -> {
            try {
                var rows = ldapService.getAudit(PageRequest.of(query.getPage(), query.getPageSize(),
                        VaadinSpringDataHelpers.toSpringDataSort(query)), filters.getFilters()).getContent();
                boolean partial = rows.stream().anyMatch(row -> row.getWhenCreated() == null
                        || row.getWhenChanged() == null || row.getAction() == null || row.getObjectClass() == null);
                DirectoryList.feedback(status, partial ? getMessage("catalog.partial_fields")
                        : query.getOffset() == 0 && rows.isEmpty() ? getMessage("catalog.no_results") : "", false);
                return rows.stream();
            } catch (RuntimeException error) {
                DirectoryList.feedback(status, getMessage(DirectoryBrowseService.directoryErrorKey(
                        error, "directory.unavailable")), true);
                return java.util.stream.Stream.empty();
            }
        });

        grid.addThemeVariants(GridVariant.LUMO_NO_BORDER);
        grid.addClassNames(LumoUtility.Border.TOP, LumoUtility.BorderColor.CONTRAST_10);

        return grid;
    }

    private void refreshGrid() {
        grid.getDataProvider().refreshAll();
    }

    private void showAuditDetails(AuditDto audit) {
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(getMessage("audit_view.details"));
        VerticalLayout content = new VerticalLayout(
                new H3(value(audit.getName())),
                new Paragraph(getMessage("audit_view.distinguished_name") + ": " + value(audit.getDistinguishedName())),
                new Paragraph(getMessage("audit_view.object_class") + ": " + value(audit.getObjectClass())),
                new Paragraph(getMessage("audit_view.action") + ": " + value(audit.getAction())),
                new Paragraph(getMessage("audit_view.when_created") + ": " + value(audit.getWhenCreated())),
                new Paragraph(getMessage("audit_view.when_changed") + ": " + value(audit.getWhenChanged())));
        content.setPadding(false);
        dialog.add(content);
        dialog.getFooter().add(new Button(getMessage("common.close"), event -> dialog.close()));
        dialog.open();
    }

    private String value(Object value) {
        return value == null || value.toString().isBlank() ? getMessage("catalog.unknown") : value.toString();
    }

    public String getPageTitle() {
        return getMessage("audit_view.title");
    }

}
