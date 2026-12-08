package com.routemind.graph;

import com.routemind.model.TransportMode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Structured build and validation report for {@link TransportGraph} construction,
 * capable of exporting a Markdown report to {@code docs/graph-reports/graph-build-report.md}.
 */
public class GraphBuildReport {

    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    public static final int MAX_STORED_INVALID_DESCRIPTIONS = 500;

    private final LocalDateTime buildTimestamp;
    private final List<String> activeFeedsUsed = new ArrayList<>();
    private final Map<TransportMode, Long> edgesByMode = new EnumMap<>(TransportMode.class);
    private final List<String> invalidRecords = new ArrayList<>();

    private int totalNodes;
    private long totalRideEdges;
    private long totalOfficialTransferEdges;
    private long totalEstimatedWalkingEdges;
    private long totalUnverifiedPotentialEdges;
    private long skippedSingleStopTrips;
    private long duplicateEdgesSkipped;
    private long totalInvalidRecords;
    private int disconnectedComponents;
    private Duration buildDuration = Duration.ZERO;
    private long usedMemoryMb;
    private GraphValidator.ValidationReport validationReport;

    public GraphBuildReport() {
        this.buildTimestamp = LocalDateTime.now();
    }

    public void addActiveFeed(String feedSummary) {
        activeFeedsUsed.add(feedSummary);
    }

    public void incrementModeEdge(TransportMode mode) {
        if (mode != null) {
            edgesByMode.merge(mode, 1L, Long::sum);
        }
    }

    public void recordInvalid(String reason) {
        this.totalInvalidRecords++;
        if (invalidRecords.size() < MAX_STORED_INVALID_DESCRIPTIONS) {
            invalidRecords.add(reason);
        }
    }

    public void incrementRideEdge() {
        this.totalRideEdges++;
    }

    public void incrementOfficialTransferEdge() {
        this.totalOfficialTransferEdges++;
    }

    public void incrementEstimatedWalkingEdge() {
        this.totalEstimatedWalkingEdges++;
    }

    public void incrementUnverifiedPotentialEdge() {
        this.totalUnverifiedPotentialEdges++;
    }

    public void incrementSkippedSingleStopTrip() {
        this.skippedSingleStopTrips++;
    }

    public void incrementDuplicateEdgeSkipped() {
        this.duplicateEdgesSkipped++;
    }

    public void setTotalNodes(int totalNodes) {
        this.totalNodes = totalNodes;
    }

    public void setDisconnectedComponents(int disconnectedComponents) {
        this.disconnectedComponents = disconnectedComponents;
    }

    public void setBuildDuration(Duration buildDuration) {
        this.buildDuration = buildDuration;
    }

    public void setUsedMemoryMb(long usedMemoryMb) {
        this.usedMemoryMb = usedMemoryMb;
    }

    public void setValidationReport(GraphValidator.ValidationReport validationReport) {
        this.validationReport = validationReport;
        if (validationReport != null) {
            this.disconnectedComponents = validationReport.getDisconnectedComponents();
        }
    }

    public LocalDateTime getBuildTimestamp() {
        return buildTimestamp;
    }

    public List<String> getActiveFeedsUsed() {
        return Collections.unmodifiableList(activeFeedsUsed);
    }

    public int getTotalNodes() {
        return totalNodes;
    }

    public long getTotalRideEdges() {
        return totalRideEdges;
    }

    public long getTotalOfficialTransferEdges() {
        return totalOfficialTransferEdges;
    }

    public long getTotalEstimatedWalkingEdges() {
        return totalEstimatedWalkingEdges;
    }

    public long getTotalUnverifiedPotentialEdges() {
        return totalUnverifiedPotentialEdges;
    }

    public long getSkippedSingleStopTrips() {
        return skippedSingleStopTrips;
    }

    public long getDuplicateEdgesSkipped() {
        return duplicateEdgesSkipped;
    }

    public int getDisconnectedComponents() {
        return disconnectedComponents;
    }

    public Map<TransportMode, Long> getEdgesByMode() {
        return Collections.unmodifiableMap(edgesByMode);
    }

    public List<String> getInvalidRecords() {
        return Collections.unmodifiableList(invalidRecords);
    }

    public long getTotalInvalidRecords() {
        return totalInvalidRecords;
    }

    public long getOmittedInvalidDescriptionsCount() {
        return Math.max(0L, totalInvalidRecords - invalidRecords.size());
    }

    public Duration getBuildDuration() {
        return buildDuration;
    }

    public long getUsedMemoryMb() {
        return usedMemoryMb;
    }

    public GraphValidator.ValidationReport getValidationReport() {
        return validationReport;
    }

    public String toMarkdown() {
        StringBuilder sb = new StringBuilder();
        sb.append("# RouteMind — Transport Network Graph Build Report\n\n");
        sb.append("| Metric | Value |\n|---|---|\n");
        sb.append("| Build Timestamp | ").append(buildTimestamp.format(TS_FMT)).append(" |\n");
        sb.append("| Active Feeds Used | ").append(activeFeedsUsed.isEmpty() ? "None" : String.join(", ", activeFeedsUsed)).append(" |\n");
        sb.append("| Total Nodes (`stop_pk`) | ").append(totalNodes).append(" |\n");
        sb.append("| Total Ride Edges | ").append(totalRideEdges).append(" |\n");
        sb.append("| Total Official Transfer Edges | ").append(totalOfficialTransferEdges).append(" |\n");
        sb.append("| Total Estimated Walking Edges | ").append(totalEstimatedWalkingEdges).append(" |\n");
        sb.append("| Total Unverified Potential Connections | ").append(totalUnverifiedPotentialEdges).append(" |\n");
        sb.append("| Duplicate Edges Skipped | ").append(duplicateEdgesSkipped).append(" |\n");
        sb.append("| Trips Skipped (< 2 Valid Stop Times) | ").append(skippedSingleStopTrips).append(" |\n");
        sb.append("| Total Rejected Records | ").append(totalInvalidRecords).append(" |\n");
        sb.append("| Rejection Descriptions Stored | ").append(invalidRecords.size()).append(" |\n");
        sb.append("| Descriptions Omitted (Storage Limit) | ").append(getOmittedInvalidDescriptionsCount()).append(" |\n");
        sb.append("| Weakly Connected Components | ").append(disconnectedComponents).append(" |\n");
        sb.append("| Graph Construction Duration | ").append(buildDuration.toMillis()).append(" ms |\n");
        sb.append("| Approximate JVM Heap Used | ").append(usedMemoryMb).append(" MB |\n\n");

        sb.append("## Ride Edges by Transport Mode\n\n");
        sb.append("| Transport Mode | Ride Edges |\n|---|---:|\n");
        for (TransportMode mode : TransportMode.values()) {
            sb.append("| `").append(mode.name()).append("` | ")
                    .append(edgesByMode.getOrDefault(mode, 0L)).append(" |\n");
        }
        sb.append('\n');

        if (!invalidRecords.isEmpty()) {
            sb.append("## Invalid Records Rejected During Build\n\n");
            for (String inv : invalidRecords) {
                sb.append("- ").append(inv).append('\n');
            }
            sb.append('\n');
        }

        if (validationReport != null) {
            sb.append("## Post-Build Validation Summary\n\n");
            sb.append("- Validation Mode: **").append(validationReport.getValidationMode()).append("**\n");
            sb.append("- Validation Passed: **").append(validationReport.isValid()).append("**\n");
            sb.append("- Invalid Edges Detected: ").append(validationReport.getInvalidEdges().size()).append('\n');
            sb.append("- Duplicate Detection Performed: ").append(validationReport.isDuplicateDetectionPerformed()).append('\n');
            sb.append("- Duplicate Edges Detected: ").append(validationReport.getDuplicateEdges()).append('\n');
            sb.append("- Missing/Invalid Metadata Issues: ").append(validationReport.getMissingOrInvalidMetadata().size()).append('\n');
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
}
