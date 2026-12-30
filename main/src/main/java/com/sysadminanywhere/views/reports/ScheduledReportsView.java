package com.sysadminanywhere.views.reports;

import com.sysadminanywhere.model.ReportItem;
import com.sysadminanywhere.model.ReportParameters;
import com.sysadminanywhere.model.ScheduledReportConfig;
import com.sysadminanywhere.model.ScheduledReportRun;
import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.service.ScheduledReportService;
import com.sysadminanywhere.service.ReportQueryService;
import com.sysadminanywhere.service.UserReportSnapshot;
import com.sysadminanywhere.service.ReportPresetService.Definition;
import com.vaadin.flow.component.Component;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.button.ButtonVariant;
import com.vaadin.flow.component.checkbox.Checkbox;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.grid.GridVariant;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.H3;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.notification.NotificationVariant;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.IntegerField;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.RolesAllowed;
import org.springframework.context.MessageSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.List;

@RolesAllowed("ADMIN")
@Route(value = "reports/scheduled")
public class ScheduledReportsView extends VerticalLayout implements HasDynamicTitle {
    private final ScheduledReportService service;
    private final ReportQueryService reports;
    private final MessageSource messageSource;
    private final LocaleService localeService;
    private final Grid<ScheduledReportConfig> configs = new Grid<>();
    private final Grid<ScheduledReportRun> runs = new Grid<>();
    private final AuthenticationContext authentication;

    public ScheduledReportsView(ScheduledReportService service, ReportQueryService reports,
                                MessageSource messageSource, LocaleService localeService, AuthenticationContext authentication) {
        this.service = service;
        this.reports = reports;
        this.messageSource = messageSource;
        this.localeService = localeService;
        this.authentication = authentication;
        setSizeFull();
        addClassNames("review-page", "scheduled-reports");
        setPadding(false);
        setSpacing(true);

        Button add = new Button(message("scheduled_reports_view.new"), event -> openEditor(newConfig("users", null, null)));
        add.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        Button refresh = new Button(message("common.refresh"), event -> refresh());
        HorizontalLayout toolbar = new HorizontalLayout(add, refresh);
        toolbar.addClassName("review-toolbar");
        toolbar.setWidthFull();
        toolbar.setAlignItems(Alignment.CENTER);

        configureConfigsGrid();
        configureRunsGrid();
        H3 runsHeading = new H3(message("scheduled_reports_view.runs"));
        runsHeading.addClassName("review-section-title");
        add(toolbar, configs, runsHeading, runs);
        configs.setHeight("260px");
        runs.setHeight("220px");
        refresh();
    }

    private void configureConfigsGrid() {
        configs.addColumn(ScheduledReportConfig::getName).setHeader(message("scheduled_reports_view.name")).setAutoWidth(true);
        configs.addColumn(ScheduledReportConfig::getEntry).setHeader(message("scheduled_reports_view.entry")).setAutoWidth(true);
        configs.addColumn(item -> item.getDefinition() == null ? item.getReportId() : message("scheduled_reports_view.custom_report"))
                .setHeader(message("scheduled_reports_view.report")).setAutoWidth(true);
        configs.addColumn(item -> item.weekly()
                        ? message("scheduled_reports_view.weekly") + " · " + dayLabel(item.scheduledDay())
                        : message("scheduled_reports_view.daily")).setHeader(message("scheduled_reports_view.frequency")).setAutoWidth(true);
        configs.addColumn(item -> String.format("%02d:%02d (%s)", item.getHour(), item.getMinute(),
                        item.getTimeZone() == null || item.getTimeZone().isBlank() ? ZoneId.systemDefault().getId() : item.getTimeZone()))
                .setHeader(message("scheduled_reports_view.time")).setAutoWidth(true);
        configs.addColumn(ScheduledReportConfig::getFormat).setHeader(message("scheduled_reports_view.format")).setAutoWidth(true);
        configs.addColumn(item -> item.isEnabled() ? message("common.yes") : message("common.no"))
                .setHeader(message("scheduled_reports_view.enabled")).setAutoWidth(true);
        configs.addColumn(ScheduledReportConfig::getRecipients).setHeader(message("scheduled_reports_view.recipients"))
                .setFlexGrow(1);
        configs.addItemClickListener(event -> openEditor(event.getItem()));
        configs.addThemeVariants(GridVariant.LUMO_NO_BORDER, GridVariant.LUMO_ROW_STRIPES);
    }

    private void configureRunsGrid() {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
        runs.addColumn(item -> item.getStartedAt() == null ? "" : item.getStartedAt().format(formatter))
                .setHeader(message("scheduled_reports_view.started")).setAutoWidth(true);
        runs.addColumn(ScheduledReportRun::getStatus).setHeader(message("scheduled_reports_view.status")).setAutoWidth(true);
        runs.addComponentColumn(this::downloadLink).setHeader(message("scheduled_reports_view.file")).setFlexGrow(1);
        runs.addComponentColumn(run -> service.hasSnapshot(run)
                ? new Button(message("scheduled_reports_view.compare"), event -> showComparison(run))
                : new Span()).setAutoWidth(true);
        runs.addColumn(item -> item.getError() == null ? "" : item.getError())
                .setHeader(message("scheduled_reports_view.error")).setFlexGrow(1);
        runs.addThemeVariants(GridVariant.LUMO_NO_BORDER, GridVariant.LUMO_ROW_STRIPES);
    }

    private void showComparison(ScheduledReportRun run) {
        var comparison = service.compareWithPrevious(run);
        if (comparison.isEmpty()) {
            Notification.show(message("scheduled_reports_view.no_comparison"));
            return;
        }
        var result = comparison.get();
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(message("scheduled_reports_view.compare"));
        dialog.setWidth("min(950px, calc(100vw - 32px))");
        String baseline = result.previousStart().format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss"));
        dialog.add(new Span(message("scheduled_reports_view.baseline", baseline)));
        if (result.changes().isEmpty()) {
            dialog.add(new H3(message("scheduled_reports_view.no_changes")));
        } else {
            Grid<UserReportSnapshot.Change> changes = new Grid<>();
            changes.addColumn(change -> message("scheduled_reports_view.change_" + change.kind()))
                    .setHeader(message("scheduled_reports_view.change")).setAutoWidth(true);
            changes.addColumn(change -> change.id().toString()).setHeader("GUID").setAutoWidth(true);
            for (int i = 0; i < result.columns().size(); i++) {
                int index = i;
                changes.addColumn(change -> formatChange(change, index))
                        .setHeader(result.columns().get(i)).setResizable(true);
            }
            changes.setItems(result.changes());
            changes.setHeight("min(50vh, 420px)");
            dialog.add(changes);
        }
        dialog.getFooter().add(new Button(message("scheduled_reports_view.close_comparison"), event -> dialog.close()));
        dialog.open();
    }

    private String formatChange(UserReportSnapshot.Change change, int column) {
        if (change.before().isEmpty()) return change.after().get(column);
        if (change.after().isEmpty()) return change.before().get(column);
        String before = change.before().get(column);
        String after = change.after().get(column);
        return before.equals(after) ? after : before + " → " + after;
    }

    private Component downloadLink(ScheduledReportRun run) {
        var currentFile = service.findRunFile(run);
        if (currentFile.isEmpty()) return new Span();
        return new Anchor(DownloadHandler.fromInputStream(event -> {
            if (!authentication.hasRole("ADMIN")) return DownloadResponse.error(403);
            var file = service.findRunFile(run);
            if (file.isEmpty()) return DownloadResponse.error(404);
            var path = file.get();
            String filename = path.getFileName().toString();
            String type = filename.endsWith(".pdf") ? "application/pdf" : "text/csv; charset=UTF-8";
            try {
                return new DownloadResponse(Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS), filename, type, -1);
            } catch (IOException exception) {
                return DownloadResponse.error(404);
            }
        }), message("scheduled_reports_view.download"));
    }

    void createFromReport(String entry, String reportId, ReportParameters parameters) {
        if (!authentication.hasRole("ADMIN")) return;
        openEditor(newConfig(entry, reportId, parameters));
    }

    void createFromCustomReport(Definition definition) {
        if (!authentication.hasRole("ADMIN")) return;
        var config = newConfig(definition.category().entry(), ScheduledReportConfig.CUSTOM_REPORT_ID, null);
        config.setDefinition(definition);
        openEditor(config);
    }

    private ScheduledReportConfig newConfig(String entry, String reportId, ReportParameters parameters) {
        var config = new ScheduledReportConfig(null, true, entry, service.isCatalog() ? "catalog" : reportId, "DAILY", 8, 0, "CSV", "");
        config.setParameters(parameters);
        return config;
    }

    private List<ReportItem> templates(String entry) {
        if (!service.isCatalog()) return reports.templates(entry);
        var list = new ReportItem("catalog", "main_layout." + entry, "", "", null, null);
        return "groups".equals(entry)
                ? List.of(list, new ReportItem("membership", "catalog.membership_report", "", "", null, null))
                : List.of(list);
    }

    private void openEditor(ScheduledReportConfig source) {
        boolean existing = source.getId() != null;
        boolean custom = source.getDefinition() != null;
        ScheduledReportConfig value = new ScheduledReportConfig(source.getId(), source.isEnabled(), source.getEntry(),
                source.getReportId(), source.getFrequency(), source.getHour(), source.getMinute(), source.getFormat(),
                source.getRecipients());
        value.setDefinition(source.getDefinition());
        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(existing ? message("scheduled_reports_view.edit") : message("scheduled_reports_view.new"));
        dialog.setWidth("min(480px, calc(100vw - 32px))");
        dialog.setMaxWidth("calc(100vw - 32px)");

        TextField name = new TextField(message("scheduled_reports_view.name"));
        name.setMaxLength(120);
        name.setWidthFull();
        name.setValue(source.getName() == null ? "" : source.getName());
        ComboBox<String> entry = new ComboBox<>(message("scheduled_reports_view.entry"));
        if (service.isCatalog()) entry.setItems("users", "groups");
        else entry.setItems("users", "computers", "groups", "printers", "contacts");
        entry.setValue(value.getEntry());
        ComboBox<ReportItem> report = new ComboBox<>(message("scheduled_reports_view.report"));
        report.setItemLabelGenerator(item -> message(item.getName()));
        ReportParameterFields parameters = new ReportParameterFields(this::message, localeService.getCurrentLocale());
        report.addValueChangeListener(event -> {
            ReportItem template = event.getValue();
            parameters.configure(entry.getValue(), template == null ? null : template.getId(), null);
        });
        entry.addValueChangeListener(event -> {
            report.clear();
            if (event.getValue() == null) return;
            var choices = templates(event.getValue());
            report.setItems(choices);
            if (service.isCatalog()) report.setValue(choices.get(0));
        });
        List<ReportItem> templates = templates(value.getEntry());
        report.setItems(templates);
        templates.stream().filter(item -> item.getId().equalsIgnoreCase(value.getReportId())).findFirst()
                .ifPresent(report::setValue);
        parameters.configure(value.getEntry(), value.getReportId(), source.getParameters());
        ComboBox<String> frequency = new ComboBox<>(message("scheduled_reports_view.frequency"));
        frequency.setItems("DAILY", "WEEKLY");
        frequency.setItemLabelGenerator(item -> message("WEEKLY".equals(item)
                ? "scheduled_reports_view.weekly" : "scheduled_reports_view.daily"));
        frequency.setValue(value.getFrequency());
        ComboBox<DayOfWeek> day = new ComboBox<>(message("scheduled_reports_view.day_of_week"));
        day.setItems(DayOfWeek.values());
        day.setItemLabelGenerator(this::dayLabel);
        day.setValue(source.scheduledDay());
        day.setVisible(source.weekly());
        frequency.addValueChangeListener(event -> day.setVisible("WEEKLY".equals(event.getValue())));
        ComboBox<String> timeZone = new ComboBox<>(message("scheduled_reports_view.time_zone"));
        timeZone.setItems(ZoneId.getAvailableZoneIds().stream().sorted().toList());
        timeZone.setValue(source.getTimeZone());
        timeZone.setClearButtonVisible(true);
        timeZone.setPlaceholder(message("scheduled_reports_view.server_zone", ZoneId.systemDefault().getId()));
        timeZone.setWidthFull();
        IntegerField hour = new IntegerField(message("scheduled_reports_view.hour"));
        hour.setMin(0); hour.setMax(23); hour.setValue(value.getHour());
        IntegerField minute = new IntegerField(message("scheduled_reports_view.minute"));
        minute.setMin(0); minute.setMax(59); minute.setValue(value.getMinute());
        ComboBox<String> format = new ComboBox<>(message("scheduled_reports_view.format"));
        format.setItems(custom || service.isCatalog() ? List.of("CSV") : List.of("PDF", "CSV"));
        format.setValue(value.getFormat());
        format.setReadOnly(custom || service.isCatalog());
        TextField recipients = new TextField(message("scheduled_reports_view.recipients"));
        recipients.setWidthFull(); recipients.setValue(value.getRecipients() == null ? "" : value.getRecipients());
        recipients.setHelperText("email1@example.com, email2@example.com");
        Checkbox enabled = new Checkbox(message("scheduled_reports_view.enabled"), value.isEnabled());

        HorizontalLayout time = new HorizontalLayout(hour, minute);
        time.setWidthFull();
        VerticalLayout form = new VerticalLayout(name);
        if (custom) {
            form.add(new Span(message(source.getDefinition().category().labelKey())),
                    new Span(message("scheduled_reports_view.custom_definition")));
        } else {
            form.add(entry, report, parameters);
        }
        form.add(frequency, day, time, timeZone, format, recipients, enabled);
        form.setPadding(false);
        form.setWidthFull();
        dialog.add(form);
        Button save = new Button(message("scheduled_reports_view.save"), event -> {
            try {
                if (!custom && report.getValue() == null) {
                    notifyError(message("report_parameters.select_report"));
                    return;
                }
                value.setName(name.getValue());
                if (!custom) {
                    value.setEntry(entry.getValue());
                    value.setReportId(report.getValue().getId());
                    value.setParameters(service.isCatalog() ? null : parameters.values());
                }
                value.setFrequency(frequency.getValue());
                if (value.weekly() && day.isEmpty()) {
                    notifyError(message("scheduled_reports_view.select_day"));
                    return;
                }
                value.setDayOfWeek(value.weekly() ? day.getValue() : null);
                value.setTimeZone(timeZone.getValue());
                value.setHour(hour.getValue() == null ? 0 : hour.getValue()); value.setMinute(minute.getValue() == null ? 0 : minute.getValue());
                value.setFormat(format.getValue()); value.setRecipients(recipients.getValue()); value.setEnabled(enabled.getValue());
                service.save(value); dialog.close(); refresh(); notifySuccess(message("scheduled_reports_view.saved"));
            } catch (Exception exception) { notifyError(exception.getMessage()); }
        });
        save.addThemeVariants(ButtonVariant.LUMO_PRIMARY);
        dialog.getFooter().add(new Button(message("common.cancel"), event -> dialog.close()), save);
        if (existing) {
            Button run = new Button(message("scheduled_reports_view.run"), event -> {
                try {
                    ScheduledReportRun runResult = service.runNow(source.getId());
                    dialog.close();
                    refresh();
                    if ("COMPLETED".equals(runResult.getStatus())) {
                        notifySuccess(message("scheduled_reports_view.completed"));
                    } else {
                        notifyError(runResult.getError());
                    }
                } catch (Exception exception) { notifyError(exception.getMessage()); }
            });
            dialog.getFooter().add(run);
            Button delete = new Button(message("scheduled_reports_view.delete"), event -> confirmDelete(source, dialog));
            delete.addThemeVariants(ButtonVariant.LUMO_ERROR);
            dialog.getFooter().add(delete);
        }
        dialog.open();
    }

    private void confirmDelete(ScheduledReportConfig config, Dialog editor) {
        ConfirmDialog confirmation = new ConfirmDialog();
        confirmation.setHeader(message("scheduled_reports_view.delete"));
        confirmation.setText(message("scheduled_reports_view.delete_confirm"));
        confirmation.setCancelable(true);
        confirmation.setConfirmText(message("scheduled_reports_view.delete"));
        confirmation.addConfirmListener(event -> { service.delete(config.getId()); editor.close(); refresh(); });
        confirmation.open();
    }

    private String dayLabel(DayOfWeek day) {
        return day.getDisplayName(TextStyle.FULL_STANDALONE, localeService.getCurrentLocale());
    }

    private void refresh() { configs.setItems(service.list()); runs.setItems(service.runs()); }
    private void notifySuccess(String text) { Notification.show(text); }
    private void notifyError(String text) { Notification notification = Notification.show(text == null ? message("common.error") : text); notification.addThemeVariants(NotificationVariant.LUMO_ERROR); }
    private String message(String key, Object... args) { return messageSource.getMessage(key, args, localeService.getCurrentLocale()); }
    @Override public String getPageTitle() { return message("scheduled_reports_view.title"); }
}
