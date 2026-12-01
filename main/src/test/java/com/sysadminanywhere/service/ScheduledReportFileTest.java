package com.sysadminanywhere.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.model.ScheduledReportRun;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScheduledReportFileTest {
    @TempDir
    Path temporaryDirectory;

    @Test
    void resolvesOnlyAvailableReportFilesInsideTheOutputDirectory() throws IOException {
        Path output = Files.createDirectory(temporaryDirectory.resolve("reports"));
        var service = new ScheduledReportService(new ObjectMapper(), null, null, null, null, null, null, "",
                temporaryDirectory.resolve("config.json").toString(),
                temporaryDirectory.resolve("runs.json").toString(), output.toString());
        Path report = Files.writeString(output.resolve("schedule-123.csv"), "name\n");
        Path outside = Files.writeString(temporaryDirectory.resolve("schedule-456.csv"), "private");
        var run = new ScheduledReportRun("schedule", null, null, "WARNING", report.toString(), "Mail unavailable");

        assertEquals(report.toRealPath(), service.findRunFile(run).orElseThrow());

        run.setStatus("FAILED");
        assertTrue(service.findRunFile(run).isEmpty());

        run.setStatus("COMPLETED");
        run.setFilePath(output.resolve("..").resolve(outside.getFileName()).toString());
        assertTrue(service.findRunFile(run).isEmpty());

        run.setFilePath(report.toString());
        run.setConfigId("another-schedule");
        assertTrue(service.findRunFile(run).isEmpty());

        run.setConfigId("schedule");
        Files.delete(report);
        assertTrue(service.findRunFile(run).isEmpty());
    }
}
