package com.sysadminanywhere.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.common.directory.DirectoryProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

class ScheduleRecoveryTest {
    @TempDir Path data;

    @Test
    void restoredSchedulesWithIdenticalIdsStayInTheirOwnDirectory() throws Exception {
        var mapper = new ObjectMapper().findAndRegisterModules();
        var providers = List.of(DirectoryProvider.AD, DirectoryProvider.FREEIPA, DirectoryProvider.OPENLDAP);
        Path output = data.resolve("scheduled-reports");
        for (var provider : providers) {
            String folder = provider == DirectoryProvider.AD ? "" : provider.name().toLowerCase(Locale.ROOT);
            String prefix = folder.isEmpty() ? "" : folder + "-";
            Path file = Files.createDirectories(output.resolve(folder)).resolve("same-run.csv");
            Files.writeString(file, provider.name());
            mapper.writeValue(data.resolve(prefix + "scheduled-reports.json").toFile(),
                    List.of(Map.of("id", "same", "name", provider.name())));
            mapper.writeValue(data.resolve(prefix + "scheduled-report-runs.json").toFile(),
                    List.of(Map.of("configId", "same", "status", "COMPLETED", "filePath", file.toString())));
        }
        var services = providers.stream().map(provider -> {
            var service = new ScheduledReportService(mapper, null, null, null, null, null, null, "",
                    data.resolve("scheduled-reports.json").toString(),
                    data.resolve("scheduled-report-runs.json").toString(), output.toString());
            service.configureCatalog(provider, mock(CatalogReports.class));
            return service;
        }).toList();
        for (int i = 0; i < providers.size(); i++) {
            var service = services.get(i);
            assertEquals(1, service.list().size());
            assertEquals(providers.get(i).name(), service.list().get(0).getName());
            assertEquals(1, service.runs().size());
            var run = service.runs().get(0);
            assertEquals(providers.get(i).name(), Files.readString(service.findRunFile(run).orElseThrow()));
            for (var other : services) {
                assertEquals(service == other, other.findRunFile(run).isPresent());
            }
        }
    }
}
