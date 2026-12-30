package com.sysadminanywhere.controller;

import com.sysadminanywhere.model.ScheduledReportConfig;
import com.sysadminanywhere.model.ScheduledReportRun;
import com.sysadminanywhere.service.ScheduledReportService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.web.csrf.CsrfToken;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/reports/schedules")
public class ScheduleController {
    private final ScheduledReportService service;

    public ScheduleController(ScheduledReportService service) {
        this.service = service;
    }

    @GetMapping("/csrf")
    public Map<String, String> csrf(HttpServletRequest request) {
        CsrfToken token = (CsrfToken) request.getAttribute(CsrfToken.class.getName());
        return Map.of("header", token.getHeaderName(), "token", token.getToken());
    }

    @GetMapping
    public List<ScheduledReportConfig> list() {
        return service.list();
    }

    @GetMapping("/{id}")
    public ScheduledReportConfig get(@PathVariable UUID id) {
        return service.list().stream().filter(item -> id.toString().equals(item.getId()))
                .findFirst().orElseThrow(NotFound::new);
    }

    @PostMapping
    public ResponseEntity<ScheduledReportConfig> create(@RequestBody ScheduledReportConfig config) {
        if (config.getId() != null) throw new IllegalArgumentException();
        var saved = service.save(config);
        return ResponseEntity.created(URI.create("/api/reports/schedules/" + saved.getId())).body(saved);
    }

    @PutMapping("/{id}")
    public ScheduledReportConfig replace(@PathVariable UUID id, @RequestBody ScheduledReportConfig config) {
        if (config.getId() != null && !id.toString().equals(config.getId())) throw new IllegalArgumentException();
        synchronized (service) {
            config.setId(get(id).getId());
            return service.save(config);
        }
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable UUID id) {
        synchronized (service) {
            service.delete(get(id).getId());
        }
    }

    @PostMapping("/{id}/runs")
    public ResponseEntity<Run> run(@PathVariable UUID id,
            @SessionAttribute(value = "scheduleDirectoryToken", required = false) String token) {
        if (token == null || token.isBlank()) return ResponseEntity.status(401).build();
        var result = service.runNow(get(id).getId(), token);
        return ResponseEntity.ok(view(result));
    }

    @GetMapping("/runs")
    public List<Run> runs() {
        return service.runs().stream().map(this::view).toList();
    }

    public record Run(String configId, LocalDateTime startedAt, LocalDateTime finishedAt,
                      String status, String file) {}

    private Run view(ScheduledReportRun run) {
        String file = service.findRunFile(run).map(path -> path.getFileName().toString()).orElse(null);
        return new Run(run.getConfigId(), run.getStartedAt(), run.getFinishedAt(), run.getStatus(), file);
    }

    @GetMapping("/files/{name}")
    public ResponseEntity<FileSystemResource> download(@PathVariable String name) {
        Path file = service.runs().stream().flatMap(run -> service.findRunFile(run).stream())
                .filter(path -> name.equals(path.getFileName().toString()))
                .findFirst().orElseThrow(NotFound::new);
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment")
                .body(new FileSystemResource(file));
    }

    @ExceptionHandler(IllegalArgumentException.class)
    @ResponseStatus(HttpStatus.BAD_REQUEST)
    public void invalidSchedule() {}

    @ExceptionHandler(NotFound.class)
    @ResponseStatus(HttpStatus.NOT_FOUND)
    public void missing() {}

    private static class NotFound extends RuntimeException {}
}
