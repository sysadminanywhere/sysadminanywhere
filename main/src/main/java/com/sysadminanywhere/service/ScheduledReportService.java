package com.sysadminanywhere.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sysadminanywhere.model.ReportItem;
import com.sysadminanywhere.model.ScheduledReportConfig;
import com.sysadminanywhere.model.ScheduledReportRun;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.MessageSource;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

@Slf4j
@Service
public class ScheduledReportService {
    private com.sysadminanywhere.common.directory.DirectoryProvider provider =
            com.sysadminanywhere.common.directory.DirectoryProvider.AD;

    private CatalogReports catalogReports;

    @org.springframework.beans.factory.annotation.Autowired
    void configureCatalog(@Value("${app.directory.provider}") com.sysadminanywhere.common.directory.DirectoryProvider provider,
                          CatalogReports catalogReports) {
        this.provider = provider;
        switch (provider) {
            case FREEIPA, OPENLDAP -> {
                this.catalogReports = catalogReports;
                String prefix = provider.name().toLowerCase(Locale.ROOT);
                configPath = configPath.resolveSibling(prefix + "-" + configPath.getFileName());
                runsPath = runsPath.resolveSibling(prefix + "-" + runsPath.getFileName());
                outputDirectory = outputDirectory.resolve(prefix);
            }
            default -> { }
        }
    }

    public boolean isCatalog() {
        return catalogReports != null;
    }

    private boolean supportsSchedules() {
        return isCatalog() || provider == com.sysadminanywhere.common.directory.DirectoryProvider.AD;
    }

    private void requireSchedules() {
        if (!supportsSchedules()) throw new IllegalStateException("Scheduled reports unavailable for this directory");
    }

    private final ObjectMapper objectMapper;
    private final ReportQueryService reports;
    private final ReportGeneratorService reportGeneratorService;
    private final ReportBuilderService reportBuilder;
    private final MessageSource messages;
    private final ReportDirectoryClient directory;
    private final String directoryApiToken;
    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    @Value("${reports.scheduler.mail-from:}")
    private String mailFrom = "";
    @Value("${spring.mail.username:}")
    private String mailUsername = "";
    @Value("${spring.mail.host:}")
    private String mailHost = "";
    private Path configPath;
    private Path runsPath;
    private Path outputDirectory;
    private final Map<String, LocalDate> lastRunDates = new ConcurrentHashMap<>();

    public ScheduledReportService(ObjectMapper objectMapper, ReportQueryService reports,
                                  ReportGeneratorService reportGeneratorService, ReportBuilderService reportBuilder,
                                  MessageSource messages, ObjectProvider<JavaMailSender> mailSenderProvider,
                                  ReportDirectoryClient directory,
                                  @Value("${REPORTS_DIRECTORY_API_TOKEN:}") String directoryApiToken,
                                  @Value("${reports.scheduler.config-path:${user.dir}/data/scheduled-reports.json}") String configPath,
                                  @Value("${reports.scheduler.runs-path:${user.dir}/data/scheduled-report-runs.json}") String runsPath,
                                  @Value("${reports.scheduler.output-dir:${user.dir}/data/scheduled-reports}") String outputDirectory) {
        this.objectMapper = objectMapper;
        this.reports = reports;
        this.reportGeneratorService = reportGeneratorService;
        this.reportBuilder = reportBuilder;
        this.messages = messages;
        this.directory = directory;
        this.directoryApiToken = directoryApiToken.strip();
        this.mailSenderProvider = mailSenderProvider;
        this.configPath = Paths.get(configPath);
        this.runsPath = Paths.get(runsPath);
        this.outputDirectory = Paths.get(outputDirectory);
    }

    public synchronized List<ScheduledReportConfig> list() {
        return read(configPath, new TypeReference<>() {});
    }

    public synchronized List<ScheduledReportRun> runs() {
        List<ScheduledReportRun> stored = read(runsPath, new TypeReference<List<ScheduledReportRun>>() {});
        return stored.stream()
                .sorted(Comparator.comparing(ScheduledReportRun::getStartedAt,
                        Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(100)
                .toList();
    }

    public Optional<Path> findRunFile(ScheduledReportRun run) {
        if (run.getFilePath() == null || run.getConfigId() == null
                || !Set.of("COMPLETED", "WARNING").contains(Objects.toString(run.getStatus(), ""))) {
            return Optional.empty();
        }
        try {
            Path root = outputDirectory.toRealPath();
            Path stored = Path.of(run.getFilePath()).toAbsolutePath().normalize();
            if (stored.getParent() == null || !root.equals(stored.getParent().toRealPath())) {
                return Optional.empty();
            }
            Path file = root.resolve(stored.getFileName());
            if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)) return Optional.empty();
            String name = file.getFileName().toString();
            if (name.startsWith(run.getConfigId() + "-") && (name.endsWith(".csv") || name.endsWith(".pdf"))) {
                return Optional.of(file);
            }
        } catch (IOException | InvalidPathException exception) {
            return Optional.empty();
        }
        return Optional.empty();
    }

    public record RunComparison(LocalDateTime previousStart, List<String> columns,
                                List<UserReportSnapshot.Change> changes) {}

    public Optional<RunComparison> compareWithPrevious(ScheduledReportRun run) {
        Optional<UserReportSnapshot> current = readSnapshot(run);
        if (current.isEmpty() || run.getStartedAt() == null) return Optional.empty();
        return runs().stream()
                .filter(other -> Objects.equals(run.getConfigId(), other.getConfigId()))
                .filter(other -> other.getStartedAt() != null && other.getStartedAt().isBefore(run.getStartedAt()))
                .filter(other -> findRunFile(other).isPresent())
                .findFirst()
                .flatMap(previous -> readSnapshot(previous)
                        .flatMap(current.get()::changesSince)
                        .map(changes -> new RunComparison(previous.getStartedAt(), current.get().columns(), changes)));
    }

    public boolean hasSnapshot(ScheduledReportRun run) {
        return findRunFile(run)
                .map(file -> Files.isRegularFile(snapshotPath(file), LinkOption.NOFOLLOW_LINKS))
                .orElse(false);
    }

    private Optional<UserReportSnapshot> readSnapshot(ScheduledReportRun run) {
        return findRunFile(run).flatMap(file -> {
            Path snapshot = snapshotPath(file);
            if (!Files.isRegularFile(snapshot, LinkOption.NOFOLLOW_LINKS)) return Optional.empty();
            try (var stream = Files.newInputStream(snapshot, LinkOption.NOFOLLOW_LINKS)) {
                return Optional.ofNullable(objectMapper.readValue(stream, UserReportSnapshot.class));
            } catch (IOException exception) {
                return Optional.empty();
            }
        });
    }

    private Path snapshotPath(Path file) {
        return file.resolveSibling(file.getFileName() + ".snapshot.json");
    }

    private String saveSnapshot(Path file, ScheduledReportConfig config, ReportItem template,
                                ReportQueryService.Result result) {
        if (!"users".equalsIgnoreCase(config.getEntry())) return null;
        var snapshot = UserReportSnapshot.capture(template, config.getParameters(), result);
        if (snapshot.isEmpty()) return null;
        try {
            objectMapper.writeValue(snapshotPath(file).toFile(), snapshot.get());
            return null;
        } catch (IOException exception) {
            return "Report generated, but the comparison snapshot could not be saved";
        }
    }

    public synchronized ScheduledReportConfig save(ScheduledReportConfig config) {
        requireSchedules();
        validate(config);
        String name = config.getName() == null ? "" : config.getName().strip();
        config.setName(name.isBlank() ? null : name);
        String timeZone = config.getTimeZone();
        config.setTimeZone(timeZone == null || timeZone.isBlank() ? null : timeZone.strip());
        if (isCatalog()) {
            validateCatalog(config);
        } else if (config.getDefinition() == null) {
            reports.template(config.getEntry(), config.getReportId());
            if (config.getParameters() != null) {
                config.getParameters().validate(config.getEntry(), config.getReportId());
            }
        }
        if (config.getId() == null || config.getId().isBlank()) {
            config.setId(UUID.randomUUID().toString());
        }
        List<ScheduledReportConfig> configs = list();
        configs.removeIf(item -> config.getId().equals(item.getId()));
        configs.add(config);
        write(configPath, configs);
        return config;
    }

    public synchronized void delete(String id) {
        requireSchedules();
        List<ScheduledReportConfig> configs = list();
        configs.removeIf(item -> Objects.equals(id, item.getId()));
        write(configPath, configs);
        lastRunDates.remove(id);
    }

    public ScheduledReportRun runNow(String id) {
        return runNow(id, null);
    }

    public ScheduledReportRun runNow(String id, String sessionToken) {
        requireSchedules();
        ScheduledReportConfig config = list().stream()
                .filter(item -> Objects.equals(id, item.getId())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Unknown scheduled report"));
        return execute(config, false, sessionToken);
    }

    // Recheck the due minute if the first tick arrives early or is delayed.
    // lastRunDates prevents duplicate automatic runs in the same process.
    @Scheduled(cron = "0,15,30,45 * * * * *")
    public void runDueReports() {
        runDueReportsAt(Instant.now());
    }

    void runDueReportsAt(Instant now) {
        if (!supportsSchedules()) return;
        Instant minute = now.truncatedTo(ChronoUnit.MINUTES);
        for (ScheduledReportConfig config : list()) {
            if (!config.isEnabled()) continue;
            LocalDate date;
            try {
                ZoneId zone = config.scheduleZone();
                LocalDate today = minute.atZone(zone).toLocalDate();
                if (isDueOn(config, today, zone, minute)) {
                    date = today;
                } else {
                    LocalDate yesterday = today.minusDays(1);
                    if (!isDueOn(config, yesterday, zone, minute)) continue;
                    date = yesterday;
                }
            } catch (DateTimeException exception) {
                log.warn("Invalid time settings for report schedule {}", config.getId(), exception);
                continue;
            }
            if (date.equals(lastRunDates.put(config.getId(), date))) continue;
            execute(config, true, null);
        }
    }

    private boolean isDueOn(ScheduledReportConfig config, LocalDate date, ZoneId zone, Instant minute) {
        if (config.weekly() && date.getDayOfWeek() != config.scheduledDay()) return false;
        // A missing local time moves forward by the DST gap. An overlap uses the earlier offset.
        return date.atTime(config.getHour(), config.getMinute()).atZone(zone).toInstant().equals(minute);
    }

    private ScheduledReportRun execute(ScheduledReportConfig config, boolean automatic, String sessionToken) {
        ScheduledReportRun run = new ScheduledReportRun(config.getId(), LocalDateTime.now(), null, "FAILED", null, null);
        try {
            String extension = "CSV".equalsIgnoreCase(config.getFormat()) ? ".csv" : ".pdf";
            Files.createDirectories(outputDirectory);
            Path file = outputDirectory.resolve(config.getId() + "-" + UUID.randomUUID() + extension);
            String snapshotWarning = generateFile(config, file, automatic, sessionToken);
            run.setFilePath(file.toAbsolutePath().toString());
            String emailWarning = sendEmail(config, file);
            List<String> warnings = Stream.of(snapshotWarning, emailWarning)
                    .filter(Objects::nonNull).toList();
            run.setStatus(warnings.isEmpty() ? "COMPLETED" : "WARNING");
            run.setError(warnings.isEmpty() ? null : String.join("\n", warnings));
        } catch (Exception exception) {
            run.setError(isCatalog() ? "LDAP report failed. Check reader access and result completeness." : exception.getMessage() == null ? exception.getClass().getSimpleName() : exception.getMessage());
        }
        run.setFinishedAt(LocalDateTime.now());
        appendRun(run);
        return run;
    }

    private String generateFile(ScheduledReportConfig config, Path file, boolean automatic, String sessionToken) throws IOException {
        String token = automatic ? directoryApiToken : sessionToken;
        if (isCatalog()) {
            validateCatalog(config);
            Files.writeString(file, "membership".equals(config.getReportId())
                    ? catalogReports.membershipCsv(automatic, sessionToken)
                    : catalogReports.csv(config.getEntry(), automatic, sessionToken));
            return null;
        }
        var definition = config.getDefinition();
        if (automatic && directoryApiToken.isBlank()) {
            throw new IllegalStateException("Set REPORTS_DIRECTORY_API_TOKEN with directory:read scope to run reports automatically");
        }
        if (definition != null) {
            var data = token != null
                    ? reportBuilder.buildForSchedule(definition.category(), definition.columns(), definition.conditions(), definition.mode(), definition.groupBy(), directory, token)
                    : reportBuilder.build(definition.category(), definition.columns(), definition.conditions(), definition.mode(), definition.groupBy());
            var headers = data.headerKeys().stream().map(key -> messages.getMessage(key, null, Locale.ENGLISH)).toList();
            Files.writeString(file, reports.csv(headers, data.rows()), StandardCharsets.UTF_8);
            return null;
        }

        var template = reports.template(config.getEntry(), config.getReportId());
        var result = token != null
                ? reports.queryForSchedule(config.getEntry(), template, config.getParameters(), Locale.ENGLISH, directory, token)
                : reports.query(config.getEntry(), template, config.getParameters(), Locale.ENGLISH, true);
        if (result.incomplete()) throw new IllegalStateException("Incomplete directory data. Check visibility of filter attributes.");
        if ("PDF".equalsIgnoreCase(config.getFormat())) {
            byte[] pdf = reportGeneratorService.generateReport(result.objects(), result.name(), result.description(),
                    result.attributes(), result.names());
            if (pdf == null) throw new IllegalStateException("PDF generation returned no data");
            Files.write(file, pdf);
        } else {
            Files.writeString(file, reports.csv(result), StandardCharsets.UTF_8);
        }
        return saveSnapshot(file, config, template, result);
    }

    private String sendEmail(ScheduledReportConfig config, Path file) {
        if (config.getRecipients() == null || config.getRecipients().isBlank()) return null;
        if (mailHost.isBlank()) return "Report generated, but mail is not configured";
        String from = mailFrom.isBlank() ? mailUsername.strip() : mailFrom.strip();
        if (from.isEmpty()) return "Report generated, but MAIL_FROM is not configured";
        try {
            JavaMailSender sender = mailSenderProvider.getIfAvailable();
            if (sender == null) return "Report generated, but mail is not configured";
            MimeMessage message = sender.createMimeMessage();
            prepareEmail(message, from, config.getRecipients(), file);
            sender.send(message);
            return null;
        } catch (Exception exception) {
            log.warn("Scheduled report {} mail delivery failed ({})", config.getId(), exception.getClass().getSimpleName());
            return "Report generated, but email delivery failed. Check SMTP settings, MAIL_FROM and recipients.";
        }
    }

    static void prepareEmail(MimeMessage message, String from, String recipients, Path file) throws MessagingException {
        var address = new InternetAddress(from, true);
        address.validate();
        MimeMessageHelper helper = new MimeMessageHelper(message, true, StandardCharsets.UTF_8.name());
        helper.setValidateAddresses(true);
        helper.setFrom(address);
        String[] to = Arrays.stream(recipients.split(",")).map(String::strip)
                .filter(item -> !item.isEmpty()).toArray(String[]::new);
        if (to.length == 0) throw new MessagingException("Missing recipient");
        helper.setTo(to);
        helper.setSubject("Scheduled report: " + file.getFileName());
        helper.setText("Scheduled report is attached.");
        helper.addAttachment(file.getFileName().toString(), file.toFile());
        // SMTP canonicalizes line endings in 7bit text parts. Preserve the bytes of the saved CSV.
        var parts = helper.getRootMimeMultipart();
        parts.getBodyPart(parts.getCount() - 1).setHeader("Content-Transfer-Encoding", "base64");
    }

    private synchronized void appendRun(ScheduledReportRun run) {
        List<ScheduledReportRun> runs = read(runsPath, new TypeReference<List<ScheduledReportRun>>() {});
        runs.add(run);
        int from = Math.max(0, runs.size() - 100);
        write(runsPath, runs.subList(from, runs.size()));
        for (ScheduledReportRun expired : runs.subList(0, from)) {
            findRunFile(expired).ifPresent(file -> {
                try {
                    Files.deleteIfExists(snapshotPath(file));
                } catch (IOException exception) {
                    log.warn("Unable to remove expired report snapshot", exception);
                }
            });
        }
    }

    private void validateCatalog(ScheduledReportConfig config) {
        boolean list = Set.of("users", "groups").contains(config.getEntry()) && "catalog".equals(config.getReportId());
        boolean membership = "groups".equals(config.getEntry()) && "membership".equals(config.getReportId());
        if ((!list && !membership)
                || !"CSV".equals(config.getFormat()) || config.getDefinition() != null || config.getParameters() != null)
            throw new IllegalArgumentException("Expected a catalog CSV report");
    }

    private void validate(ScheduledReportConfig config) {
        if (config == null || config.getEntry() == null || config.getReportId() == null) throw new IllegalArgumentException("Report is required");
        if (config.getName() != null && config.getName().strip().length() > 120) throw new IllegalArgumentException("Report name is too long");
        if (config.getFormat() == null || config.getFrequency() == null) throw new IllegalArgumentException("Format and frequency are required");
        if (!Set.of("users", "computers", "groups", "printers", "contacts").contains(config.getEntry().toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("Unsupported report category");
        if (!Set.of("PDF", "CSV").contains(config.getFormat().toUpperCase(Locale.ROOT))) throw new IllegalArgumentException("Format must be PDF or CSV");
        if (config.getDefinition() != null && (!config.getDefinition().category().entry().equalsIgnoreCase(config.getEntry())
                || !ScheduledReportConfig.CUSTOM_REPORT_ID.equals(config.getReportId())
                || !"CSV".equalsIgnoreCase(config.getFormat()) || config.getParameters() != null)) {
            throw new IllegalArgumentException("Custom reports require CSV and a matching report category");
        }
        if (!Set.of("DAILY", "WEEKLY").contains(config.getFrequency().toUpperCase(Locale.ROOT))) throw new IllegalArgumentException("Frequency must be DAILY or WEEKLY");
        try {
            config.scheduleZone();
        } catch (DateTimeException exception) {
            throw new IllegalArgumentException("Invalid schedule time zone", exception);
        }
        if (config.getHour() < 0 || config.getHour() > 23 || config.getMinute() < 0 || config.getMinute() > 59) throw new IllegalArgumentException("Invalid schedule time");
    }

    private <T> List<T> read(Path path, TypeReference<List<T>> type) {
        if (!Files.exists(path)) return new ArrayList<>();
        try { return Optional.ofNullable(objectMapper.readValue(path.toFile(), type)).orElse(new ArrayList<>()); }
        catch (IOException exception) { return new ArrayList<>(); }
    }

    private void write(Path path, Object value) {
        try {
            if (path.getParent() != null) Files.createDirectories(path.getParent());
            objectMapper.writerWithDefaultPrettyPrinter().writeValue(path.toFile(), value);
        } catch (IOException exception) { throw new IllegalStateException("Unable to save scheduled report data", exception); }
    }

}
