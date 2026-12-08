# RouteMind — GTFS Dataset Inspection & Analysis Report

> **Inspection Method:** Read-only programmatic inspection directly against the original ZIP archives in `datasets/incoming/` (no source ZIP files were modified or overwritten).  
> **Inspection Date:** 2026-12-08

---

## 1. Executive Summary

All four GTFS ZIP archives supplied in `datasets/incoming/` were inspected programmatically for file inventory, CSV headers, exact row counts, agency metadata, feed validity dates, geographic bounding boxes, fare tables, and cross-feed overlap.

| Dataset Archive | Archive Size | Agency (ID) | Feed Version | Validity Window | Stops | Routes | Trips | Stop Times | Fares Present? |
|---|---:|---|---|---|---:|---:|---:|---:|---|
| `mtc-bus.zip` | 14.50 MB | MTC (`MTC`) | `chennai-one-2026-10-17+loopfix-2026-12-06` | `20260101` – `20271231` | 3,834 | 1,135 | 51,743 | 1,488,562 | No |
| `metro-cmrl.zip` | 139.7 KB | CMRL (`CMRL`) | `chennai-one-2026-10-17+cumta` | `20260101` – `20271231` | 294 | 3 | 749 | 14,828 | Yes (6 attrs / 1,600 rules) |
| `metro-india-metro.zip` | 213.8 KB | CMRL (`cmrl`) & Southern Railway (`sr`) | `2026-12-07-5276f57` | `20261207` – `20271207` | 327 | 4 | 1,267 | 22,141 | Yes (7 attrs / 2,930 rules) |
| `suburban-rail-mrts.zip` | 188.6 KB | Southern Railway (`SR`) | `chennai-one-2026-10-17+cumta` | `20260101` – `20271231` | 388 | 753 | 756 | 15,300 | No |

### Key Verification Note on MTC Bus Volume
- Initial notes estimated ~4.9 million trip records in `mtc-bus.zip`. Programmatic inspection confirms **`trips.txt` contains 51,743 trip records** (its uncompressed file size is **4,927,395 bytes ≈ 4.9 MB**), while **`stop_times.txt` contains 1,488,562 rows** and expands to **67,632,837 bytes (~67.6 MB)**.
- Batch JDBC ingestion with streaming CSV parsing (`commons-csv`) is still mandatory for `mtc-bus.zip` (`1.49M` stop-time rows and `562,925` shape points).

---

## 2. Detailed Dataset Profiles

### 2.1 `mtc-bus.zip` (MTC Bus)
- **Publisher:** Reclaim Chennai (`https://maps.reclaimchennai.city`)
- **Feed Version:** `chennai-one-2026-10-17+loopfix-2026-12-06`
- **Feed Validity:** `20260101` to `20271231` (1 `calendar.txt` entry: `Regular`, Mon–Sun)
- **Agency:** `MTC` — Metropolitan Transport Corporation (Chennai), `Asia/Kolkata`, `en`, `https://mtcbus.tn.gov.in`
- **Geographic Bounds (`stops.txt`):**
  - Latitude: `12.614780` to `13.490421`
  - Longitude: `79.785160` to `80.335917`
  - Coordinate Quality: 3,834 / 3,834 valid non-zero coordinates; 0 duplicate `stop_id`s
- **Route Types:** `3` (Bus) — 1,135 routes, 4,430 distinct shapes
- **Fare Information:** **None** (`fare_attributes.txt` and `fare_rules.txt` absent)
- **Optional Files Missing:** `calendar_dates.txt`, `transfers.txt`, `fare_attributes.txt`, `fare_rules.txt`, `pathways.txt`, `frequencies.txt`
- **Timing Note:** `2,221` rows in `stop_times.txt` have GTFS post-midnight timestamps (`>= 24:00:00`).

| File | Rows | Uncompressed Size | CSV Column Headers |
|---|---:|---:|---|
| `agency.txt` | 1 | 151 B | `agency_id, agency_name, agency_url, agency_timezone, agency_lang` |
| `calendar.txt` | 1 | 128 B | `service_id, monday, tuesday, wednesday, thursday, friday, saturday, sunday, start_date, end_date` |
| `feed_info.txt` | 1 | 204 B | `feed_publisher_name, feed_publisher_url, feed_lang, feed_start_date, feed_end_date, feed_version` |
| `routes.txt` | 1,135 | 61.5 KB | `route_id, route_short_name, route_long_name, route_type, agency_id` |
| `shapes.txt` | 562,925 | 18.30 MB | `shape_id, shape_pt_lat, shape_pt_lon, shape_pt_sequence` |
| `stop_times.txt` | 1,488,562 | 67.63 MB | `trip_id, arrival_time, departure_time, stop_id, stop_sequence` |
| `stops.txt` | 3,834 | 177.0 KB | `stop_id, stop_name, stop_lat, stop_lon` |
| `trips.txt` | 51,743 | 4.93 MB | `trip_id, route_id, service_id, direction_id, shape_id, trip_headsign, service_tier, vehicle_number, wheelchair_accessible, vehicle_fuel` |

---

### 2.2 `metro-cmrl.zip` (Chennai Metro — Reclaim Chennai / CUMTA Snapshot)
- **Publisher:** Reclaim Chennai (`https://maps.reclaimchennai.city`)
- **Feed Version:** `chennai-one-2026-10-17+cumta`
- **Feed Validity:** `20260101` to `20271231` (1 `calendar.txt` entry: `Regular`, Mon–Sun)
- **Agency:** `CMRL` — Chennai Metro Rail Limited, `Asia/Kolkata`, `en`, `https://chennaimetrorail.org`
- **Geographic Bounds (`stops.txt`):**
  - Latitude: `12.980658` to `13.184304`
  - Longitude: `80.163901` to `80.309108`
  - Coordinate Quality: 294 / 294 valid non-zero coordinates; 0 duplicate `stop_id`s
  - Location Types: `0` (Boardable Stops/Platforms): **41**, `1` (Parent Stations): **41**, `2` (Entrances/Exits): **212**
- **Routes (`route_type = 1`, Subway/Metro):** 3 routes (`Blue`, `Green`, `Green Direct`) — Phase 1 network only
- **Fare Information:** Present — 6 fare slabs (`F0` = ₹0 same-station, `F1` = ₹10, `F2` = ₹20, `F3` = ₹30, `F4` = ₹40, `F5` = ₹50 INR), 1,600 origin–destination `fare_rules.txt` entries
- **Optional Files Missing:** `calendar_dates.txt`, `transfers.txt`, `frequencies.txt`, `translations.txt`
- **Timing Note:** `0` rows with timestamps `>= 24:00:00`.

| File | Rows | Uncompressed Size | CSV Column Headers |
|---|---:|---:|---|
| `agency.txt` | 1 | 138 B | `agency_id, agency_name, agency_url, agency_timezone, agency_lang` |
| `calendar.txt` | 1 | 128 B | `service_id, monday, tuesday, wednesday, thursday, friday, saturday, sunday, start_date, end_date` |
| `fare_attributes.txt` | 6 | 170 B | `fare_id, price, currency_type, payment_method, transfers, agency_id` |
| `fare_rules.txt` | 1,600 | 17.6 KB | `fare_id, origin_id, destination_id` |
| `feed_info.txt` | 1 | 191 B | `feed_publisher_name, feed_publisher_url, feed_lang, feed_start_date, feed_end_date, feed_version` |
| `pathways.txt` | 212 | 6.4 KB | `pathway_id, from_stop_id, to_stop_id, pathway_mode, is_bidirectional` |
| `routes.txt` | 3 | 294 B | `route_id, route_short_name, route_long_name, route_type, agency_id` |
| `shapes.txt` | 2,621 | 91.7 KB | `shape_id, shape_pt_lat, shape_pt_lon, shape_pt_sequence` |
| `stop_times.txt` | 14,828 | 570.9 KB | `trip_id, arrival_time, departure_time, stop_id, stop_sequence` |
| `stops.txt` | 294 | 31.6 KB | `stop_id, stop_code, stop_name, stop_desc, stop_lat, stop_lon, zone_id, location_type, parent_station` |
| `trips.txt` | 749 | 76.1 KB | `trip_id, route_id, service_id, direction_id, shape_id, trip_headsign, service_tier, vehicle_number, wheelchair_accessible, vehicle_fuel` |

---

### 2.3 `metro-india-metro.zip` (Chennai Metro + MRTS — India Metro / reclaim.city)
- **Publisher:** India Metro (`https://metro.reclaim.city/`)
- **Feed Version:** `2026-12-07-5276f57`
- **Feed Validity:** `20261207` to `20271207` (5 `calendar.txt` service patterns: `MS` Mon–Sat, `MF` Mon–Fri, `SA` Saturday, `SU` Sunday, `D1111111` Daily)
- **Agencies (2):**
  1. `cmrl` — Chennai Metro Rail Limited (`https://chennaimetrorail.org/`)
  2. `sr` — Southern Railway (`https://sr.indianrailways.gov.in/`)
- **Geographic Bounds (`stops.txt`):**
  - Latitude: `12.967090` to `13.184304`
  - Longitude: `80.081790` to `80.309101` (extends further west to Poonamallee Bypass on Phase 2 Yellow Line)
  - Coordinate Quality: 327 / 327 valid non-zero coordinates; 0 duplicate `stop_id`s
  - Location Types: `0` (Boardable Stops/Platforms): **74**, `1` (Parent Stations): **41**, `2` (Entrances/Exits): **212**
- **Routes (4):**
  - `blue` (`cmrl`, `route_type=1`, `#1565C0`): Blue Line — 412 trips, 9,664 stop_times
  - `green` (`cmrl`, `route_type=1`, `#2E9D4F`): Green Line — 343 trips, 6,077 stop_times
  - `yellow` (`cmrl`, `route_type=1`, `#E2B100`): Yellow Line (Phase 2: Poonamallee Bypass – Vadapalani, 11 stations) — 414 trips, 4,554 stop_times
  - `mrts` (`sr`, `route_type=2`, `#8B9097`): MRTS (Beach – St. Thomas Mount, 20 stations) — 98 trips, 1,846 stop_times
- **Fare Information:** Present — 7 fare attributes:
  - CMRL: `cmrl_INR10` (₹10), `cmrl_INR20` (₹20), `cmrl_INR30` (₹30), `cmrl_INR40` (₹40), `cmrl_INR50` (₹50)
  - Southern Railway MRTS: `sr_INR5` (₹5), `sr_INR10` (₹10)
  - `fare_rules.txt`: 2,930 origin–destination zone pairs
- **Transfers (`transfers.txt`):** 12 explicit interchange records with `transfer_type=2` and verified `min_transfer_time` (180s at Alandur and Central between Blue/Green; 420s at Central Metro↔MRTS; 480s at St. Thomas Mount Metro↔MRTS)
- **Frequencies (`frequencies.txt`):** 4 Sunday (`SU`) headway entries (`blue-up/down` 480s, `green-up/down` 540s)
- **Translations (`translations.txt`):** 236 rows
- **Optional Files Missing:** `calendar_dates.txt`
- **Timing Note:** `6` rows in `stop_times.txt` have timestamps `>= 24:00:00`.

| File | Rows | Uncompressed Size | CSV Column Headers |
|---|---:|---:|---|
| `agency.txt` | 2 | 209 B | `agency_id, agency_name, agency_url, agency_timezone, agency_lang` |
| `calendar.txt` | 5 | 269 B | `service_id, monday, tuesday, wednesday, thursday, friday, saturday, sunday, start_date, end_date` |
| `fare_attributes.txt` | 7 | 256 B | `fare_id, price, currency_type, payment_method, transfers, agency_id` |
| `fare_rules.txt` | 2,930 | 107.4 KB | `fare_id, origin_id, destination_id` |
| `feed_info.txt` | 1 | 256 B | `feed_publisher_name, feed_publisher_url, feed_lang, feed_start_date, feed_end_date, feed_version, feed_contact_url` |
| `frequencies.txt` | 4 | 219 B | `trip_id, start_time, end_time, headway_secs, exact_times` |
| `pathways.txt` | 232 | 10.8 KB | `pathway_id, from_stop_id, to_stop_id, pathway_mode, is_bidirectional` |
| `routes.txt` | 4 | 270 B | `route_id, agency_id, route_short_name, route_long_name, route_type, route_color, route_text_color` |
| `shapes.txt` | 3,069 | 191.2 KB | `shape_id, shape_pt_lat, shape_pt_lon, shape_pt_sequence` |
| `stop_times.txt` | 22,141 | 1.25 MB | `trip_id, arrival_time, departure_time, stop_id, stop_sequence, timepoint` |
| `stops.txt` | 327 | 32.8 KB | `stop_id, stop_name, stop_desc, stop_lat, stop_lon, zone_id, location_type, parent_station` |
| `transfers.txt` | 12 | 498 B | `from_stop_id, to_stop_id, transfer_type, min_transfer_time` |
| `translations.txt` | 236 | 16.4 KB | `table_name, field_name, language, translation, record_id` |
| `trips.txt` | 1,267 | 108.6 KB | `route_id, service_id, trip_id, trip_headsign, trip_short_name, direction_id, shape_id` |

---

### 2.4 `suburban-rail-mrts.zip` (Chennai Suburban Railway & MRTS)
- **Publisher:** Reclaim Chennai (`https://maps.reclaimchennai.city`)
- **Feed Version:** `chennai-one-2026-10-17+cumta`
- **Feed Validity:** `20260101` to `20271231` (4 `calendar.txt` entries: `Regular`, `Daily`, `MonSat`, `Sunday`)
- **Agency:** `SR` — Southern Railway (Chennai Suburban), `Asia/Kolkata`, `en`, `https://sr.indianrailways.gov.in`
- **Geographic Bounds (`stops.txt`):**
  - Latitude: `12.693576` to `13.533168`
  - Longitude: `79.664109` to `80.321748`
  - Coordinate Quality: 388 / 388 valid non-zero coordinates; 0 duplicate `stop_id`s
  - Location Types: `0` (Boardable Stops): **105**, `1` (Parent Stations): **104**, `2` (Entrances/Exits): **179**
- **Routes (`route_type = 2`, Rail):** 753 routes (107 distinct shapes), 756 trips (note: nearly 1-to-1 route-to-trip structure per train number)
- **Fare Information:** **None** (`fare_attributes.txt` and `fare_rules.txt` absent)
- **Optional Files Missing:** `calendar_dates.txt`, `transfers.txt`, `fare_attributes.txt`, `fare_rules.txt`, `frequencies.txt`
- **Timing Note:** `67` rows in `stop_times.txt` have timestamps `>= 24:00:00`.

| File | Rows | Uncompressed Size | CSV Column Headers |
|---|---:|---:|---|
| `agency.txt` | 1 | 149 B | `agency_id, agency_name, agency_url, agency_timezone, agency_lang` |
| `calendar.txt` | 4 | 244 B | `service_id, monday, tuesday, wednesday, thursday, friday, saturday, sunday, start_date, end_date` |
| `feed_info.txt` | 1 | 191 B | `feed_publisher_name, feed_publisher_url, feed_lang, feed_start_date, feed_end_date, feed_version` |
| `pathways.txt` | 179 | 5.5 KB | `pathway_id, from_stop_id, to_stop_id, pathway_mode, is_bidirectional` |
| `routes.txt` | 753 | 18.9 KB | `route_id, route_short_name, route_long_name, route_type, agency_id` |
| `shapes.txt` | 13,748 | 484.4 KB | `shape_id, shape_pt_lat, shape_pt_lon, shape_pt_sequence` |
| `stop_times.txt` | 15,300 | 558.7 KB | `trip_id, arrival_time, departure_time, stop_id, stop_sequence` |
| `stops.txt` | 388 | 24.2 KB | `stop_id, stop_name, stop_desc, stop_lat, stop_lon, zone_id, location_type, parent_station` |
| `trips.txt` | 756 | 55.0 KB | `trip_id, route_id, service_id, direction_id, shape_id, trip_headsign, service_tier, vehicle_number, wheelchair_accessible, vehicle_fuel` |

---

## 3. Head-to-Head Metro Feed Comparison (`metro-cmrl.zip` vs `metro-india-metro.zip`)

| Dimension | `metro-cmrl.zip` | `metro-india-metro.zip` | Advantage |
|---|---|---|---|
| Feed Version & Currency | `chennai-one-2026-10-17+cumta` (Oct 2026) | `2026-12-07-5276f57` (Dec 2026) | `metro-india-metro.zip` |
| Metro Corridors Covered | Phase 1 only (Blue, Green, Green Direct) | Phase 1 + **Phase 2 Yellow Line** (11 new stations: Vadapalani – Poonamallee Bypass) | `metro-india-metro.zip` |
| Stop Coverage | 294 stops (41 stations + 41 platforms + 212 entrances) | 327 stops (all 294 CMRL stops matched within ≤250m + 11 Yellow Line + 20 MRTS) | `metro-india-metro.zip` |
| Exact `stop_id` Overlap | 212 identical entrance IDs; station IDs use short codes (`SAP`, `SME`) | 212 identical entrance IDs; station IDs use readable slugs (`airport`, `alandur:blue`) | `metro-india-metro.zip` |
| Schedule Granularity | 1 flat calendar (`Regular`, Mon–Sun); 749 trips | 5 calendars (`MS`, `MF`, `SA`, `SU`, `D1111111`); 1,169 CMRL trips + 4 Sunday `frequencies.txt` | `metro-india-metro.zip` |
| Interchange Metadata | No `transfers.txt` | 12 explicit `transfers.txt` entries with verified `min_transfer_time` | `metro-india-metro.zip` |
| Route Styling | No `route_color` | Official hex `route_color` & `route_text_color` (ideal for Java2D rendering) | `metro-india-metro.zip` |
| Verified Fares | 6 slabs (`₹0–₹50`), 1,600 rules (Phase 1 only) | 7 slabs (`₹10–₹50` CMRL + `₹5–₹10` MRTS), 2,930 rules (Phase 1 + Phase 2 + MRTS) | `metro-india-metro.zip` |
| Duplication Risk | Overlaps 100% with `metro-india-metro.zip` Phase 1 | Bundles `agency_id=sr` (`route_id=mrts`), which overlaps **15 of 20 stations** with `suburban-rail-mrts.zip` | Requires agency filter |

---

## 4. Primary Metro Feed Recommendation & Deduplication Policy

### Recommendation: Use `metro-india-metro.zip` as the Sole Primary Metro Feed
1. **Exclude `metro-cmrl.zip` from database ingestion.** Every single station and entrance in `metro-cmrl.zip` (294/294) is already represented in `metro-india-metro.zip`, while `metro-india-metro.zip` is more recent (`2026-12-07`), adds the Phase 2 Yellow Line, provides official route colors, includes verified `transfers.txt` interchange times, and offers day-of-week service calendars and expanded fare rules. Retain `metro-cmrl.zip` untouched in `datasets/incoming/` as an archived reference only.
2. **Prevent MRTS Duplication During Ingestion:** Because `metro-india-metro.zip` contains a second agency (`agency_id = 'sr'`, `route_id = 'mrts'`) that overlaps with `suburban-rail-mrts.zip`, the Stage 2 GTFS importer **MUST filter `metro-india-metro.zip` to `agency_id = 'cmrl'` (`route_type = 1`: Blue, Green, Yellow)** for stops, routes, trips, stop_times, and shapes.
3. **Preserve Cross-Mode Value Without Duplication:**
   - All Suburban Railway & MRTS routes/schedules come exclusively from `suburban-rail-mrts.zip`.
   - Metro–MRTS interchange links (`Central`, `St. Thomas Mount`) and multimodal bus/rail transfer edges will be generated cleanly via spatial proximity + verified `transfers.txt` timing during graph construction.

---

## 5. Technical Implications for Stage 2 (Schema & Importer)

1. **GTFS Post-Midnight Times (`>= 24:00:00`):** `2,221` MTC Bus rows, `67` Suburban Rail rows, and `6` Metro rows use GTFS extended times (e.g., `24:15:00`). Store arrival/departure times in MySQL as **`INT` seconds since service midnight** (plus optional `VARCHAR(8)` raw string), never `java.time.LocalTime` directly.
2. **Stop Hierarchy (`location_type`):** Filter out `location_type = 2` (station entrances/exits) when building boardable graph vertices; use `location_type = 0` for trip boarding and `parent_station` (`location_type = 1`) for station-level search grouping and inter-line transfers.
3. **Composite Feed-Scoped Primary Keys:** Prefix or scope GTFS IDs with `feed_id` (e.g., `MTC`, `CMRL`, `SR`) in MySQL to prevent cross-feed ID collisions.
4. **Verified-Only Fare Handling:** Only CMRL Metro has complete verified GTFS fare rules. MTC Bus and `suburban-rail-mrts.zip` lack fare files; therefore, RouteMind must never fabricate fares and must mark missing leg fares explicitly as *Fare Not Available in GTFS*.
5. **Sunday Metro Frequencies (`frequencies.txt`):** `metro-india-metro.zip` defines 4 Sunday headway trips in `frequencies.txt`. The Stage 2 importer should support optional `frequencies.txt` gracefully.
