package com.sysadminanywhere.model;

import java.time.LocalDate;

public record ReportParameters(Integer inactiveDays, LocalDate createdFrom, LocalDate createdTo) {
    public static final ReportParameters EMPTY = new ReportParameters(null, null, null);
    public static final int MAX_INACTIVE_DAYS = 36500;

    public static boolean supportsInactiveDays(String entry, String id) {
        return "users".equalsIgnoreCase(entry) && "lastlogon".equalsIgnoreCase(id);
    }

    public static boolean supportsCreationPeriod(String entry, String id) {
        return "users".equalsIgnoreCase(entry) && "created".equalsIgnoreCase(id);
    }

    public void validate(String entry, String id) {
        if (inactiveDays != null && (!supportsInactiveDays(entry, id)
                || inactiveDays < 1 || inactiveDays > MAX_INACTIVE_DAYS)) {
            throw new IllegalArgumentException("Invalid inactivity period");
        }
        if ((createdFrom != null || createdTo != null) && !supportsCreationPeriod(entry, id)) {
            throw new IllegalArgumentException("This report does not support a creation period");
        }
        if (createdFrom != null && createdTo != null && createdFrom.isAfter(createdTo)) {
            throw new IllegalArgumentException("The start date must precede or equal the end date");
        }
    }
}
