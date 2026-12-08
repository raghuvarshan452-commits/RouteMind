# RouteMind — Preliminary UML Class Diagram (Refined Pre-Stage 2)

This refined UML class diagram reflects the schedule-aware routing engine, verified GTFS fare calculation, explicit three-tier transfer classification, dual Java2D route visualizations, and feed-scoped persistence design. Concrete classes will be implemented incrementally starting in Stage 2.

```mermaid
classDiagram
    %% ===== CORE ENUMERATIONS =====
    class TransportMode {
        <<enumeration>>
        MTC_BUS
        CHENNAI_METRO
        SUBURBAN_MRTS
        WALK_TRANSFER
    }

    class OptimizationCriterion {
        <<enumeration>>
        FASTEST
        SHORTEST_DISTANCE
        CHEAPEST_VERIFIED
    }

    class FareStatus {
        <<enumeration>>
        VERIFIED_COMPLETE
        VERIFIED_PARTIAL
        UNAVAILABLE
    }

    class TransferVerificationLevel {
        <<enumeration>>
        OFFICIAL_GTFS
        ESTIMATED_WALKING
        UNVERIFIED_POTENTIAL
    }

    %% ===== FEED-SCOPED GTFS DOMAIN MODEL =====
    class Stop {
        -String feedId
        -String stopId
        -String stopName
        -double latitude
        -double longitude
        -int locationType
        -String parentStationId
        -String zoneId
        +getFeedScopedKey() String
    }

    class Route {
        -String feedId
        -String routeId
        -String agencyId
        -String shortName
        -String longName
        -TransportMode mode
        -String routeColorHex
        -String routeTextColorHex
    }

    class Trip {
        -String feedId
        -String tripId
        -String routeId
        -String serviceId
        -String shapeId
        -String headsign
        -int directionId
    }

    class StopTime {
        -String feedId
        -String tripId
        -String stopId
        -int stopSequence
        -int arrivalSeconds
        -int departureSeconds
        -String arrivalRaw
        -String departureRaw
    }

    class ServiceCalendar {
        -String feedId
        -String serviceId
        -boolean[] weekdayFlags
        -LocalDate startDate
        -LocalDate endDate
        +isActiveOn(LocalDate date) boolean
    }

    class TransferConnection {
        -String fromStopKey
        -String toStopKey
        -int minTransferTimeSeconds
        -double distanceMeters
        -TransferVerificationLevel verificationLevel
        +isOfficialInterchange() boolean
    }

    class FareAttribute {
        -String feedId
        -String fareId
        -String agencyId
        -BigDecimal price
        -String currencyType
        -Integer transfersAllowed
    }

    class FareRule {
        -String feedId
        -String fareId
        -String routeId
        -String originZoneId
        -String destinationZoneId
    }

    class FareResult {
        -BigDecimal verifiedTotalInr
        -FareStatus status
        -String explanation
    }

    class ShapePoint {
        -String feedId
        -String shapeId
        -int sequence
        -double latitude
        -double longitude
    }

    %% ===== JOURNEY & QUERY MODEL =====
    class JourneyQuery {
        -String originStopKey
        -String destinationStopKey
        -LocalDate serviceDate
        -int departureTimeSeconds
        -Set~TransportMode~ allowedModes
        -OptimizationCriterion criterion
        -boolean allowEstimatedWalking
        -boolean allowUnverifiedConnections
    }

    class JourneyLeg {
        -Stop fromStop
        -Stop toStop
        -Route route
        -String tripId
        -TransportMode mode
        -int scheduledDepartureSecs
        -int scheduledArrivalSecs
        -int waitingSeconds
        -int durationSeconds
        -double distanceKm
        -TransferVerificationLevel transferLevel
        -BigDecimal verifiedFareInr
        -FareStatus legFareStatus
        +isTransferLeg() boolean
    }

    class Journey {
        -Stop origin
        -Stop destination
        -LocalDate serviceDate
        -int departureTimeSeconds
        -int arrivalTimeSeconds
        -int totalWaitingSeconds
        -double totalDistanceKm
        -FareResult fareResult
        -List~JourneyLeg~ legs
        +getTransferCount() int
        +isDirect() boolean
    }

    class User {
        -long userId
        -String username
        -String passwordHash
        -LocalDateTime createdAt
    }

    class FavoriteJourney {
        -long favoriteId
        -long userId
        -String originStopKey
        -String destinationStopKey
        -String label
        -LocalDateTime savedAt
    }

    class SearchHistoryEntry {
        -long historyId
        -long userId
        -String originStopKey
        -String destinationStopKey
        -OptimizationCriterion criterion
        -LocalDateTime searchedAt
    }

    %% ===== INFRASTRUCTURE, DAO & IMPORTER =====
    class ConnectionManager {
        -String jdbcUrl
        -String username
        -String password
        +getConnection() Connection
        +testConnection() boolean
    }

    class GtfsFeedImporter {
        -ConnectionManager connectionManager
        +importFeed(Path zipPath, String feedId, String allowedAgencyId) ImportSummary
    }

    class StopDao {
        -ConnectionManager connectionManager
        +findAllBoardableStops() List~Stop~
        +searchByName(String query) List~Stop~
    }

    class StopTimeDao {
        -ConnectionManager connectionManager
        +findDeparturesForActiveServices(Set~String~ serviceKeys) List~StopTime~
        +batchInsert(List~StopTime~ rows) void
    }

    class CalendarDao {
        -ConnectionManager connectionManager
        +findCalendarsByFeed(String feedId) List~ServiceCalendar~
    }

    class TransferDao {
        -ConnectionManager connectionManager
        +findAllTransfers() List~TransferConnection~
    }

    class FareDao {
        -ConnectionManager connectionManager
        +findMatchingFare(String feedId, String originZone, String destZone, String routeId) Optional~FareAttribute~
    }

    class ShapeDao {
        -ConnectionManager connectionManager
        +findShapePoints(String feedId, String shapeId) List~ShapePoint~
    }

    class UserDao {
        -ConnectionManager connectionManager
        +findByUsername(String username) Optional~User~
        +save(User user) long
    }

    class FavoriteDao {
        -ConnectionManager connectionManager
        +findByUserId(long userId) List~FavoriteJourney~
        +save(FavoriteJourney favorite) void
    }

    class HistoryDao {
        -ConnectionManager connectionManager
        +findRecentByUserId(long userId, int limit) List~SearchHistoryEntry~
        +record(SearchHistoryEntry entry) void
    }

    %% ===== SCHEDULE-AWARE ROUTING ENGINE =====
    class ServiceCalendarResolver {
        -CalendarDao calendarDao
        +getActiveServiceKeys(LocalDate date) Set~String~
    }

    class ScheduleIndex {
        -Map~String, List~StopTime~~ departuresByStop
        +findEarliestDeparture(String stopKey, int readyTimeSecs, Set~String~ activeServices) Optional~StopTime~
    }

    class TransferClassifier {
        +classifyAndBuildTransfers(List~Stop~ stops, List~TransferConnection~ officialTransfers) List~TransferConnection~
    }

    class CostStrategy {
        <<interface>>
        +evaluateTransitionCost(int waitSecs, int rideSecs, int transferSecs, double distKm, BigDecimal verifiedFare) double
    }

    class ScheduleAwareDijkstraRouter {
        -ScheduleIndex scheduleIndex
        -ServiceCalendarResolver calendarResolver
        -Map~String, List~TransferConnection~~ transfersByStop
        +findOptimalJourney(JourneyQuery query, CostStrategy strategy) Optional~Journey~
    }

    %% ===== SERVICES =====
    class FareCalculator {
        -FareDao fareDao
        +calculateJourneyFare(List~JourneyLeg~ legs) FareResult
    }

    class JourneyPlannerService {
        -ScheduleAwareDijkstraRouter router
        -FareCalculator fareCalculator
        -HistoryDao historyDao
        +planJourneys(JourneyQuery query) List~Journey~
    }

    class AuthService {
        -UserDao userDao
        +register(String username, String rawPassword) User
        +authenticate(String username, String rawPassword) Optional~User~
    }

    %% ===== GUI (JAVA SWING & DUAL JAVA2D VIEWS) =====
    class MainFrame {
        -SearchPanel searchPanel
        -ResultsPanel resultsPanel
        -GeographicRouteMapPanel geographicMapPanel
        -SchematicJourneyPanel schematicJourneyPanel
        -JourneyDetailsPanel detailsPanel
    }

    class GeographicRouteMapPanel {
        -Journey activeJourney
        -List~ShapePoint~ shapePoints
        +setJourney(Journey journey, List~ShapePoint~ shapes) void
        #paintComponent(Graphics g) void
    }

    class SchematicJourneyPanel {
        -Journey activeJourney
        +setJourney(Journey journey) void
        #paintComponent(Graphics g) void
    }

    %% ===== RELATIONSHIPS =====
    Journey *-- JourneyLeg : contains
    Journey --> FareResult : priced by
    FareResult --> FareStatus : has
    JourneyLeg --> Stop : from/to
    JourneyLeg --> Route : uses
    JourneyLeg --> TransferVerificationLevel : transfer tier
    Route --> TransportMode : has
    TransferConnection --> TransferVerificationLevel : classified as
    ScheduleAwareDijkstraRouter --> ScheduleIndex : queries departures
    ScheduleAwareDijkstraRouter --> ServiceCalendarResolver : checks active date
    ScheduleAwareDijkstraRouter --> CostStrategy : optimizes with
    ScheduleAwareDijkstraRouter --> TransferConnection : relaxes transfers
    TransferClassifier --> TransferConnection : produces
    FareCalculator --> FareDao : queries rules
    FareCalculator --> FareResult : computes
    JourneyPlannerService --> ScheduleAwareDijkstraRouter : delegates
    JourneyPlannerService --> FareCalculator : verifies fares
    JourneyPlannerService --> HistoryDao : logs queries
    AuthService --> UserDao : persists users
    GtfsFeedImporter --> ConnectionManager : batch loads
    StopDao --> ConnectionManager : uses
    StopTimeDao --> ConnectionManager : uses
    CalendarDao --> ConnectionManager : uses
    TransferDao --> ConnectionManager : uses
    FareDao --> ConnectionManager : uses
    ShapeDao --> ConnectionManager : uses
    UserDao --> ConnectionManager : uses
    FavoriteDao --> ConnectionManager : uses
    HistoryDao --> ConnectionManager : uses
    MainFrame *-- GeographicRouteMapPanel : geographic Java2D view
    MainFrame *-- SchematicJourneyPanel : schematic Java2D view
    MainFrame --> JourneyPlannerService : invokes via SwingWorker
    MainFrame --> AuthService : authenticates
```
