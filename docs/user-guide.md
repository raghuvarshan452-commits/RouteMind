# RouteMind — User Guide

RouteMind is a Java 17 desktop application for planning and visualizing multimodal public transport journeys across Chennai (**MTC Bus**, **Chennai Metro / CMRL**, and **Chennai Suburban Railway & MRTS**).

---

## 1. Prerequisites

- **Java 17+** (`java -version`)
- **Apache Maven 3.8+** (`mvn -version`) — required to build from source
- **MySQL Server 8.0+** running locally

---

## 2. Database Setup & GTFS Import

1. **Create the `routemind_db` schema and indexes:**
   ```bash
   mysql -u root -p < database/schema/schema.sql
   mysql -u root -p < database/schema/indexes.sql
   ```
2. **Configure database credentials:**
   Copy `config/application.properties.example` to `config/database.properties` (or `src/main/resources/config/database.properties`) and fill in `db.url`, `db.username`, and `db.password`.
   *(Alternatively, set environment variables `ROUTEMIND_DB_URL`, `ROUTEMIND_DB_USERNAME`, and `ROUTEMIND_DB_PASSWORD`.)*
3. **Import the Chennai GTFS datasets** (stored read-only in `datasets/incoming/`):
   ```bash
   # Optional dry-run (no database writes)
   mvn exec:java -Dexec.mainClass="com.routemind.importer.GTFSImporter" -Dexec.args="--dry-run"

   # Full import (MTC Bus -> CMRL Metro -> Suburban Rail / MRTS)
   mvn exec:java -Dexec.mainClass="com.routemind.importer.GTFSImporter" -Dexec.args="--import"
   ```
4. **Verify database counts and integrity:**
   ```bash
   mysql -u root -p < scripts/setup-database.sql
   ```

---

## 3. Building & Launching RouteMind

### Build the Runnable JAR
```bash
mvn clean package
```
This produces `target/routemind.jar`.

### Launch on Windows
```bat
scripts\run-routemind.bat
```
Or directly from any OS:
```bash
java -Xmx2g -jar target/routemind.jar
```
Or via Maven during development:
```bash
mvn exec:java
```

---

## 4. Using the Desktop Interface

- **Dashboard:** Displays live database connectivity, active feed status, total stops, edges, and quick network health indicators.
- **Journey Planner:**
  1. Search and select a **Source Stop** and **Destination Stop** by stop name or GTFS stop ID.
  2. Choose the **Travel Date** (`YYYY-MM-DD`) and **Departure Time** (`HH:MM:SS`, including extended post-midnight GTFS times).
  3. Filter by **Transport Modes** (MTC Bus, Chennai Metro, Suburban Rail, MRTS), **Ranking** (`FASTEST`, `FEWEST_TRANSFERS`, `LEAST_WALKING`), **Max Transfers**, **Max Walk (m)**, and transfer verification options.
  4. Click **Search Journeys**. Select any result card to view step-by-step legs, waiting times, transfer classifications, frequency-based estimate badges, and fare notes.
  5. Click **Highlight on Map** to visualize the exact real-edge route in the Network Visualization view.
- **Transport Network Visualization:**
  - **Pan:** Left-click and drag on the canvas.
  - **Zoom:** Mouse wheel, or use the **Zoom +**, **Zoom -**, **Fit Screen**, and **Reset** toolbar buttons.
  - **Filter Layers:** Toggle Bus, Metro, Suburban Rail, MRTS, Official Transfers, Estimated Walking, and Unverified Connections.
  - **Inspect & Plan from Map:** Click any stop node to inspect its GTFS metadata and click **Set as Source** or **Set as Destination** to jump directly to the Journey Planner.
- **Network Statistics:** Summarizes node counts, edge breakdowns by mode/transfer type, validation status, and connected component diagnostics.
- **Settings:** Displays the sanitized database URL (passwords masked) and provides a **Reload Graph** button to refresh data after importing new GTFS feeds.

---

## 5. Troubleshooting

| Symptom | Resolution |
|---|---|
| `DB: Disconnected` warning on startup | Verify MySQL 8 is running and check `config/database.properties`. Click **Reload** in Settings after fixing. |
| `Graph: Unavailable` or 0 stops | Run the GTFS importer (`--import`) and verify `gtfs_feeds.import_status = 'COMPLETED'` via `scripts/setup-database.sql`. |
| `No route found` | Verify the travel date falls within the feed's service calendar window, check selected transport modes, or increase max transfers / walking distance. |
| `OutOfMemoryError` on full Chennai dataset | Launch with `-Xmx2g` (default in `scripts/run-routemind.bat`). |
