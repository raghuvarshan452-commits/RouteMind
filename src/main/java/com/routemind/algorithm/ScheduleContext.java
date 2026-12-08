package com.routemind.algorithm;

import com.routemind.database.DBConnection;
import com.routemind.model.Frequency;
import com.routemind.model.TransportMode;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe, immutable schedule context loaded once from MySQL (or constructed
 * in memory for unit tests) supplying service calendars, calendar-date exceptions,
 * frequency rules, trip-start offsets, and route display metadata to
 * {@link TimeDependentDijkstra} and the Stage 6 planner without per-edge DB queries.
 */
public final class ScheduleContext {

    private final Map<Long, TripServiceInfo> tripServiceMap;
    private final Map<String, CalendarRule> calendarsByFeedService;
    private final Map<String, Map<LocalDate, Integer>> exceptionsByFeedService;
    private final Map<Long, List<Frequency>> frequenciesByTripPk;
    private final Map<Long, RouteInfo> routesByPk;

    /** Thread-safe cache: (feedId|serviceId|date) -> active boolean. */
    private final ConcurrentHashMap<String, Boolean> activeServiceCache = new ConcurrentHashMap<>();

    private ScheduleContext(Builder builder) {
        this.tripServiceMap = Map.copyOf(builder.tripServiceMap);
        this.calendarsByFeedService = Map.copyOf(builder.calendarsByFeedService);

        Map<String, Map<LocalDate, Integer>> excCopy = new HashMap<>();
        for (Map.Entry<String, Map<LocalDate, Integer>> e : builder.exceptionsByFeedService.entrySet()) {
            excCopy.put(e.getKey(), Map.copyOf(e.getValue()));
        }
        this.exceptionsByFeedService = Map.copyOf(excCopy);

        Map<Long, List<Frequency>> freqCopy = new HashMap<>();
        for (Map.Entry<Long, List<Frequency>> e : builder.frequenciesByTripPk.entrySet()) {
            freqCopy.put(e.getKey(), List.copyOf(e.getValue()));
        }
        this.frequenciesByTripPk = Map.copyOf(freqCopy);
        this.routesByPk = Map.copyOf(builder.routesByPk);
    }

    public static Builder builder() {
        return new Builder();
    }

    public static ScheduleContext empty() {
        return builder().build();
    }

    /**
     * Loads schedule metadata from active, {@code COMPLETED} GTFS feeds in MySQL
     * using compact bulk queries (zero N+1 queries).
     */
    public static ScheduleContext fromDatabase(DBConnection dbConnection) throws SQLException {
        Objects.requireNonNull(dbConnection, "DBConnection must not be null");
        Builder b = builder();

        try (Connection conn = dbConnection.getConnection()) {
            // 1. Service calendars
            String calSql = "SELECT c.feed_id, c.gtfs_service_id, c.monday, c.tuesday, c.wednesday, "
                    + "c.thursday, c.friday, c.saturday, c.sunday, c.start_date, c.end_date "
                    + "FROM service_calendars c "
                    + "INNER JOIN gtfs_feeds f ON c.feed_id = f.feed_id "
                    + "WHERE f.import_status = 'COMPLETED' AND f.is_active = 1";
            try (PreparedStatement ps = conn.prepareStatement(calSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    boolean[] days = new boolean[]{
                            rs.getBoolean("monday"), rs.getBoolean("tuesday"), rs.getBoolean("wednesday"),
                            rs.getBoolean("thursday"), rs.getBoolean("friday"), rs.getBoolean("saturday"),
                            rs.getBoolean("sunday")
                    };
                    b.addCalendar(rs.getLong("feed_id"), rs.getString("gtfs_service_id"),
                            days, rs.getDate("start_date").toLocalDate(), rs.getDate("end_date").toLocalDate());
                }
            }

            // 2. Calendar date exceptions
            String cdSql = "SELECT cd.feed_id, cd.gtfs_service_id, cd.service_date, cd.exception_type "
                    + "FROM calendar_dates cd "
                    + "INNER JOIN gtfs_feeds f ON cd.feed_id = f.feed_id "
                    + "WHERE f.import_status = 'COMPLETED' AND f.is_active = 1";
            try (PreparedStatement ps = conn.prepareStatement(cdSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    b.addCalendarDateException(rs.getLong("feed_id"), rs.getString("gtfs_service_id"),
                            rs.getDate("service_date").toLocalDate(), rs.getInt("exception_type"));
                }
            }

            // 3. Trips + earliest stop departure per trip (for frequency offset calculation)
            String tripSql = "SELECT t.trip_pk, t.feed_id, t.gtfs_trip_id, t.gtfs_service_id, "
                    + "MIN(st.departure_secs) AS first_dep_secs "
                    + "FROM trips t "
                    + "INNER JOIN gtfs_feeds f ON t.feed_id = f.feed_id "
                    + "LEFT JOIN stop_times st ON st.feed_id = t.feed_id AND st.trip_pk = t.trip_pk "
                    + "WHERE f.import_status = 'COMPLETED' AND f.is_active = 1 "
                    + "GROUP BY t.trip_pk, t.feed_id, t.gtfs_trip_id, t.gtfs_service_id";
            try (PreparedStatement ps = conn.prepareStatement(tripSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    long firstDep = rs.getLong("first_dep_secs");
                    if (rs.wasNull()) {
                        firstDep = 0L;
                    }
                    b.addTripService(rs.getLong("trip_pk"), rs.getLong("feed_id"),
                            rs.getString("gtfs_trip_id"), rs.getString("gtfs_service_id"), firstDep);
                }
            }

            // 4. Frequencies
            String freqSql = "SELECT fq.frequency_pk, fq.feed_id, fq.trip_pk, fq.start_secs, "
                    + "fq.end_secs, fq.headway_secs, fq.exact_times "
                    + "FROM frequencies fq "
                    + "INNER JOIN gtfs_feeds f ON fq.feed_id = f.feed_id "
                    + "WHERE f.import_status = 'COMPLETED' AND f.is_active = 1 "
                    + "ORDER BY fq.trip_pk, fq.start_secs ASC";
            try (PreparedStatement ps = conn.prepareStatement(freqSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Frequency fq = new Frequency(
                            rs.getLong("feed_id"), rs.getLong("trip_pk"),
                            rs.getLong("start_secs"), rs.getLong("end_secs"),
                            rs.getInt("headway_secs"), rs.getInt("exact_times"));
                    fq.setFrequencyPk(rs.getLong("frequency_pk"));
                    b.addFrequency(fq);
                }
            }

            // 5. Route display metadata
            String routeSql = "SELECT r.route_pk, r.route_short_name, r.route_long_name, r.transport_mode "
                    + "FROM routes r "
                    + "INNER JOIN gtfs_feeds f ON r.feed_id = f.feed_id "
                    + "WHERE f.import_status = 'COMPLETED' AND f.is_active = 1";
            try (PreparedStatement ps = conn.prepareStatement(routeSql);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    b.addRouteInfo(rs.getLong("route_pk"), rs.getString("route_short_name"),
                            rs.getString("route_long_name"), TransportMode.valueOf(rs.getString("transport_mode")));
                }
            }
        }
        return b.build();
    }

    /**
     * Returns {@code true} if {@code tripPk} operates on {@code serviceDate},
     * honoring both {@code service_calendars} weekday/date windows and
     * {@code calendar_dates} added (1) / removed (2) exceptions.
     *
     * <p>If no calendar metadata has been registered for a trip (e.g., minimal unit
     * test graph), returns {@code true} by default.</p>
     */
    public boolean isTripOperatingOnDate(long tripPk, LocalDate serviceDate) {
        TripServiceInfo info = tripServiceMap.get(tripPk);
        if (info == null) {
            return true;
        }
        String cacheKey = info.feedId() + "|" + info.gtfsServiceId() + "|" + serviceDate;
        return activeServiceCache.computeIfAbsent(cacheKey, k -> evaluateServiceActive(info.feedId(), info.gtfsServiceId(), serviceDate));
    }

    private boolean evaluateServiceActive(long feedId, String serviceId, LocalDate date) {
        String key = feedId + "|" + serviceId;
        Map<LocalDate, Integer> excMap = exceptionsByFeedService.get(key);
        if (excMap != null) {
            Integer excType = excMap.get(date);
            if (excType != null) {
                if (excType == 1) {
                    return true;  // Explicitly added service date
                }
                if (excType == 2) {
                    return false; // Explicitly removed service date
                }
            }
        }

        CalendarRule cal = calendarsByFeedService.get(key);
        if (cal == null) {
            return false;
        }
        if (date.isBefore(cal.startDate()) || date.isAfter(cal.endDate())) {
            return false;
        }
        int dayIdx = mapDayOfWeek(date.getDayOfWeek());
        return cal.weekdayFlags()[dayIdx];
    }

    public List<Frequency> getFrequencies(long tripPk) {
        return frequenciesByTripPk.getOrDefault(tripPk, Collections.emptyList());
    }

    public long getTripFirstDepartureSeconds(long tripPk) {
        TripServiceInfo info = tripServiceMap.get(tripPk);
        return (info != null) ? info.firstDepartureSeconds() : 0L;
    }

    public String getGtfsTripId(long tripPk) {
        TripServiceInfo info = tripServiceMap.get(tripPk);
        return (info != null) ? info.gtfsTripId() : String.valueOf(tripPk);
    }

    public RouteInfo getRouteInfo(long routePk) {
        return routesByPk.get(routePk);
    }

    private static int mapDayOfWeek(DayOfWeek dow) {
        return switch (dow) {
            case MONDAY -> 0;
            case TUESDAY -> 1;
            case WEDNESDAY -> 2;
            case THURSDAY -> 3;
            case FRIDAY -> 4;
            case SATURDAY -> 5;
            case SUNDAY -> 6;
        };
    }

    public record TripServiceInfo(long tripPk, long feedId, String gtfsTripId,
                                  String gtfsServiceId, long firstDepartureSeconds) {
    }

    public record CalendarRule(boolean[] weekdayFlags, LocalDate startDate, LocalDate endDate) {
    }

    public record RouteInfo(long routePk, String shortName, String longName, TransportMode mode) {
    }

    public static final class Builder {
        private final Map<Long, TripServiceInfo> tripServiceMap = new HashMap<>();
        private final Map<String, CalendarRule> calendarsByFeedService = new HashMap<>();
        private final Map<String, Map<LocalDate, Integer>> exceptionsByFeedService = new HashMap<>();
        private final Map<Long, List<Frequency>> frequenciesByTripPk = new HashMap<>();
        private final Map<Long, RouteInfo> routesByPk = new HashMap<>();

        public Builder addTripService(long tripPk, long feedId, String gtfsTripId,
                                      String gtfsServiceId, long firstDepartureSeconds) {
            tripServiceMap.put(tripPk, new TripServiceInfo(tripPk, feedId, gtfsTripId, gtfsServiceId, firstDepartureSeconds));
            return this;
        }

        public Builder addCalendar(long feedId, String gtfsServiceId, boolean[] weekdayFlags,
                                   LocalDate startDate, LocalDate endDate) {
            calendarsByFeedService.put(feedId + "|" + gtfsServiceId,
                    new CalendarRule(weekdayFlags.clone(), startDate, endDate));
            return this;
        }

        public Builder addCalendarDateException(long feedId, String gtfsServiceId,
                                                LocalDate serviceDate, int exceptionType) {
            exceptionsByFeedService
                    .computeIfAbsent(feedId + "|" + gtfsServiceId, k -> new HashMap<>())
                    .put(serviceDate, exceptionType);
            return this;
        }

        public Builder addFrequency(Frequency frequency) {
            frequenciesByTripPk.computeIfAbsent(frequency.getTripPk(), k -> new ArrayList<>()).add(frequency);
            return this;
        }

        public Builder addRouteInfo(long routePk, String shortName, String longName, TransportMode mode) {
            routesByPk.put(routePk, new RouteInfo(routePk, shortName, longName, mode));
            return this;
        }

        public ScheduleContext build() {
            return new ScheduleContext(this);
        }
    }
}
