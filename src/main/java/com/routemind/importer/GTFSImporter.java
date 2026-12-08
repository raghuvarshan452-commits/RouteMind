package com.routemind.importer;

import com.routemind.database.DBConnection;
import com.routemind.database.DatabaseInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * Command-line entry point and facade for RouteMind GTFS data importing.
 * Delegates all coordination to {@link GTFSImportManager}.
 *
 * <p>Usage:</p>
 * <ul>
 *   <li>{@code --dry-run} : Validate all feeds without writing to MySQL</li>
 *   <li>{@code --import}  : Initialize schema if needed and import MTC -> CMRL -> SR</li>
 *   <li>{@code --reset=CODE} : Explicitly reset a feed before re-importing</li>
 * </ul>
 */
public final class GTFSImporter {

    private static final Logger LOGGER = LoggerFactory.getLogger(GTFSImporter.class);

    private GTFSImporter() {
        // Entry-point facade.
    }

    public static void main(String[] args) {
        boolean dryRun = true;
        String resetFeedCode = null;

        for (String arg : args) {
            if ("--import".equalsIgnoreCase(arg)) {
                dryRun = false;
            } else if ("--dry-run".equalsIgnoreCase(arg)) {
                dryRun = true;
            } else if (arg.startsWith("--reset=")) {
                resetFeedCode = arg.substring("--reset=".length()).trim();
            }
        }

        try {
            DBConnection dbConnection = dryRun ? null : new DBConnection();
            if (!dryRun) {
                DatabaseInitializer initializer = new DatabaseInitializer(dbConnection);
                DatabaseInitializer.InitializationStatus initStatus = initializer.initialize();
                if (!initStatus.isSuccess()) {
                    LOGGER.error("Database initialization failed: {}", initStatus.getMessage());
                    return;
                }
            }

            GTFSImportManager manager = new GTFSImportManager(dbConnection);
            if (!dryRun && resetFeedCode != null && !resetFeedCode.isBlank()) {
                manager.resetFeed(resetFeedCode);
            }

            List<GTFSImportReport> reports = manager.importAllFeeds(dryRun);
            for (GTFSImportReport report : reports) {
                LOGGER.info("Feed '{}' finished with status={} (processed={}, validated={}, attempts={}, inserted={}, filtered={}, duplicates={}, rejected={})",
                        report.getFeedCode(), report.getFinalStatus(), report.getRecordsProcessed(),
                        report.getValidatedRecords(), report.getInsertionAttempts(), report.getRecordsInserted(),
                        report.getFilteredOutRecords(), report.getDuplicateRecords(), report.getRejectedRecords());
            }
        } catch (Exception ex) {
            LOGGER.error("GTFSImporter execution aborted: {}", ex.getMessage(), ex);
        }
    }
}
