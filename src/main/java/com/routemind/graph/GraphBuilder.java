package com.routemind.graph;

import com.routemind.database.DBConnection;
import com.routemind.graph.exception.GraphBuildException;
import com.routemind.graph.repository.GraphRepository;
import com.routemind.utils.GeoUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Builds the in-memory multimodal {@link TransportGraph} from verified MySQL GTFS data
 * (or in-memory collections for unit testing).
 *
 * <p>Constructs consecutive {@link EdgeType#RIDE} edges per trip while preserving distinct
 * scheduled services and extended GTFS times ({@code >= 24:00:00}), plus directional
 * transfer edges strictly from {@code transfers} and {@code interchange_connections}
 * without inventing proximity-based interchanges.</p>
 */
public class GraphBuilder {

    private static final Logger LOGGER = LoggerFactory.getLogger(GraphBuilder.class);
    public static final Path DEFAULT_REPORT_PATH = Paths.get("docs", "graph-reports", "graph-build-report.md");

    /** GTFS transfer_type = 3 means transfers are not possible between these locations. */
    private static final int GTFS_TRANSFER_NOT_POSSIBLE = 3;

    private final GraphRepository repository;
    private final GraphValidator validator = new GraphValidator();
    private GraphValidator.ValidationMode validationMode = GraphValidator.ValidationMode.FULL;

    public GraphBuilder(GraphRepository repository) {
        this.repository = repository;
    }

    public void setValidationMode(GraphValidator.ValidationMode validationMode) {
        if (validationMode != null) {
            this.validationMode = validationMode;
        }
    }

    /**
     * Builds and validates the full multimodal transport graph from active,
     * {@code COMPLETED} feeds in MySQL.
     */
    public BuildResult buildFromDatabase() {
        Objects.requireNonNull(repository, "GraphRepository is required to build from MySQL.");
        List<GraphRepository.ActiveFeed> activeFeeds = repository.loadActiveCompletedFeeds();
        List<GraphNode> nodes = repository.loadNodes();
        List<GraphRepository.OfficialTransferRow> officialTransfers = repository.loadOfficialTransfers();
        List<GraphRepository.InterchangeRow> interchanges = repository.loadInterchangeConnections();

        return build(
                activeFeeds,
                nodes,
                repository::streamOrderedStopTimes,
                officialTransfers,
                interchanges
        );
    }

    /**
     * Builds and validates a {@link TransportGraph} from supplied collections/streams
     * (used by both database construction and fast in-memory JUnit tests).
     */
    public BuildResult build(List<GraphRepository.ActiveFeed> activeFeeds,
                             List<GraphNode> nodes,
                             Consumer<Consumer<GraphRepository.StopTimeRow>> orderedStopTimeStreamer,
                             List<GraphRepository.OfficialTransferRow> officialTransfers,
                             List<GraphRepository.InterchangeRow> interchanges) {
        Instant start = Instant.now();
        TransportGraph graph = new TransportGraph();
        GraphBuildReport report = new GraphBuildReport();

        if (activeFeeds != null) {
            for (GraphRepository.ActiveFeed feed : activeFeeds) {
                report.addActiveFeed(feed.feedCode() + " (" + feed.feedName() + ")");
            }
        }

        // 1. Add stop nodes (never merge across feeds; preserve stopPk identity)
        if (nodes != null) {
            for (GraphNode node : nodes) {
                if (!graph.addNode(node)) {
                    report.recordInvalid("Duplicate stopPk skipped during node load: " + node.getStopPk());
                }
            }
        }
        report.setTotalNodes(graph.getNodeCount());

        // 2. Stream ordered stop_times to create consecutive RIDE edges per trip
        if (orderedStopTimeStreamer != null) {
            buildRideEdges(graph, orderedStopTimeStreamer, report);
        }

        // 3. Build directional transfer edges from official GTFS transfers and interchange_connections
        Set<String> transferDedup = new HashSet<>();
        if (officialTransfers != null) {
            buildOfficialTransfers(graph, officialTransfers, transferDedup, report);
        }
        if (interchanges != null) {
            buildInterchangeConnections(graph, interchanges, transferDedup, report);
        }

        // 4. Validate constructed graph & capture performance/memory telemetry
        GraphValidator.ValidationReport validationReport = validator.validate(graph, validationMode);
        report.setValidationReport(validationReport);
        report.setBuildDuration(Duration.between(start, Instant.now()));
        Runtime rt = Runtime.getRuntime();
        report.setUsedMemoryMb((rt.totalMemory() - rt.freeMemory()) / (1024L * 1024L));

        LOGGER.info("Built TransportGraph: nodes={} rideEdges={} officialTransfers={} estWalk={} unverified={} components={} in {} ms",
                report.getTotalNodes(), report.getTotalRideEdges(), report.getTotalOfficialTransferEdges(),
                report.getTotalEstimatedWalkingEdges(), report.getTotalUnverifiedPotentialEdges(),
                report.getDisconnectedComponents(), report.getBuildDuration().toMillis());

        return new BuildResult(graph, report);
    }

    private void buildRideEdges(TransportGraph graph,
                                Consumer<Consumer<GraphRepository.StopTimeRow>> orderedStopTimeStreamer,
                                GraphBuildReport report) {
        final GraphRepository.StopTimeRow[] previous = new GraphRepository.StopTimeRow[1];
        final long[] currentTripPk = new long[]{-1L};
        final int[] validStopsInTrip = new int[1];

        orderedStopTimeStreamer.accept(current -> {
            // Detect transition to a new trip and close out the previous trip cleanly
            if (currentTripPk[0] != current.tripPk()) {
                if (currentTripPk[0] != -1L && validStopsInTrip[0] < 2) {
                    report.incrementSkippedSingleStopTrip();
                }
                currentTripPk[0] = current.tripPk();
                previous[0] = null;
                validStopsInTrip[0] = 0;
            }

            // Missing stop node: reset previous stop reference so we NEVER bridge across a missing stop
            if (!graph.containsNode(current.stopPk())) {
                report.recordInvalid("StopTime references missing stopPk=" + current.stopPk()
                        + " on tripPk=" + current.tripPk() + " (chain broken; no edge created across missing stop)");
                previous[0] = null;
                return;
            }

            validStopsInTrip[0]++;

            if (previous[0] == null) {
                previous[0] = current;
                return;
            }

            GraphRepository.StopTimeRow prev = previous[0];
            long travelTimeSecs = current.arrivalSecs() - prev.departureSecs();
            if (travelTimeSecs < 0) {
                report.recordInvalid("Rejected negative travelTimeSeconds=" + travelTimeSecs
                        + " on tripPk=" + current.tripPk()
                        + " (" + prev.stopPk() + " -> " + current.stopPk() + ")");
                // Reset chain on invalid timing so subsequent stops do not connect across invalid record
                previous[0] = null;
                return;
            }

            GraphNode fromNode = graph.getNode(prev.stopPk()).orElseThrow();
            GraphNode toNode = graph.getNode(current.stopPk()).orElseThrow();
            double distanceMeters = GeoUtils.haversineMeters(
                    fromNode.getLatitude(), fromNode.getLongitude(),
                    toNode.getLatitude(), toNode.getLongitude());

            GraphEdge edge = GraphEdge.builder(prev.stopPk(), current.stopPk(), EdgeType.RIDE)
                    .tripPk(current.tripPk())
                    .routePk(current.routePk())
                    .feedId(current.feedId())
                    .transportMode(current.transportMode())
                    .departureSeconds(prev.departureSecs())
                    .arrivalSeconds(current.arrivalSecs())
                    .travelTimeSeconds(travelTimeSecs)
                    .distanceMeters(distanceMeters)
                    .minimumTransferSeconds(0)
                    .verificationLevel("SCHEDULED_GTFS")
                    .build();

            graph.addEdge(edge);
            report.incrementRideEdge();
            report.incrementModeEdge(current.transportMode());
            previous[0] = current;
        });

        // Account for final trip if it had fewer than 2 valid stop_times
        if (currentTripPk[0] != -1L && validStopsInTrip[0] < 2) {
            report.incrementSkippedSingleStopTrip();
        }
    }

    private void buildOfficialTransfers(TransportGraph graph,
                                        List<GraphRepository.OfficialTransferRow> officialTransfers,
                                        Set<String> transferDedup,
                                        GraphBuildReport report) {
        for (GraphRepository.OfficialTransferRow row : officialTransfers) {
            int tType = row.transferType();
            if (tType < 0 || tType > 5) {
                report.recordInvalid("Official transfer has unsupported GTFS transfer_type=" + tType
                        + " (" + row.fromStopPk() + " -> " + row.toStopPk() + ")");
                continue;
            }
            if (tType == GTFS_TRANSFER_NOT_POSSIBLE) {
                // GTFS transfer_type = 3 explicitly forbids transfer; never create a navigable edge
                continue;
            }
            if (!graph.containsNode(row.fromStopPk()) || !graph.containsNode(row.toStopPk())) {
                report.recordInvalid("Official transfer references missing stop: "
                        + row.fromStopPk() + " -> " + row.toStopPk());
                continue;
            }
            int minTransferSecs = (row.minTransferTimeSecs() != null) ? row.minTransferTimeSecs() : 0;
            if (minTransferSecs < 0) {
                report.recordInvalid("Official transfer has negative min_transfer_time_secs: " + minTransferSecs);
                continue;
            }

            GraphNode fromNode = graph.getNode(row.fromStopPk()).orElseThrow();
            GraphNode toNode = graph.getNode(row.toStopPk()).orElseThrow();
            double distMeters = GeoUtils.haversineMeters(
                    fromNode.getLatitude(), fromNode.getLongitude(),
                    toNode.getLatitude(), toNode.getLongitude());

            GraphEdge edge = GraphEdge.builder(row.fromStopPk(), row.toStopPk(), EdgeType.OFFICIAL_TRANSFER)
                    .feedId(row.feedId())
                    .travelTimeSeconds(minTransferSecs)
                    .minimumTransferSeconds(minTransferSecs)
                    .distanceMeters(distMeters)
                    .verificationLevel("OFFICIAL_GTFS")
                    .transferType(tType)
                    .fromRoutePk(row.fromRoutePk())
                    .toRoutePk(row.toRoutePk())
                    .fromTripPk(row.fromTripPk())
                    .toTripPk(row.toTripPk())
                    .build();

            if (!transferDedup.add(edge.structuralKey())) {
                report.incrementDuplicateEdgeSkipped();
                continue;
            }

            graph.addEdge(edge);
            report.incrementOfficialTransferEdge();
        }
    }

    private void buildInterchangeConnections(TransportGraph graph,
                                             List<GraphRepository.InterchangeRow> interchanges,
                                             Set<String> transferDedup,
                                             GraphBuildReport report) {
        for (GraphRepository.InterchangeRow row : interchanges) {
            if (!graph.containsNode(row.fromStopPk()) || !graph.containsNode(row.toStopPk())) {
                report.recordInvalid("Interchange connection references missing stop: "
                        + row.fromStopPk() + " -> " + row.toStopPk());
                continue;
            }
            if (row.transferTimeSecs() < 0) {
                report.recordInvalid("Interchange connection has negative transfer_time_secs: " + row.transferTimeSecs());
                continue;
            }

            EdgeType edgeType = mapVerificationToEdgeType(row.verificationLevel());
            if (edgeType == null) {
                report.recordInvalid("Unknown interchange verification_level='" + row.verificationLevel()
                        + "' for " + row.fromStopPk() + " -> " + row.toStopPk());
                continue;
            }

            GraphEdge edge = GraphEdge.builder(row.fromStopPk(), row.toStopPk(), edgeType)
                    .feedId(row.feedId())
                    .travelTimeSeconds(row.transferTimeSecs())
                    .minimumTransferSeconds(row.transferTimeSecs())
                    .distanceMeters(row.distanceMeters())
                    .verificationLevel(row.verificationLevel())
                    .build();

            if (!transferDedup.add(edge.structuralKey())) {
                report.incrementDuplicateEdgeSkipped();
                continue;
            }

            graph.addEdge(edge);
            switch (edgeType) {
                case OFFICIAL_TRANSFER -> report.incrementOfficialTransferEdge();
                case ESTIMATED_WALKING -> report.incrementEstimatedWalkingEdge();
                case UNVERIFIED_POTENTIAL -> report.incrementUnverifiedPotentialEdge();
                default -> { }
            }
        }
    }

    private static EdgeType mapVerificationToEdgeType(String verificationLevel) {
        if (verificationLevel == null) {
            return null;
        }
        return switch (verificationLevel.trim().toUpperCase()) {
            case "OFFICIAL_GTFS" -> EdgeType.OFFICIAL_TRANSFER;
            case "ESTIMATED_WALKING" -> EdgeType.ESTIMATED_WALKING;
            case "UNVERIFIED_POTENTIAL" -> EdgeType.UNVERIFIED_POTENTIAL;
            default -> null;
        };
    }

    /**
     * CLI entry point to build the multimodal transport graph from MySQL and
     * write {@code docs/graph-reports/graph-build-report.md}.
     */
    public static void main(String[] args) {
        try {
            DBConnection dbConnection = new DBConnection();
            GraphRepository repo = new GraphRepository(dbConnection);
            GraphBuilder builder = new GraphBuilder(repo);
            BuildResult result = builder.buildFromDatabase();
            Path reportPath = result.report().writeMarkdownReport(DEFAULT_REPORT_PATH);
            LOGGER.info("Graph build report written to {}", reportPath.toAbsolutePath());
        } catch (Exception ex) {
            LOGGER.error("Failed to build multimodal transport graph: {}", ex.getMessage(), ex);
            throw new GraphBuildException("Graph build failed", ex);
        }
    }

    public record BuildResult(TransportGraph graph, GraphBuildReport report) {
    }
}
