package com.routemind.importer;

import com.routemind.database.DBConnection;
import com.routemind.model.TransportMode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * High-level coordinator for RouteMind GTFS feed validation, ordered importing,
 * status tracking, explicit reset, and Markdown report generation.
 *
 * <p>Enforces the approved Stage 1/3 dataset selection policy:</p>
 * <ol>
 *   <li>MTC Bus ({@code mtc-bus.zip})</li>
 *   <li>Chennai Metro ({@code metro-india-metro.zip}, strictly filtered to {@code agency_id = 'cmrl'})</li>
 *   <li>Chennai Suburban Railway &amp; MRTS ({@code suburban-rail-mrts.zip})</li>
 * </ol>
 * <p>{@code metro-cmrl.zip} is intentionally excluded to avoid duplicate metro records.</p>
 */
public class GTFSImportManager {

    private static final Logger LOGGER = LoggerFactory.getLogger(GTFSImportManager.class);
    private static final Path DEFAULT_REPORT_DIR = Paths.get("docs", "import-reports");

    private final DBConnection dbConnection;
    private final GTFSFeedProcessor feedProcessor;
    private final List<GTFSFeedProcessor.FeedSpec> defaultFeedSpecs;

    public GTFSImportManager(DBConnection dbConnection) {
        this.dbConnection = dbConnection;
        this.feedProcessor = new GTFSFeedProcessor(dbConnection);
        this.defaultFeedSpecs = buildDefaultChennaiFeeds(Paths.get("datasets"));
    }

    public static List<GTFSFeedProcessor.FeedSpec> buildDefaultChennaiFeeds(Path datasetsRoot) {
        Path incoming = datasetsRoot.resolve("incoming");
        Path extracted = datasetsRoot.resolve("extracted");
        return List.of(
                new GTFSFeedProcessor.FeedSpec(
                        "MTC",
                        "MTC Bus (Chennai)",
                        incoming.resolve("mtc-bus.zip"),
                        extracted.resolve("mtc"),
                        TransportMode.MTC_BUS,
                        Set.of()
                ),
                new GTFSFeedProcessor.FeedSpec(
                        "CMRL",
                        "Chennai Metro Rail (CMRL)",
                        incoming.resolve("metro-india-metro.zip"),
                        extracted.resolve("metro"),
                        TransportMode.CHENNAI_METRO,
                        Set.of("cmrl")
                ),
                new GTFSFeedProcessor.FeedSpec(
                        "SR",
                        "Chennai Suburban Railway & MRTS",
                        incoming.resolve("suburban-rail-mrts.zip"),
                        extracted.resolve("suburban"),
                        TransportMode.SUBURBAN_RAIL,
                        Set.of()
                )
        );
    }

    /**
     * Imports all three approved Chennai feeds in strict order:
     * 1. MTC Bus, 2. Chennai Metro (cmrl only), 3. Suburban Rail/MRTS.
     */
    public List<GTFSImportReport> importAllFeeds(boolean dryRun) {
        List<GTFSImportReport> reports = new ArrayList<>();
        for (GTFSFeedProcessor.FeedSpec spec : defaultFeedSpecs) {
            GTFSImportReport report = importFeed(spec, dryRun);
            reports.add(report);
            try {
                generateImportReport(report, DEFAULT_REPORT_DIR);
            } catch (IOException ex) {
                LOGGER.warn("Could not write Markdown report for {}: {}", spec.feedCode, ex.getMessage());
            }
        }
        return reports;
    }

    /**
     * Imports a single feed specification (or runs dry-run validation when {@code dryRun == true}).
     */
    public GTFSImportReport importFeed(GTFSFeedProcessor.FeedSpec spec, boolean dryRun) {
        LOGGER.info("Starting {} for feed '{}' ({})",
                dryRun ? "DRY-RUN validation" : "database import", spec.feedCode, spec.zipPath.getFileName());
        return feedProcessor.processFeed(spec, dryRun);
    }

    /**
     * Performs a complete dry-run validation of a feed without touching the database.
     */
    public GTFSImportReport validateFeed(GTFSFeedProcessor.FeedSpec spec) {
        return importFeed(spec, true);
    }

    /**
     * Queries the persisted {@link GTFSImportStatus} of a feed from {@code gtfs_feeds}.
     */
    public GTFSImportStatus getImportStatus(String feedCode) throws SQLException {
        Objects.requireNonNull(dbConnection, "DBConnection is required to query import status.");
        String sql = "SELECT import_status FROM gtfs_feeds WHERE feed_code = ?";
        try (Connection conn = dbConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setString(1, feedCode);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return GTFSImportStatus.valueOf(rs.getString("import_status"));
                }
            }
        }
        return GTFSImportStatus.PENDING;
    }

    /**
     * Explicitly deletes a feed (and all cascaded feed-scoped child rows across
     * agencies, stops, routes, calendars, trips, stop_times, frequencies, shapes,
     * transfers, and fares) inside a single transaction to guarantee zero stale
     * records remain before a clean re-import. Never called automatically.
     */
    public boolean resetFeed(String feedCode) throws SQLException {
        Objects.requireNonNull(dbConnection, "DBConnection is required to reset a feed.");
        String findIdSql = "SELECT feed_id FROM gtfs_feeds WHERE feed_code = ?";
        String deleteSql = "DELETE FROM gtfs_feeds WHERE feed_code = ?";
        String verifyFeedSql = "SELECT COUNT(*) FROM gtfs_feeds WHERE feed_code = ?";
        String verifyFreqSql = "SELECT COUNT(*) FROM frequencies WHERE feed_id = ?";
        try (Connection conn = dbConnection.getConnection()) {
            boolean origAutoCommit = conn.getAutoCommit();
            conn.setAutoCommit(false);
            try {
                Long existingFeedId = null;
                try (PreparedStatement find = conn.prepareStatement(findIdSql)) {
                    find.setString(1, feedCode);
                    try (ResultSet rs = find.executeQuery()) {
                        if (rs.next()) {
                            existingFeedId = rs.getLong(1);
                        }
                    }
                }

                int deleted;
                try (PreparedStatement ps = conn.prepareStatement(deleteSql)) {
                    ps.setString(1, feedCode);
                    deleted = ps.executeUpdate();
                }

                try (PreparedStatement check = conn.prepareStatement(verifyFeedSql)) {
                    check.setString(1, feedCode);
                    try (ResultSet rs = check.executeQuery()) {
                        if (rs.next() && rs.getInt(1) != 0) {
                            throw new SQLException("Feed reset verification failed: stale feed_code remains: " + feedCode);
                        }
                    }
                }

                if (existingFeedId != null) {
                    try (PreparedStatement checkFreq = conn.prepareStatement(verifyFreqSql)) {
                        checkFreq.setLong(1, existingFeedId);
                        try (ResultSet rs = checkFreq.executeQuery()) {
                            if (rs.next() && rs.getInt(1) != 0) {
                                throw new SQLException("Feed reset verification failed: stale frequencies remain for feed_id=" + existingFeedId);
                            }
                        }
                    }
                }

                conn.commit();
                LOGGER.info("Explicit transactional feed reset for '{}': {} feed row(s) and all cascaded children (including frequencies) removed.",
                        feedCode, deleted);
                return deleted > 0;
            } catch (SQLException ex) {
                conn.rollback();
                throw ex;
            } finally {
                conn.setAutoCommit(origAutoCommit);
            }
        }
    }

    /**
     * Writes a Markdown import report under {@code outputDir}.
     */
    public Path generateImportReport(GTFSImportReport report, Path outputDir) throws IOException {
        String suffix = report.isDryRun() ? "-dry-run-report.md" : "-import-report.md";
        String fileName = report.getFeedCode().toLowerCase() + suffix;
        return report.writeMarkdownReport(outputDir.resolve(fileName));
    }

    public List<GTFSFeedProcessor.FeedSpec> getDefaultFeedSpecs() {
        return defaultFeedSpecs;
    }
}
