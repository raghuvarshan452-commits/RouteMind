# RouteMind — GTFS Importer Design (Stage 3)

## 1. Architectural Overview

The RouteMind GTFS Importer (`com.routemind.importer`) ingests Chennai public transport GTFS ZIP archives into `routemind_db` using **streaming CSV parsing (Apache Commons CSV)**, **feed-scoped composite keys**, **JDBC batching**, and **idempotent status tracking**.

```mermaid
flowchart TD
    CLI["GTFSImporter (Facade / CLI)"] --> MGR["GTFSImportManager<br/>Ordered Coordination, Status, Reset, Reports"]
    MGR --> FP["GTFSFeedProcessor<br/>Per-Feed Pipeline & Agency Pre-Scan"]
    FP --> ZIP["GTFSZipExtractor<br/>Safe Extraction + Zip Slip Protection"]
    FP --> VAL["GTFSFileValidator<br/>Required Files, Headers & Fares v2 Detection"]
    FP --> PROC["Modular Processors (importer.processor.*)<br/>Agency, Stop, Route, Calendar, CalendarDate,<br/>Trip, StopTime, Frequency, Shape, Transfer, Fare"]
    PROC --> CSV["GTFSCSVReader<br/>Streaming UTF-8 Apache Commons CSV"]
    PROC --> RVAL["Record Validators (importer.validator.*)<br/>Stop, Route, Trip, StopTime"]
    PROC --> MAP["GTFSRecordMapper<br/>Type-Safe POJO & Extended Time Mapping"]
    PROC --> DB[("MySQL 8 (routemind_db)<br/>Batch PreparedStatements + Active FKs")]
    MGR --> REP["GTFSImportReport<br/>docs/import-reports/*.md"]
```

---

## 2. Dataset Selection & Multi-Agency Deduplication Policy

| Order | Feed Code | Archive | Default Mode | Agency Filter | Rationale |
|---:|---|---|---|---|---|
| 1 | `MTC` | `mtc-bus.zip` | `MTC_BUS` | All (`MTC`) | Full Chennai MTC Bus network (~1.49M stop_times, ~563K shape points). |
| 2 | `CMRL` | `metro-india-metro.zip` | `CHENNAI_METRO` | **`cmrl` only** | Newer feed (`2026-12-07`), includes Phase 2 Yellow Line, route colors, official transfers, and fares. Filtering to `cmrl` excludes bundled `sr` (MRTS) records so MRTS is never imported twice. |
| 3 | `SR` | `suburban-rail-mrts.zip` | `SUBURBAN_RAIL` | All (`SR`) | Authoritative Chennai Suburban Railway & MRTS schedules. |
| — | *(Excluded)* | `metro-cmrl.zip` | — | **Not imported** | Superseded by `metro-india-metro.zip`; retained untouched in `datasets/incoming/` for reference only. |

### Consistent Cross-File Agency Filtering
When `allowedAgencyIds = {"cmrl"}` is active on `metro-india-metro.zip`, `GTFSFeedProcessor` performs a lightweight streaming pre-scan (`routes.txt` → `trips.txt` → `stop_times.txt` → `stops.txt` parent hierarchy) storing only small ID sets in memory. This ensures **`sr` (MRTS) records are filtered consistently across all files**: `agency.txt`, `stops.txt`, `routes.txt`, `trips.txt`, `stop_times.txt`, `shapes.txt`, `transfers.txt`, `fare_attributes.txt`, and `fare_rules.txt`.

---

## 3. Streaming & Batch Performance Strategy

- **Zero Full-File Buffering:** `GTFSCSVReader` wraps `BufferedReader` (64 KB buffer) + UTF-8 BOM stripping + Apache Commons `CSVParser` streaming `Iterator<CSVRecord>`. `stop_times.txt` (~67.6 MB, ~1.49M rows) and `shapes.txt` (~18.3 MB, ~563K rows) are never loaded into a Java `List`.
- **JDBC Batching & Feed-Scoped Key Reload:** All 11 processors (`AgencyProcessor`, `StopProcessor`, `RouteProcessor`, `CalendarProcessor`, `CalendarDateProcessor`, `TripProcessor`, `StopTimeProcessor`, `FrequencyProcessor`, `ShapeProcessor`, `TransferProcessor`, and `FareProcessor`) use configurable JDBC batch insertion (`addBatch()` + `executeBatch()` + per-batch `conn.commit()`) over a single connection with `rewriteBatchedStatements=true`. Parent-entity processors (`Agency`, `Stop`, `Route`, `Calendar`, `Trip`, `FareProcessor` attributes) reload authoritative `gtfs_*_id -> *_pk` lookup maps via a single `SELECT ... WHERE feed_id = ?` after batch commit—avoiding fragile multi-row generated-key quirks while keeping all composite foreign keys active.
- **Explicit Metric & Report Separation:** `GTFSImportReport` tracks `recordsProcessed`, `validatedRecords` (dry-run validated), `insertionAttempts` (DB rows submitted; `0` in dry-run), `recordsInserted` (confirmed DB inserts; `0` in dry-run), `duplicateRecords`, `filteredOutRecords`, and `rejectedRecords` independently. Dry-run reports are written to `docs/import-reports/<feed>-dry-run-report.md` with a `# GTFS Dry-Run Validation Report` heading, whereas actual database import reports are written to `docs/import-reports/<feed>-import-report.md` with a `# GTFS Database Import Report` heading.
- **Constraints Preserved:** Foreign keys and feed-scoped composite constraints remain **enabled** throughout ingestion (never disabled for speed). Secondary indexes in `database/schema/indexes.sql` may optionally be applied after initial bulk load for faster B-tree construction.
- **Progress Logging:** Periodic SLF4J progress logs are emitted every `10,000` trips and every `100,000` `stop_times`/`shapes` rows.

---

## 4. Idempotent Import & Failure Recovery Strategy

Every feed's lifecycle is persisted in `gtfs_feeds.import_status`:

| State | Meaning | Next Action |
|---|---|---|
| `PENDING` | Feed not yet imported. | Safe to run normal import. |
| `PROCESSING` | Import currently in progress (or interrupted abruptly). | Blocked from duplicate import until explicit reset. |
| `COMPLETED` | All records imported with zero errors/rejections. | Automatically skipped on repeated runs (idempotent). |
| `PARTIALLY_COMPLETED` | Import finished with rejected records or halted after partial batch commits. | Never falsely marked `COMPLETED`; review report/logs, then run explicit `--reset=<FEED_CODE>` before retrying. |
| `FAILED` | Validation or fatal error before database writes completed. | Fix source/config issue, run explicit `--reset=<FEED_CODE>` if a feed row exists, and retry. |

> **Safety & Recovery Rule:** Existing database records are **never** deleted automatically, and a feed with rejected records, errors, or mid-run failure is **never** marked `COMPLETED`. Retrying a `FAILED`, `PROCESSING`, or `PARTIALLY_COMPLETED` feed is blocked until an explicit transactional reset (`GTFSImportManager.resetFeed(feedCode)` or `--reset=MTC`) removes that feed's row in `gtfs_feeds`, cascades cleanly to all feed-scoped child tables, and verifies zero stale rows remain.
