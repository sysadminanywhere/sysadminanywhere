package com.sysadminanywhere.model;

import com.sysadminanywhere.service.ReportPresetService.Definition;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.DayOfWeek;
import java.time.ZoneId;

@Data
@NoArgsConstructor
public class ScheduledReportConfig {
    public static final String CUSTOM_REPORT_ID = "custom";

    private String id;
    private boolean enabled;
    private String entry;
    private String reportId;
    private String frequency;
    private int hour;
    private int minute;
    private DayOfWeek dayOfWeek;
    private String timeZone;
    private String format;
    private String recipients;
    private ReportParameters parameters;
    private String name;
    private Definition definition;

    public DayOfWeek scheduledDay() {
        return dayOfWeek == null ? DayOfWeek.MONDAY : dayOfWeek;
    }

    public ZoneId scheduleZone() {
        return timeZone == null || timeZone.isBlank() ? ZoneId.systemDefault() : ZoneId.of(timeZone.strip());
    }

    public boolean weekly() {
        return "WEEKLY".equalsIgnoreCase(frequency);
    }

    public ScheduledReportConfig(String id, boolean enabled, String entry, String reportId,
                                 String frequency, int hour, int minute, String format, String recipients) {
        this.id = id;
        this.enabled = enabled;
        this.entry = entry;
        this.reportId = reportId;
        this.frequency = frequency;
        this.hour = hour;
        this.minute = minute;
        this.format = format;
        this.recipients = recipients;
    }
}
