package com.sysadminanywhere.service;

import com.sysadminanywhere.common.directory.model.UserEntry;
import com.sysadminanywhere.model.ReportItem;
import com.sysadminanywhere.model.ReportParameters;

import java.util.*;

public record UserReportSnapshot(String reportId, String filter, ReportParameters parameters,
                                 List<String> columns, Map<UUID, List<String>> users) {

    public record Change(String kind, UUID id, List<String> before, List<String> after) {}

    static Optional<UserReportSnapshot> capture(ReportItem template, ReportParameters parameters,
                                                ReportQueryService.Result result) {
        Map<UUID, List<String>> users = new LinkedHashMap<>();
        var rows = result.rows();
        for (int i = 0; i < result.objects().size(); i++) {
            if (!(result.objects().get(i) instanceof UserEntry user) || user.getObjectGUID() == null) {
                return Optional.empty();
            }
            Map<String, Object> row = rows.get(i);
            List<String> values = Arrays.stream(result.attributes())
                    .map(attribute -> Objects.toString(row.get(attribute), "")).toList();
            if (users.putIfAbsent(user.getObjectGUID(), values) != null) return Optional.empty();
        }
        return Optional.of(new UserReportSnapshot(template.getId(), template.getFilter(),
                parameters == null ? ReportParameters.EMPTY : parameters,
                List.of(result.attributes()), users));
    }

    public Optional<List<Change>> changesSince(UserReportSnapshot previous) {
        if (!reportId.equals(previous.reportId) || !Objects.equals(filter, previous.filter)
                || !parameters.equals(previous.parameters) || !columns.equals(previous.columns)) {
            return Optional.empty();
        }
        List<Change> changes = new ArrayList<>();
        users.forEach((id, values) -> {
            List<String> before = previous.users.get(id);
            if (before == null) changes.add(new Change("added", id, List.of(), values));
            else if (!before.equals(values)) changes.add(new Change("changed", id, before, values));
        });
        previous.users.forEach((id, values) -> {
            if (!users.containsKey(id)) changes.add(new Change("removed", id, values, List.of()));
        });
        return Optional.of(changes);
    }
}
