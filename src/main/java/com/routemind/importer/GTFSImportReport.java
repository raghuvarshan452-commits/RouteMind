package com.routemind.importer;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Structured report capturing validation and database-ingestion metrics,
 * explicitly distinguishing dry-run validated records, database insertion
 * attempts, confirmed inserts, duplicates, filtered records, and rejections.
 */
public class GTFSImportReport {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final String feedCode;
    private final String feedName;
    private final String transportMode;
    private final boolean dryRun;
    private final LocalDateTime startTime;
    private LocalDateTime endTime;

    private long recordsProcessed;
    private long validatedRecords;
    private long insertionAttempts;
    private long recordsInserted;
    private long duplicateRecords;
    private long rejectedRecords;
    private long filteredOutRecords;
    private GTFSImportStatus finalStatus = GTFSImportStatus.PENDING;

    private final Map<String, FileStats> fileStats = new LinkedHashMap<>();
    private final List<String> errors = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();

    public GTFSImportReport(String feedCode, String feedName, String transportMode, boolean dryRun) {
        this.feedCode = feedCode;
        this.feedName = feedName;
        this.transportMode = transportMode;
        this.dryRun = dryRun;
        this.startTime = LocalDateTime.now();
    }

    public void finish(GTFSImportStatus status) {
        this.finalStatus = status;
        this.endTime = LocalDateTime.now();
    }

    public void recordFileStats(String fileName, long processed, long validated,
                                long insertionAttempts, long inserted,
                                long duplicates, long rejected, long filtered) {
        fileStats.put(fileName, new FileStats(
                processed, validated, insertionAttempts, inserted, duplicates, rejected, filtered));
        this.recordsProcessed += processed;
        this.validatedRecords += validated;
        this.insertionAttempts += insertionAttempts;
        this.recordsInserted += inserted;
        this.duplicateRecords += duplicates;
        this.rejectedRecords += rejected;
        this.filteredOutRecords += filtered;
    }

    public void addError(String message) {
        if (errors.size() < 500) {
            errors.add(message);
        }
    }

    public void addWarning(String message) {
        if (warnings.size() < 200) {
            warnings.add(message);
        }
    }

    public String getFeedCode() {
        return feedCode;
    }

    public String getFeedName() {
        return feedName;
    }

    public String getTransportMode() {
        return transportMode;
    }

    public boolean isDryRun() {
        return dryRun;
    }

    public LocalDateTime getStartTime() {
        return startTime;
    }

    public LocalDateTime getEndTime() {
        return endTime;
    }

    public Duration getDuration() {
        LocalDateTime end = (endTime != null) ? endTime : LocalDateTime.now();
        return Duration.between(startTime, end);
    }

    public long getRecordsProcessed() {
        return recordsProcessed;
    }

    public long getValidatedRecords() {
        return validatedRecords;
    }

    public long getInsertionAttempts() {
        return insertionAttempts;
    }

    public long getRecordsInserted() {
        return recordsInserted;
    }

    public long getDuplicateRecords() {
        return duplicateRecords;
    }

    public long getRejectedRecords() {
        return rejectedRecords;
    }

    public long getFilteredOutRecords() {
        return filteredOutRecords;
    }

    public int getErrorCount() {
        return errors.size();
    }

    public List<String> getErrors() {
        return Collections.unmodifiableList(errors);
    }

    public List<String> getWarnings() {
        return Collections.unmodifiableList(warnings);
    }

    public Map<String, FileStats> getFileStats() {
        return Collections.unmodifiableMap(fileStats);
    }

    public GTFSImportStatus getFinalStatus() {
        return finalStatus;
    }

    /**
     * Renders this report as a structured Markdown document.
     */
    public String toMarkdown() {
        StringBuilder sb = new StringBuilder();
        String titlePrefix = dryRun ? "# GTFS Dry-Run Validation Report — " : "# GTFS Database Import Report — ";
        sb.append(titlePrefix).append(feedName).append(" (`").append(feedCode).append("`)\n\n");
        if (dryRun) {
            sb.append("> **Notice:** This is a **DRY-RUN VALIDATION** report. Zero records were written to MySQL.\n\n");
        } else {
            sb.append("> **Notice:** This is an **ACTUAL DATABASE IMPORT** report against `routemind_db`.\n\n");
        }
        sb.append("| Metric | Value |\n|---|---|\n");
        sb.append("| Feed Name | ").append(feedName).append(" (`").append(feedCode).append("`) |\n");
        sb.append("| Transport Mode | ").append(transportMode).append(" |\n");
        sb.append("| Execution Mode | ").append(dryRun ? "DRY-RUN VALIDATION" : "DATABASE IMPORT").append(" |\n");
        sb.append("| Start Time | ").append(startTime.format(TS_FMT)).append(" |\n");
        sb.append("| End Time | ").append(endTime != null ? endTime.format(TS_FMT) : "In Progress").append(" |\n");
        sb.append("| Total Duration | ").append(getDuration().toMillis()).append(" ms |\n");
        sb.append("| Records Processed | ").append(recordsProcessed).append(" |\n");
        sb.append("| Dry-Run Validated Records | ").append(validatedRecords).append(" |\n");
        sb.append("| Database Insertion Attempts | ").append(insertionAttempts).append(" |\n");
        sb.append("| Successfully Inserted Records | ").append(recordsInserted).append(" |\n");
        sb.append("| Duplicate Records | ").append(duplicateRecords).append(" |\n");
        sb.append("| Filtered-Out Records (Agency Policy) | ").append(filteredOutRecords).append(" |\n");
        sb.append("| Rejected Records | ").append(rejectedRecords).append(" |\n");
        sb.append("| Error Count | ").append(errors.size()).append(" |\n");
        sb.append("| Final Import Status | **").append(finalStatus).append("** |\n\n");

        if (!fileStats.isEmpty()) {
            sb.append("## Per-File Breakdown\n\n");
            sb.append("| GTFS File | Processed | Validated | DB Attempts | Inserted | Duplicates | Filtered | Rejected |\n");
            sb.append("|---|---:|---:|---:|---:|---:|---:|---:|\n");
            for (Map.Entry<String, FileStats> entry : fileStats.entrySet()) {
                FileStats fs = entry.getValue();
                sb.append("| `").append(entry.getKey()).append("` | ")
                        .append(fs.processed).append(" | ")
                        .append(fs.validated).append(" | ")
                        .append(fs.insertionAttempts).append(" | ")
                        .append(fs.inserted).append(" | ")
                        .append(fs.duplicates).append(" | ")
                        .append(fs.filtered).append(" | ")
                        .append(fs.rejected).append(" |\n");
            }
            sb.append('\n');
        }

        if (!warnings.isEmpty()) {
            sb.append("## Warnings\n\n");
            for (String w : warnings) {
                sb.append("- ").append(w).append('\n');
            }
            sb.append('\n');
        }

        if (!errors.isEmpty()) {
            sb.append("## Errors\n\n");
            for (String e : errors) {
                sb.append("- ").append(e).append('\n');
            }
            sb.append('\n');
        }

        return sb.toString();
    }

    public Path writeMarkdownReport(Path outputPath) throws IOException {
        if (outputPath.getParent() != null) {
            Files.createDirectories(outputPath.getParent());
        }
        Files.writeString(outputPath, toMarkdown(), StandardCharsets.UTF_8);
        return outputPath;
    }

    public static final class FileStats {
        public final long processed;
        public final long validated;
        public final long insertionAttempts;
        public final long inserted;
        public final long duplicates;
        public final long rejected;
        public final long filtered;

        public FileStats(long processed, long validated, long insertionAttempts,
                         long inserted, long duplicates, long rejected, long filtered) {
            this.processed = processed;
            this.validated = validated;
            this.insertionAttempts = insertionAttempts;
            this.inserted = inserted;
            this.duplicates = duplicates;
            this.rejected = rejected;
            this.filtered = filtered;
        }
    }
}
