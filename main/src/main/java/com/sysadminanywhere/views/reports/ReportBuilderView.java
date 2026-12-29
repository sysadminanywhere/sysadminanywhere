package com.sysadminanywhere.views.reports;

import com.sysadminanywhere.service.LocaleService;
import com.sysadminanywhere.service.ReportQueryService;
import com.sysadminanywhere.service.ReportBuilderService;
import com.sysadminanywhere.service.ReportBuilderService.Category;
import com.sysadminanywhere.service.ReportBuilderService.Column;
import com.sysadminanywhere.service.ReportBuilderService.Condition;
import com.sysadminanywhere.service.ReportBuilderService.Operator;
import com.sysadminanywhere.service.ReportBuilderService.MatchMode;
import com.sysadminanywhere.service.ReportPresetService;
import com.sysadminanywhere.service.ReportPresetService.Definition;
import com.vaadin.flow.component.button.Button;
import com.vaadin.flow.component.combobox.ComboBox;
import com.vaadin.flow.component.combobox.MultiSelectComboBox;
import com.vaadin.flow.component.confirmdialog.ConfirmDialog;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.dialog.Dialog;
import com.vaadin.flow.component.grid.Grid;
import com.vaadin.flow.component.html.Anchor;
import com.vaadin.flow.component.html.H2;
import com.vaadin.flow.component.html.Span;
import com.vaadin.flow.component.notification.Notification;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.orderedlayout.Scroller;
import com.vaadin.flow.component.orderedlayout.VerticalLayout;
import com.vaadin.flow.component.textfield.TextField;
import com.vaadin.flow.router.HasDynamicTitle;
import com.vaadin.flow.router.Route;
import com.vaadin.flow.router.RouteAlias;
import com.vaadin.flow.server.streams.DownloadHandler;
import com.vaadin.flow.server.streams.DownloadResponse;
import com.vaadin.flow.spring.security.AuthenticationContext;
import jakarta.annotation.security.RolesAllowed;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;

@RolesAllowed({"ADMIN", "READER"})
@Route("reports/builder")
@RouteAlias("reports/users/builder")
public class ReportBuilderView extends VerticalLayout implements HasDynamicTitle {
    private static final Logger log = LoggerFactory.getLogger(ReportBuilderView.class);

    private final ReportBuilderService builder;
    private final ReportQueryService reports;
    private final ReportPresetService presets;
    private final MessageSource messages;
    private final LocaleService locale;
    private final AuthenticationContext authentication;
    private final MultiSelectComboBox<Column> columns = new MultiSelectComboBox<>();
    private final ComboBox<Category> category = new ComboBox<>();
    private final List<ConditionRow> conditionRows = new ArrayList<>();
    private final VerticalLayout conditions = new VerticalLayout();
    private final ComboBox<MatchMode> mode = new ComboBox<>();
    private final ComboBox<Column> group = new ComboBox<>();
    private final ComboBox<String> saved = new ComboBox<>();
    private final VerticalLayout result = new VerticalLayout();

    public ReportBuilderView(ReportBuilderService builder, ReportQueryService reports,
                                 ReportPresetService presets, MessageSource messages, LocaleService locale,
                                 AuthenticationContext authentication) {
        this.builder = builder;
        this.reports = reports;
        this.presets = presets;
        this.messages = messages;
        this.locale = locale;
        this.authentication = authentication;
        setSizeFull();

        columns.setLabel(message("report_builder.columns"));
        columns.setItemLabelGenerator(column -> message(column.labelKey()));
        columns.setWidthFull();

        configureChoice(group, "report_builder.group", List.of());
        group.addValueChangeListener(event -> columns.setEnabled(event.getValue() == null));

        mode.setLabel(message("report_builder.match_mode"));
        mode.setItems(MatchMode.values());
        mode.setItemLabelGenerator(value -> message("report_builder.match_" + value.name().toLowerCase(Locale.ROOT)));
        mode.setValue(MatchMode.ALL);
        mode.setVisible(false);
        category.setLabel(message("report_builder.category"));
        category.setItems(Category.values());
        category.setItemLabelGenerator(value -> message(value.labelKey()));
        category.setValue(Category.USERS);
        configureCategory(Category.USERS);
        category.addValueChangeListener(event -> {
            if (event.getValue() == null) {
                category.setValue(event.getOldValue());
                return;
            }
            configureCategory(event.getValue());
        });
        Button addCondition = new Button(message("report_builder.add_condition"), event -> addCondition().field.focus());
        HorizontalLayout options = new HorizontalLayout(group, mode, addCondition);
        options.setAlignItems(Alignment.END);
        options.getStyle().set("flex-wrap", "wrap");

        conditions.setPadding(false);
        Scroller conditionList = new Scroller(conditions, Scroller.ScrollDirection.VERTICAL);
        conditionList.setWidthFull();
        conditionList.setMaxHeight("14rem");
        Button run = new Button(message("report_parameters.apply"), event -> build());
        result.setPadding(false);
        result.setSizeFull();

        add(new H2(getPageTitle()), presetControls(), category, columns, options, conditionList, run);
        addAndExpand(result);
    }

    private void configureCategory(Category selected) {
        group.clear();
        group.setItems(selected.columns().stream().filter(Column::isText).toList());
        columns.clear();
        columns.setItems(selected.columns());
        if (selected == Category.USERS) columns.select(Column.CN, Column.DISPLAY_NAME, Column.EMAIL);
        else columns.select(Column.CN, Column.DESCRIPTION);
        conditions.removeAll();
        conditionRows.clear();
        mode.setValue(MatchMode.ALL);
        mode.setVisible(false);
        result.removeAll();
    }

    private void configureChoice(ComboBox<Column> choice, String label, List<Column> items) {
        choice.setLabel(message(label));
        choice.setItems(items);
        choice.setItemLabelGenerator(column -> message(column.labelKey()));
        choice.setClearButtonVisible(true);
    }

    private ConditionRow addCondition() {
        ConditionRow row = new ConditionRow();
        conditionRows.add(row);
        conditions.add(row);
        mode.setVisible(conditionRows.size() > 1);
        return row;
    }

    private final class ConditionRow extends HorizontalLayout {
        private final ComboBox<Column> field = new ComboBox<>();
        private final ComboBox<Operator> operator = new ComboBox<>();
        private final TextField term = new TextField();
        private final DatePicker date = new DatePicker();

        private ConditionRow() {
            configureChoice(field, "report_builder.filter", category.getValue().columns());
            operator.setLabel(message("report_builder.operator"));
            operator.setItemLabelGenerator(value -> message("report_builder.op_" + value.name().toLowerCase(Locale.ROOT)));
            term.setLabel(message("report_builder.term"));
            term.setMaxLength(250);
            date.setLabel(message("report_builder.date"));
            date.setLocale(locale.getCurrentLocale());
            Button remove = new Button(message("report_builder.remove_condition"), event -> {
                conditionRows.remove(this);
                conditions.remove(this);
                mode.setVisible(conditionRows.size() > 1);
            });

            setAlignItems(Alignment.END);
            getStyle().set("flex-wrap", "wrap");
            add(field, operator, term, date, remove);
            updateOperators();
            field.addValueChangeListener(event -> updateOperators());
            operator.addValueChangeListener(event -> updateControls());
        }

        private void updateOperators() {
            Column selected = field.getValue();
            Operator previous = operator.getValue();
            List<Operator> available = selected == null ? List.of()
                    : Arrays.stream(Operator.values()).filter(value -> value.supports(selected)).toList();
            operator.setItems(available);
            operator.setEnabled(selected != null);
            if (selected != null) {
                operator.setValue(previous != null && available.contains(previous) ? previous : selected.isText() ? Operator.CONTAINS : Operator.ON);
            }
            updateControls();
        }

        private void updateControls() {
            Operator selected = operator.getValue();
            term.setVisible(selected != null && selected.requiresTerm());
            date.setVisible(selected != null && selected.requiresDate());
        }

        private String validationMessage() {
            if (field.isEmpty()) return "report_builder.select_field";
            if (operator.isEmpty()) return "report_builder.select_operator";
            if (operator.getValue().requiresTerm() && term.getValue().isBlank()) return "report_builder.enter_term";
            if (operator.getValue().requiresDate() && (date.isEmpty() || date.isInvalid())) return "report_builder.enter_date";
            return null;
        }

        private Condition condition() {
            return new Condition(field.getValue(), operator.getValue(), term.getValue(), date.getValue());
        }
    }

    private HorizontalLayout presetControls() {
        saved.setLabel(message("report_builder.preset"));
        saved.setClearButtonVisible(true);
        Button load = new Button(message("report_builder.load_preset"), event -> presetAction(this::loadPreset));
        Button saveChanges = new Button(message("report_builder.update_preset"), event -> presetAction(this::updatePreset));
        Button remove = new Button(message("report_builder.delete_preset"), event -> confirmDeletePreset());
        Button saveAs = new Button(message("report_builder.save_as_preset"), event -> saveNewPreset());
        List<Button> actions = List.of(load, saveChanges, remove);
        actions.forEach(button -> button.setEnabled(false));
        saved.addValueChangeListener(event -> actions.forEach(button -> button.setEnabled(event.getValue() != null)));
        HorizontalLayout toolbar = new HorizontalLayout(saved, load, saveAs, saveChanges, remove);
        toolbar.setAlignItems(Alignment.END);
        toolbar.getStyle().set("flex-wrap", "wrap");
        presetAction(() -> saved.setItems(presets.names()));
        return toolbar;
    }

    private void loadPreset() {
        presets.load(saved.getValue()).ifPresentOrElse(definition -> {
            category.setValue(definition.category());
            columns.setValue(definition.columns());
            group.setValue(definition.groupBy());
            mode.setValue(definition.mode());
            conditions.removeAll();
            conditionRows.clear();
            for (Condition condition : definition.conditions()) {
                ConditionRow row = addCondition();
                row.field.setValue(condition.column());
                row.operator.setValue(condition.operator());
                row.term.setValue(condition.term());
                row.date.setValue(condition.date());
            }
            mode.setVisible(conditionRows.size() > 1);
            result.removeAll();
        }, this::presetMissing);
    }

    private void updatePreset() {
        Definition definition = formDefinition();
        if (definition == null) return;
        if (presets.update(saved.getValue(), definition)) {
            Notification.show(message("report_builder.preset_saved"));
        } else {
            presetMissing();
        }
    }

    private void saveNewPreset() {
        Definition definition = formDefinition();
        if (definition == null) return;

        Dialog dialog = new Dialog();
        dialog.setHeaderTitle(message("report_builder.save_as_preset"));
        TextField name = new TextField(message("report_builder.preset_name"));
        name.setMaxLength(ReportPresetService.MAX_NAME_LENGTH);
        name.setRequiredIndicatorVisible(true);
        dialog.add(name);
        Button save = new Button(message("report_builder.save_preset"), event -> presetAction(() -> {
            String title = name.getValue().strip();
            if (title.isEmpty()) {
                name.setErrorMessage(message("report_builder.enter_preset_name"));
                name.setInvalid(true);
                return;
            }
            if (!presets.create(title, definition)) {
                name.setErrorMessage(message("report_builder.preset_exists"));
                name.setInvalid(true);
                return;
            }
            dialog.close();
            saved.setItems(presets.names());
            saved.setValue(title);
            Notification.show(message("report_builder.preset_saved"));
        }));
        dialog.getFooter().add(save);
        dialog.open();
        name.focus();
    }

    private void confirmDeletePreset() {
        String name = saved.getValue();
        ConfirmDialog confirmation = new ConfirmDialog();
        confirmation.setHeader(message("report_builder.delete_preset"));
        confirmation.setText(message("report_builder.delete_preset_confirm", name));
        confirmation.setCancelable(true);
        confirmation.setConfirmText(message("report_builder.delete_preset"));
        confirmation.addConfirmListener(event -> presetAction(() -> {
            if (presets.delete(name)) {
                saved.clear();
                saved.setItems(presets.names());
            } else {
                presetMissing();
            }
        }));
        confirmation.open();
    }

    private void presetMissing() {
        saved.clear();
        saved.setItems(presets.names());
        Notification.show(message("report_builder.preset_missing"));
    }

    private void presetAction(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException exception) {
            log.warn("Unable to manage user report presets", exception);
            Notification.show(message("report_builder.preset_error"));
        }
    }

    private Definition formDefinition() {
        if (group.getValue() == null && columns.isEmpty()) {
            Notification.show(message("report_builder.select_columns"));
            return null;
        }
        List<Condition> activeConditions = new ArrayList<>();
        for (int i = 0; i < conditionRows.size(); i++) {
            ConditionRow row = conditionRows.get(i);
            String error = row.validationMessage();
            if (error != null) {
                Notification.show(message("report_builder.condition_error", i + 1, message(error)));
                return null;
            }
            activeConditions.add(row.condition());
        }
        MatchMode matchMode = mode.getValue() == null ? MatchMode.ALL : mode.getValue();
        return new Definition(columns.getSelectedItems(), activeConditions, matchMode, group.getValue(), category.getValue());
    }

    private void build() {
        Definition definition = formDefinition();
        if (definition == null) return;
        result.removeAll();
        try {
            showResult(definition, builder.build(definition.category(), definition.columns(), definition.conditions(), definition.mode(), definition.groupBy()));
        } catch (RuntimeException exception) {
            log.warn("Unable to generate a custom report", exception);
            result.add(new Span(message(com.sysadminanywhere.service.DirectoryBrowseService
                    .directoryErrorKey(exception, "report_parameters.error"))));
        }
    }

    private void showResult(Definition definition, ReportBuilderService.Result data) {
        List<String> headers = data.headerKeys().stream().map(this::message).toList();
        Grid<PreviewRow> grid = new Grid<>();
        for (int i = 0; i < headers.size(); i++) {
            int index = i;
            grid.addColumn(row -> row.values().get(index)).setHeader(headers.get(i)).setResizable(true);
        }
        grid.setItems(IntStream.range(0, data.rows().size())
                .mapToObj(index -> new PreviewRow(index, data.rows().get(index))).toList());
        grid.setSizeFull();

        Anchor csv = new Anchor(DownloadHandler.fromInputStream(event -> {
            byte[] bytes = reports.csv(headers, data.rows()).getBytes(StandardCharsets.UTF_8);
            return new DownloadResponse(new ByteArrayInputStream(bytes), "custom-" + definition.category().entry() + "-report.csv", "text/csv; charset=UTF-8", bytes.length);
        }), message("report_parameters.csv"));
        HorizontalLayout actions = new HorizontalLayout(new Span(message("report_builder.matched", data.matchedObjects())), csv);
        if (authentication.hasRole("ADMIN")) {
            actions.add(new Button(message("report_parameters.schedule"), event ->
                    getUI().flatMap(ui -> ui.navigate(ScheduledReportsView.class))
                            .ifPresent(view -> view.createFromCustomReport(definition))));
        }
        actions.setAlignItems(Alignment.CENTER);
        actions.getStyle().set("flex-wrap", "wrap");
        result.add(actions);
        result.addAndExpand(grid);
    }

    private record PreviewRow(int index, List<String> values) {}

    private String message(String key, Object... args) {
        return messages.getMessage(key, args, locale.getCurrentLocale());
    }

    @Override
    public String getPageTitle() {
        return message("report_builder.title");
    }
}
