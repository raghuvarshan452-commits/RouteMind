# RouteMind — Database Entity Relationships

This document visualizes the relational structure and foreign key constraints of `routemind_db` across Dataset Management, Transport Network, Service Calendars, Transfer Management, Fare Management, and User Management.

```mermaid
erDiagram
    gtfs_feeds ||--o{ agencies : "scopes"
    gtfs_feeds ||--o{ stops : "scopes"
    gtfs_feeds ||--o{ routes : "scopes"
    gtfs_feeds ||--o{ service_calendars : "scopes"
    gtfs_feeds ||--o{ calendar_dates : "scopes"
    gtfs_feeds ||--o{ trips : "scopes"
    gtfs_feeds ||--o{ stop_times : "scopes"
    gtfs_feeds ||--o{ shapes : "scopes"
    gtfs_feeds ||--o{ frequencies : "scopes"
    gtfs_feeds ||--o{ transfers : "scopes"
    gtfs_feeds ||--o{ fare_attributes : "scopes"
    gtfs_feeds ||--o{ fare_rules : "scopes"

    agencies ||--o{ routes : "operates"
    agencies ||--o{ fare_attributes : "prices"

    routes ||--o{ trips : "schedules (feed-scoped)"
    routes ||--o{ transfers : "optional from_route / to_route"
    routes ||--o{ fare_rules : "optional route filter"

    service_calendars ||--o{ trips : "activates (feed-scoped)"

    trips ||--o{ stop_times : "ordered stops (feed-scoped)"
    trips ||--o{ frequencies : "optional headways (feed-scoped)"
    trips ||--o{ transfers : "optional from_trip / to_trip"

    stops ||--o{ stop_times : "visited by"
    stops ||--o{ transfers : "from_stop / to_stop"
    stops ||--o{ interchange_connections : "from_stop / to_stop"
    stops ||--o{ favourite_routes : "origin / destination"
    stops ||--o{ journey_history : "origin / destination"

    transfers ||--o{ interchange_connections : "backs OFFICIAL_GTFS"

    fare_attributes ||--o{ fare_rules : "applied via"

    users ||--o{ favourite_routes : "saves"
    users ||--o{ journey_history : "records"
```

## Key Foreign-Key, Feed-Consistency & Cascade Policies

| Child Table | Parent Table | Foreign Key | On Delete Policy | Rationale |
|---|---|---|---|---|
| All GTFS tables | `gtfs_feeds` | `feed_id` | `CASCADE` | Re-importing or removing a GTFS feed cleanly purges all child records of that feed without affecting other feeds. |
| `routes` | `agencies` | `(feed_id, agency_pk)` | `CASCADE` | Composite FK guarantees a route cannot reference an agency from a different feed. |
| `trips` | `routes` | `(feed_id, route_pk)` | `CASCADE` | Composite FK guarantees a trip belongs to the same feed as its route. |
| `trips` | `service_calendars` | `(feed_id, calendar_pk)` | `CASCADE` | Nullable `calendar_pk` allows `calendar_dates`-only feeds while blocking cross-feed calendar references when non-null. |
| `stop_times` | `trips`, `stops` | `(feed_id, trip_pk)`, `(feed_id, stop_pk)` | `CASCADE` | Guarantees every stop-time event references a trip and stop within the exact same GTFS feed. |
| `transfers` | `stops`, `routes`, `trips` | `(feed_id, from/to_stop_pk)`, `(feed_id, from/to_route_pk)`, `(feed_id, from/to_trip_pk)` | `CASCADE` | Preserves optional GTFS route/trip transfer fields while strictly enforcing single-feed integrity. |
| `fare_attributes`, `fare_rules` | `agencies`, `fare_attributes`, `routes` | `(feed_id, agency_pk)`, `(feed_id, fare_attr_pk)`, `(feed_id, route_pk)` | `CASCADE` | Prevents cross-feed fare rule misattribution. |
| `interchange_connections` | `stops`, `transfers` | `from_stop_pk`, `to_stop_pk`, `source_transfer_pk` | `CASCADE` / `SET NULL` | Intentionally allows cross-feed multimodal transfers (e.g., MTC Bus ↔ CMRL Metro) while linking `OFFICIAL_GTFS` rows back to `transfers`. |
| `favourite_routes` | `users` | `user_id` | `CASCADE` | Deleting a user removes their saved favourites. |
| `journey_history` | `users` | `user_id` | `SET NULL` | Supports anonymous searches (`user_id IS NULL`) and preserves anonymized history if a user account is removed. |
