package com.sysadminanywhere.views.reports;

import com.sysadminanywhere.model.ReportParameters;
import com.vaadin.flow.component.datepicker.DatePicker;
import com.vaadin.flow.component.orderedlayout.HorizontalLayout;
import com.vaadin.flow.component.textfield.IntegerField;

import java.util.Locale;
import java.util.function.Function;

final class ReportParameterFields extends HorizontalLayout {
    private final IntegerField inactiveDays;
    private final DatePicker createdFrom;
    private final DatePicker createdTo;

    ReportParameterFields(Function<String, String> message, Locale locale) {
        inactiveDays = new IntegerField(message.apply("report_parameters.inactive_days"));
        inactiveDays.setHelperText(message.apply("report_parameters.inactive_help"));
        inactiveDays.setMin(1);
        inactiveDays.setMax(ReportParameters.MAX_INACTIVE_DAYS);
        createdFrom = new DatePicker(message.apply("report_parameters.created_from"));
        createdTo = new DatePicker(message.apply("report_parameters.created_to"));
        createdFrom.setLocale(locale);
        createdTo.setLocale(locale);
        getStyle().set("flex-wrap", "wrap");
        add(inactiveDays, createdFrom, createdTo);
    }

    void configure(String entry, String id, ReportParameters parameters) {
        inactiveDays.setVisible(ReportParameters.supportsInactiveDays(entry, id));
        createdFrom.setVisible(ReportParameters.supportsCreationPeriod(entry, id));
        createdTo.setVisible(createdFrom.isVisible());
        setVisible(inactiveDays.isVisible() || createdFrom.isVisible());
        ReportParameters values = parameters == null ? ReportParameters.EMPTY : parameters;
        if (values.inactiveDays() == null) inactiveDays.clear();
        else inactiveDays.setValue(values.inactiveDays());
        createdFrom.setValue(values.createdFrom());
        createdTo.setValue(values.createdTo());
    }

    ReportParameters values() {
        if ((inactiveDays.isVisible() && inactiveDays.isInvalid())
                || (createdFrom.isVisible() && (createdFrom.isInvalid() || createdTo.isInvalid()))) {
            throw new IllegalArgumentException("Invalid report parameters");
        }
        return new ReportParameters(inactiveDays.isVisible() ? inactiveDays.getValue() : null,
                createdFrom.isVisible() ? createdFrom.getValue() : null,
                createdTo.isVisible() ? createdTo.getValue() : null);
    }
}
