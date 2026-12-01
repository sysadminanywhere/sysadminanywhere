package com.sysadminanywhere.service;

import com.sysadminanywhere.domain.ObjectToListMapConverter;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
public class ReportBuilderService {
    private static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final ReportQueryService queries;

    public enum Category {
        USERS("main_layout.users", Column.CN, Column.DISPLAY_NAME, Column.ACCOUNT, Column.DESCRIPTION,
                Column.EMAIL, Column.DEPARTMENT, Column.COMPANY, Column.MANAGER, Column.OFFICE_PHONE, Column.CREATED, Column.LAST_LOGON),
        COMPUTERS("main_layout.computers", Column.CN, Column.ACCOUNT, Column.DESCRIPTION, Column.CREATED, Column.LAST_LOGON,
                Column.OPERATING_SYSTEM, Column.OS_SERVICE_PACK, Column.DNS_HOST_NAME, Column.LOCATION, Column.MANAGED_BY),
        GROUPS("main_layout.groups", Column.CN, Column.ACCOUNT, Column.DESCRIPTION, Column.CREATED, Column.MANAGED_BY),
        PRINTERS("main_layout.printers", Column.CN, Column.DESCRIPTION, Column.CREATED, Column.SERVER, Column.DRIVER, Column.PRINTER_NAME),
        CONTACTS("main_layout.contacts", Column.CN, Column.DISPLAY_NAME, Column.DESCRIPTION, Column.EMAIL,
                Column.DEPARTMENT, Column.COMPANY, Column.OFFICE_PHONE, Column.CREATED);

        private final String labelKey;
        private final List<Column> columns;

        Category(String labelKey, Column... columns) {
            this.labelKey = labelKey;
            this.columns = List.of(columns);
        }

        public String entry() { return name().toLowerCase(Locale.ROOT); }
        public String labelKey() { return labelKey; }
        public List<Column> columns() { return columns; }
    }

    public enum Column {
        CN("cn", "reports.columns.cn"),
        DISPLAY_NAME("displayname", "reports.columns.display_name"),
        ACCOUNT("samaccountname", "add_user_dialog.account_name"),
        DESCRIPTION("description", "reports.columns.description"),
        EMAIL("mail", "reports.columns.email"),
        DEPARTMENT("department", "organization.department"),
        COMPANY("company", "reports.columns.company"),
        MANAGER("manager", "reports.columns.manager"),
        OFFICE_PHONE("telephonenumber", "reports.columns.office_phone"),
        CREATED("whencreated", "reports.columns.created"),
        LAST_LOGON("lastlogon", "reports.columns.last_logon"),
        OPERATING_SYSTEM("operatingsystem", "reports.columns.operating_system"),
        OS_SERVICE_PACK("operatingsystemservicepack", "reports.columns.operating_system_service_pack"),
        DNS_HOST_NAME("dnshostname", "reports.columns.dns_host_name"),
        LOCATION("location", "reports.columns.location"),
        MANAGED_BY("managedby", "reports.columns.managed_by"),
        SERVER("servername", "reports.columns.server_name"),
        DRIVER("drivername", "reports.columns.driver_name"),
        PRINTER_NAME("printername", "report_builder.printer_name");

        private final String attribute;
        private final String labelKey;

        Column(String attribute, String labelKey) {
            this.attribute = attribute;
            this.labelKey = labelKey;
        }

        public String labelKey() {
            return labelKey;
        }

        public boolean isText() {
            return this != CREATED && this != LAST_LOGON;
        }
    }

    public enum Operator {
        CONTAINS, EQUALS, BEFORE, ON, AFTER, EMPTY, NOT_EMPTY;

        public boolean requiresTerm() {
            return this == CONTAINS || this == EQUALS;
        }

        public boolean requiresDate() {
            return this == BEFORE || this == ON || this == AFTER;
        }

        public boolean supports(Column column) {
            return !(requiresTerm() && !column.isText() || requiresDate() && column.isText());
        }
    }

    public enum MatchMode { ALL, ANY }

    public record Condition(Column column, Operator operator, String term, LocalDate date) {
        public Condition(Column column, Operator operator, String term) {
            this(column, operator, term, null);
        }

        public Condition {
            if (column == null || operator == null || !operator.supports(column)
                    || (operator.requiresTerm() && (term == null || term.isBlank()))
                    || (operator.requiresDate() && date == null)) {
                throw new IllegalArgumentException("Invalid report condition");
            }
            term = switch (operator) {
                case CONTAINS, EQUALS -> term.strip();
                default -> "";
            };
            if (!operator.requiresDate()) date = null;
        }

        private boolean matches(Map<String, Object> row) {
            Object value = row.get(column.attribute);
            return switch (operator) {
                case CONTAINS -> Objects.toString(value, "").toLowerCase(Locale.ROOT).contains(term.toLowerCase(Locale.ROOT));
                case EQUALS -> Objects.toString(value, "").strip().equalsIgnoreCase(term);
                case BEFORE -> value instanceof LocalDateTime time && time.toLocalDate().isBefore(date);
                case ON -> value instanceof LocalDateTime time && time.toLocalDate().equals(date);
                case AFTER -> value instanceof LocalDateTime time && time.toLocalDate().isAfter(date);
                case EMPTY -> Objects.toString(value, "").isBlank();
                case NOT_EMPTY -> !Objects.toString(value, "").isBlank();
            };
        }
    }

    public record Result(List<String> headerKeys, List<List<String>> rows, int matchedObjects) {}

    public Result build(Category category, Set<Column> columns, List<Condition> conditions, MatchMode mode, Column groupBy) {
        return build(category, columns, conditions, mode, groupBy,
                attributes -> queries.loadObjects(category.entry(), "", attributes));
    }

    Result buildForSchedule(Category category, Set<Column> columns, List<Condition> conditions, MatchMode mode,
                            Column groupBy, ReportDirectoryClient directory, String apiToken) {
        return build(category, columns, conditions, mode, groupBy,
                attributes -> directory.entries(category.entry(), apiToken, "", attributes));
    }

    private Result build(Category category, Set<Column> columns, List<Condition> conditions, MatchMode mode,
                         Column groupBy, Function<String[], List<?>> loadObjects) {
        if (groupBy == null && columns.isEmpty()) throw new IllegalArgumentException("Select at least one column");
        if (groupBy != null && !groupBy.isText()) throw new IllegalArgumentException("Invalid group column");
        Objects.requireNonNull(mode, "Match mode is required");

        List<Column> selected = category.columns().stream().filter(columns::contains).toList();
        EnumSet<Column> requested = EnumSet.noneOf(Column.class);
        if (groupBy == null) requested.addAll(columns);
        else requested.add(groupBy);
        conditions.forEach(condition -> requested.add(condition.column()));
        if (!category.columns().containsAll(columns) || !category.columns().containsAll(requested)) {
            throw new IllegalArgumentException("Invalid report column");
        }
        String[] attributes = requested.stream().map(column -> column.attribute).toArray(String[]::new);
        var rows = ObjectToListMapConverter.convertToRawListMap(loadObjects.apply(attributes), attributes);
        var filtered = conditions.isEmpty() ? rows : rows.stream().filter(row -> matches(row, conditions, mode)).toList();

        if (groupBy == null) {
            return new Result(selected.stream().map(Column::labelKey).toList(),
                    filtered.stream().map(row -> selected.stream().map(column -> value(row, column)).toList()).toList(),
                    filtered.size());
        }

        Map<String, Integer> counts = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (var row : filtered) counts.merge(value(row, groupBy).strip(), 1, Integer::sum);
        String countKey = category == Category.USERS ? "report_builder.users_count" : "report_builder.objects_count";
        return new Result(List.of(groupBy.labelKey(), countKey),
                counts.entrySet().stream().map(item -> List.of(item.getKey(), item.getValue().toString())).toList(),
                filtered.size());
    }

    private boolean matches(Map<String, Object> row, List<Condition> conditions, MatchMode mode) {
        return switch (mode) {
            case ALL -> conditions.stream().allMatch(condition -> condition.matches(row));
            case ANY -> conditions.stream().anyMatch(condition -> condition.matches(row));
        };
    }

    private String value(Map<String, Object> row, Column column) {
        Object value = row.get(column.attribute);
        return value instanceof LocalDateTime time ? time.format(DATE_TIME_FORMAT) : Objects.toString(value, "");
    }
}
