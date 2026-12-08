# RouteMind — Stage 2 Database & JDBC Class Diagram

This UML class diagram reflects the implemented Stage 2 JDBC infrastructure (`com.routemind.database`), DAO foundation (`com.routemind.dao`), supporting domain models (`com.routemind.model`), and extended GTFS time utility (`com.routemind.utils`).

> **Schema Integrity Notes:** All feed-scoped DAOs (`AgencyDAO`, `StopDAO`, `RouteDAO`, `TripDAO`, `StopTimeDAO`) operate against composite `(feed_id, *_pk)` foreign keys in `routemind_db` to prevent cross-feed entity references. Official `transfers` also supports optional feed-scoped `from_route_pk`, `to_route_pk`, `from_trip_pk`, and `to_trip_pk` references. Fare tables implement GTFS Fares v1 (`fare_attributes` + `fare_rules`); GTFS Fares v2 limitations are documented in `database-design.md`.

```mermaid
classDiagram
    class DatabaseConfig {
        -String url
        -String username
        -String password
        +load() DatabaseConfig
        +loadFromFile(Path path) DatabaseConfig
        +getUrl() String
        +getServerUrl() String
        +getUsername() String
        +getPassword() String
    }

    class DBConnection {
        -DatabaseConfig config
        +getConnection() Connection
        +getServerConnection() Connection
        +testConnection() boolean
        +getConfig() DatabaseConfig
    }

    class DatabaseInitializer {
        -DBConnection dbConnection
        +initialize() InitializationStatus
        +initialize(Path schemaPath, Path indexesPath) InitializationStatus
        +verifyRequiredTables() InitializationStatus
    }

    class InitializationStatus {
        -boolean success
        -List~String~ verifiedTables
        -List~String~ missingTables
        -String message
        +isSuccess() boolean
    }

    class TransactionManager {
        -DBConnection dbConnection
        +executeInTransaction(TransactionCallback~T~ callback) T
        +executeInTransaction(TransactionAction action) void
    }

    class GtfsTimeUtils {
        +toSeconds(String gtfsTime) long
        +fromSeconds(long totalSeconds) String
        +isPostMidnight(long totalSeconds) boolean
    }

    class UserDAO {
        -DBConnection dbConnection
        +insert(User user) long
        +update(User user) boolean
        +delete(long userId) boolean
        +findById(long userId) Optional~User~
        +findByUsername(String username) Optional~User~
        +findAll() List~User~
        +search(String keyword) List~User~
    }

    class AgencyDAO {
        -DBConnection dbConnection
        +insert(Agency agency) long
        +update(Agency agency) boolean
        +delete(long agencyPk) boolean
        +findById(long agencyPk) Optional~Agency~
        +findByFeedAndGtfsId(long feedId, String gtfsAgencyId) Optional~Agency~
        +findAll() List~Agency~
        +search(String keyword) List~Agency~
    }

    class StopDAO {
        -DBConnection dbConnection
        +insert(Stop stop) long
        +update(Stop stop) boolean
        +delete(long stopPk) boolean
        +findById(long stopPk) Optional~Stop~
        +findByFeedAndGtfsId(long feedId, String gtfsStopId) Optional~Stop~
        +findAll() List~Stop~
        +search(String nameQuery) List~Stop~
    }

    class RouteDAO {
        -DBConnection dbConnection
        +insert(Route route) long
        +update(Route route) boolean
        +delete(long routePk) boolean
        +findById(long routePk) Optional~Route~
        +findByFeedAndGtfsId(long feedId, String gtfsRouteId) Optional~Route~
        +findAll() List~Route~
        +search(String keyword) List~Route~
    }

    class TripDAO {
        -DBConnection dbConnection
        +insert(Trip trip) long
        +update(Trip trip) boolean
        +delete(long tripPk) boolean
        +findById(long tripPk) Optional~Trip~
        +findByFeedAndGtfsId(long feedId, String gtfsTripId) Optional~Trip~
        +findAll() List~Trip~
        +search(String query) List~Trip~
    }

    class StopTimeDAO {
        -DBConnection dbConnection
        +insert(StopTime stopTime) long
        +insertBatch(Connection conn, List~StopTime~ rows) int
        +update(StopTime stopTime) boolean
        +delete(long stopTimePk) boolean
        +findById(long stopTimePk) Optional~StopTime~
        +findByTripPk(long tripPk) List~StopTime~
        +findAll() List~StopTime~
        +search(long stopPk, long minDepartureSecs, int limit) List~StopTime~
    }

    class FrequencyDAO {
        -DBConnection dbConnection
        +insert(Frequency frequency) long
        +delete(long frequencyPk) boolean
        +findById(long frequencyPk) Optional~Frequency~
        +findByTripPk(long tripPk) List~Frequency~
        +findByFeedId(long feedId) List~Frequency~
    }

    class JourneyHistoryDAO {
        -DBConnection dbConnection
        +insert(JourneyHistory history) long
        +delete(long historyId) boolean
        +findById(long historyId) Optional~JourneyHistory~
        +findAll() List~JourneyHistory~
        +searchByUserId(long userId, int limit) List~JourneyHistory~
    }

    DBConnection --> DatabaseConfig : reads
    DatabaseInitializer --> DBConnection : uses
    DatabaseInitializer --> InitializationStatus : returns
    TransactionManager --> DBConnection : manages
    UserDAO --> DBConnection : uses
    AgencyDAO --> DBConnection : uses
    StopDAO --> DBConnection : uses
    RouteDAO --> DBConnection : uses
    TripDAO --> DBConnection : uses
    StopTimeDAO --> DBConnection : uses
    FrequencyDAO --> DBConnection : uses
    JourneyHistoryDAO --> DBConnection : uses
```
