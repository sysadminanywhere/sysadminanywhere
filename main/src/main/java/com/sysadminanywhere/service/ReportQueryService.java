package com.sysadminanywhere.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.common.directory.model.UserEntry;
import com.sysadminanywhere.domain.ObjectToListMapConverter;
import com.sysadminanywhere.model.ReportItem;
import com.sysadminanywhere.model.ReportParameters;
import lombok.RequiredArgsConstructor;
import org.springframework.context.MessageSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.*;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
@RequiredArgsConstructor
public class ReportQueryService {
    private final ObjectMapper objectMapper;
    private final UsersService usersService;
    private final ComputersService computersService;
    private final GroupsService groupsService;
    private final PrintersService printersService;
    private final ContactsService contactsService;
    private final MessageSource messageSource;

    public record Result(List<?> objects, String[] attributes, String[] names, String name, String description, boolean incomplete) {
        public List<Map<String, Object>> rows() {
            return ObjectToListMapConverter.convertToListMap(objects, attributes);
        }
    }

    public Result query(String entry, ReportItem report, ReportParameters parameters, Locale locale) {
        return query(entry, report, parameters, locale, false);
    }

    Result query(String entry, ReportItem report, ReportParameters parameters, Locale locale, boolean includeUserIds) {
        return query(entry, report, parameters, locale, includeUserIds, this::loadObjects,
                () -> usersService.getLdapService().getMaxPwdAgeDays());
    }

    Result queryForSchedule(String entry, ReportItem report, ReportParameters parameters, Locale locale,
                            ReportDirectoryClient directory, String token) {
        return query(entry, report, parameters, locale, true,
                (category, filter, attributes) -> directory.entries(category, token, filter, attributes),
                () -> directory.maxPwdAgeDays(token));
    }

    @FunctionalInterface
    private interface DirectoryQuery {
        List<?> load(String entry, String filter, String[] attributes);
    }

    private Result query(String entry, ReportItem report, ReportParameters parameters, Locale locale,
                         boolean includeUserIds, DirectoryQuery source, LongSupplier maxPwdAgeDays) {
        entry = entry.toLowerCase(Locale.ROOT);
        parameters = parameters == null ? ReportParameters.EMPTY : parameters;
        parameters.validate(entry, report.getId());
        String[] attributes = reportAttributes(entry, report);
        String[] fetchAttributes = attributes;
        if (includeUserIds && "users".equals(entry)) {
            fetchAttributes = Arrays.copyOf(attributes, attributes.length + 1);
            fetchAttributes[attributes.length] = "objectGUID";
        }
        List<?> objects = source.load(entry, resolveFilter(report.getFilter(), maxPwdAgeDays), fetchAttributes);
        Integer days = parameters.inactiveDays();
        LocalDate from = parameters.createdFrom();
        LocalDate to = parameters.createdTo();
        boolean incomplete = objects.stream().anyMatch(row -> row instanceof UserEntry user &&
                ((days != null && user.getLastLogon() == null)
                || ((from != null || to != null) && user.getCreated() == null)));
        if (days != null) {
            LocalDateTime cutoff = LocalDateTime.now(ZoneOffset.UTC).minusDays(days);
            objects = objects.stream().map(UserEntry.class::cast)
                    .filter(user -> user.getLastLogon() != null && user.getLastLogon().isBefore(cutoff)).toList();
        }
        if (from != null || to != null) {
            objects = objects.stream().map(UserEntry.class::cast).filter(user -> {
                if (user.getCreated() == null) return false;
                LocalDate date = user.getCreated().toLocalDate();
                return (from == null || !date.isBefore(from)) && (to == null || !date.isAfter(to));
            }).toList();
        }

        String[] names = Arrays.stream(report.getNames())
                .map(key -> messageSource.getMessage(key, null, locale)).toArray(String[]::new);
        return new Result(objects, attributes, names, messageSource.getMessage(report.getName(), null, locale),
                messageSource.getMessage(report.getDescription(), null, locale), incomplete);
    }

    public List<ReportItem> templates(String entry) {
        if (entry == null || !Set.of("users", "computers", "groups", "printers", "contacts").contains(entry.toLowerCase(Locale.ROOT))) {
            return List.of();
        }
        try (var stream = new ClassPathResource("reports/" + entry.toLowerCase(Locale.ROOT) + ".json").getInputStream()) {
            return List.of(objectMapper.readValue(stream, ReportItem[].class));
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    public ReportItem template(String entry, String reportId) {
        return templates(entry).stream().filter(item -> item.getId().equalsIgnoreCase(reportId)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown report: " + entry + "/" + reportId));
    }

    private String[] reportAttributes(String entry, ReportItem report) {
        Class<?> type = switch (entry.toLowerCase(Locale.ROOT)) {
            case "users" -> com.sysadminanywhere.common.directory.model.UserEntry.class;
            case "computers" -> com.sysadminanywhere.common.directory.model.ComputerEntry.class;
            case "groups" -> com.sysadminanywhere.common.directory.model.GroupEntry.class;
            case "printers" -> com.sysadminanywhere.common.directory.model.PrinterEntry.class;
            case "contacts" -> com.sysadminanywhere.common.directory.model.ContactEntry.class;
            default -> throw new IllegalArgumentException("Unsupported report category: " + entry);
        };
        List<String> attributes = new ArrayList<>();
        for (String column : report.getColumns()) {
            for (java.lang.reflect.Field field : type.getDeclaredFields()) {
                if (!field.getName().equalsIgnoreCase(column)) continue;
                com.sysadminanywhere.common.directory.model.AD ad = field.getAnnotation(com.sysadminanywhere.common.directory.model.AD.class);
                if (ad != null) attributes.add(ad.name());
                break;
            }
        }
        return attributes.toArray(String[]::new);
    }

    List<?> loadObjects(String entry, String filter, String[] attributes) {
        return switch (entry.toLowerCase(Locale.ROOT)) {
            case "users" -> usersService.getAllOrThrow(filter, attributes);
            case "computers" -> computersService.getAllOrThrow(filter, attributes);
            case "groups" -> groupsService.getAllOrThrow(filter, attributes);
            case "printers" -> printersService.getAllOrThrow(filter, attributes);
            case "contacts" -> contactsService.getAllOrThrow(filter, attributes);
            default -> throw new IllegalArgumentException("Unsupported report category: " + entry);
        };
    }

    private String resolveFilter(String filter, LongSupplier maxPwdAgeDays) {
        if (filter == null) return "";
        Matcher matcher = Pattern.compile("\\{([^:}]+):([^}]+)\\}").matcher(filter);
        StringBuffer resolved = new StringBuffer();
        while (matcher.find()) {
            String key = matcher.group(1).trim();
            long value = Long.parseLong(matcher.group(2).trim());
            String replacement = switch (key) {
                case "days" -> fileTime(value).toString();
                case "maxPwdAgeDays" -> {
                    long age = maxPwdAgeDays.getAsLong();
                    if (age <= 0) yield null;
                    yield fileTime(age - value).toString();
                }
                default -> matcher.group(0);
            };
            if (replacement == null) return "(!(objectClass=*))";
            matcher.appendReplacement(resolved, Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(resolved);
        return resolved.toString();
    }

    private Long fileTime(long days) {
        long seconds = java.time.Instant.now().minusSeconds(days * 86400L).getEpochSecond() + 11644473600L;
        return seconds * 10_000_000L;
    }

    public String csv(Result result) {
        var rows = result.rows().stream().map(row -> Arrays.stream(result.attributes())
                .map(attribute -> Objects.toString(row.get(attribute), "")).toList());
        return csv(List.of(result.names()), rows);
    }

    public String csv(List<String> names, List<List<String>> rows) {
        return csv(names, rows.stream());
    }

    public static String csv(List<String> names, Stream<List<String>> rows) {
        StringBuilder csv = new StringBuilder();
        csv.append(names.stream().map(ReportQueryService::escapeCsv).collect(Collectors.joining(","))).append('\n');
        rows.forEachOrdered(row -> csv.append(row.stream().map(ReportQueryService::escapeCsv)
                .collect(Collectors.joining(","))).append('\n'));
        return csv.toString();
    }

    private static String escapeCsv(String text) {
        if (text.stripLeading().matches("(?s)^[=+@-].*") || text.startsWith("\t") || text.startsWith("\r") || text.startsWith("\n")) {
            text = "'" + text;
        }
        return '"' + text.replace("\"", "\"\"") + '"';
    }

}
