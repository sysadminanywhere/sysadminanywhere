package com.sysadminanywhere.views.reports;

import com.sysadminanywhere.model.ReportItem;
import com.sysadminanywhere.model.ReportParameters;
import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.service.ReportGeneratorService;
import com.sysadminanywhere.service.ReportQueryService;
import com.vaadin.componentfactory.pdfviewer.PdfViewer;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Paragraph;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.router.BeforeEnterEvent;
import com.vaadin.flow.router.BeforeEnterObserver;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.StreamResource;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.RolesAllowed;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;

@RolesAllowed({"ADMIN", "READER"})
@Route("reports/report")
public class ReportPreviewView extends VerticalLayout implements BeforeEnterObserver, HasDynamicTitle {
    private static final Logger log = LoggerFactory.getLogger(ReportPreviewView.class);

    private final ReportQueryService reports;
    private final ReportGeneratorService generator;
    private final MessageSource messages;
    private final LocaleService locale;
    private final AuthenticationContext authentication;

    public ReportPreviewView(ReportQueryService reports, ReportGeneratorService generator,
                             MessageSource messages, LocaleService locale, AuthenticationContext authentication) {
        this.reports = reports;
        this.generator = generator;
        this.messages = messages;
        this.locale = locale;
        this.authentication = authentication;
        setSizeFull();
    }

    @Override
    public void beforeEnter(BeforeEnterEvent event) {
        removeAll();
        var query = event.getLocation().getQueryParameters();
        String entry = query.getSingleParameter("entry").orElse("");
        String id = query.getSingleParameter("id").orElse("");
        try {
            ReportItem template = reports.template(entry, id);
            showReport(entry, template);
        } catch (RuntimeException exception) {
            log.warn("Unable to open report {}/{}", entry, id, exception);
            add(new Span(message("report_parameters.error")));
        }
    }

    private void showReport(String entry, ReportItem template) {
        ReportParameterFields fields = new ReportParameterFields(this::message, locale.getCurrentLocale());
        fields.configure(entry, template.getId(), null);
        VerticalLayout result = new VerticalLayout();
        result.setPadding(false);
        result.setSizeFull();
        Runnable run = () -> {
            result.removeAll();
            try {
                ReportParameters applied = fields.values();
                var data = reports.query(entry, template, applied, locale.getCurrentLocale());
                showResult(entry, template.getId(), applied, data, result);
            } catch (RuntimeException exception) {
                log.warn("Unable to generate report {}/{}", entry, template.getId(), exception);
                result.add(new Span(message(com.sysadminanywhere.service.DirectoryBrowseService
                    .directoryErrorKey(exception, "report_parameters.error"))));
            }
        };
        Button apply = new Button(message("report_parameters.apply"), event -> run.run());
        HorizontalLayout controls = new HorizontalLayout(fields, apply);
        controls.setAlignItems(Alignment.END);
        controls.getStyle().set("flex-wrap", "wrap");
        add(new H2(message(template.getName())), new Paragraph(message(template.getDescription())), controls, result);
        setFlexGrow(1, result);
        run.run();
    }

    private void showResult(String entry, String id, ReportParameters applied,
                            ReportQueryService.Result data, VerticalLayout result) {
        Grid<Map<String, Object>> grid = new Grid<>();
        for (int i = 0; i < data.attributes().length; i++) {
            String attribute = data.attributes()[i];
            grid.addColumn(row -> Objects.toString(row.get(attribute), ""))
                    .setHeader(data.names()[i]).setSortable(true).setResizable(true);
        }
        // Grid's default identity uses equals, so wrap equal rows as distinct items.
        var rows = data.rows();
        var indexedRows = new java.util.IdentityHashMap<Map<String, Object>, Integer>();
        for (int i = 0; i < rows.size(); i++) indexedRows.put(rows.get(i), i);
        grid.setItems(rows).setIdentifierProvider(indexedRows::get);
        grid.setSizeFull();

        if (data.incomplete()) {
            result.add(new Span(message("catalog.partial_report")), grid);
            return;
        }
        StreamResource csvResource = new StreamResource(id + ".csv",
                () -> new ByteArrayInputStream(reports.csv(data).getBytes(StandardCharsets.UTF_8)));
        csvResource.setContentType("text/csv; charset=UTF-8");
        Anchor csv = new Anchor(csvResource, message("report_parameters.csv"));
        csv.getElement().setAttribute("download", true);
        VerticalLayout content = new VerticalLayout();
        content.setPadding(false);
        content.setSizeFull();
        content.addAndExpand(grid);
        Button table = new Button(message("report_parameters.table"));
        table.setEnabled(false);
        Button pdf = new Button(message("report_parameters.pdf"));
        pdf.addClickListener(event -> {
            byte[] bytes = generator.generateReport(data.objects(), data.name(), data.description(),
                    data.attributes(), data.names());
            if (bytes == null) {
                Notification.show(message("report_parameters.error"));
                return;
            }
            PdfViewer viewer = new PdfViewer();
            viewer.setSrc(new StreamResource(id + ".pdf", () -> new ByteArrayInputStream(bytes)));
            viewer.setSizeFull();
            content.removeAll();
            content.addAndExpand(viewer);
            pdf.setEnabled(false);
            table.setEnabled(true);
        });
        table.addClickListener(event -> {
            content.removeAll();
            content.addAndExpand(grid);
            pdf.setEnabled(true);
            table.setEnabled(false);
        });
        Span count = new Span(messages.getMessage("report_parameters.count", new Object[]{rows.size()}, locale.getCurrentLocale()));
        HorizontalLayout actions = new HorizontalLayout(count, csv, pdf, table);
        if (authentication.hasRole("ADMIN")) {
            actions.add(new Button(message("report_parameters.schedule"), event ->
                    getUI().flatMap(ui -> ui.navigate(ScheduledReportsView.class))
                            .ifPresent(view -> view.createFromReport(entry, id, applied))));
        }
        actions.setAlignItems(Alignment.CENTER);
        actions.getStyle().set("flex-wrap", "wrap");
        result.add(actions);
        result.addAndExpand(content);
    }

    private String message(String key) {
        return messages.getMessage(key, null, locale.getCurrentLocale());
    }

    @Override
    public String getPageTitle() {
        return message("report_preview_view.title");
    }
}
