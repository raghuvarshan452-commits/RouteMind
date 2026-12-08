package com.routemind.importer;

/**
 * Lifecycle states for tracking idempotent GTFS feed imports in {@code gtfs_feeds.import_status}.
 */
public enum GTFSImportStatus {
    PENDING,
    PROCESSING,
    COMPLETED,
    FAILED,
    PARTIALLY_COMPLETED
}
