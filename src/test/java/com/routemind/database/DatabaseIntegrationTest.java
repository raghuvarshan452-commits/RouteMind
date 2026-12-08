package com.routemind.database;

import com.routemind.dao.AgencyDAO;
import com.routemind.dao.JourneyHistoryDAO;
import com.routemind.dao.RouteDAO;
import com.routemind.dao.StopDAO;
import com.routemind.dao.StopTimeDAO;
import com.routemind.dao.TripDAO;
import com.routemind.dao.UserDAO;
import com.routemind.model.Agency;
import com.routemind.model.JourneyHistory;
import com.routemind.model.Route;
import com.routemind.model.Stop;
import com.routemind.model.StopTime;
import com.routemind.model.TransportMode;
import com.routemind.model.Trip;
import com.routemind.model.User;
import com.routemind.utils.GtfsTimeUtils;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.mindrot.jbcrypt.BCrypt;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integration tests verifying MySQL 8 JDBC connectivity, schema initialization,
 * table existence, foreign keys, unique constraints, DAO CRUD, transaction rollback,
 * and extended GTFS time persistence (> 24:00:00).
 *
 * <p>Requires a local MySQL 8 server configured via {@code config/database.properties}
 * or {@code ROUTEMIND_DB_*} environment variables. If no database configuration or
 * live MySQL server is available, tests are skipped cleanly via JUnit Assumptions.</p>
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class DatabaseIntegrationTest {

    private static final String TEST_FEED_CODE = "JUNIT_TEST_FEED";
    private static final String TEST_FEED_CODE_2 = "JUNIT_TEST_FEED_2";
    private static final String TEST_USERNAME = "junit_test_user";

    private static DBConnection dbConnection;
    private static DatabaseInitializer initializer;
    private static TransactionManager transactionManager;
    private static boolean dbAvailable = false;

    @BeforeAll
    static void setUpDatabase() {
        try {
            DatabaseConfig config = DatabaseConfig.load();
            dbConnection = new DBConnection(config);
            initializer = new DatabaseInitializer(dbConnection);
            transactionManager = new TransactionManager(dbConnection);

            // Check server connectivity before running integration tests
            try (Connection serverConn = dbConnection.getServerConnection()) {
                dbAvailable = serverConn != null && serverConn.isValid(5);
            }
        } catch (Exception ex) {
            dbAvailable = false;
        }
    }

    @AfterAll
    static void cleanUpTestData() {
        if (!dbAvailable) {
            return;
        }
        try (Connection conn = dbConnection.getConnection()) {
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM gtfs_feeds WHERE feed_code IN (?, ?)")) {
                ps.setString(1, TEST_FEED_CODE);
                ps.setString(2, TEST_FEED_CODE_2);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = conn.prepareStatement("DELETE FROM users WHERE username IN (?, ?)")) {
                ps.setString(1, TEST_USERNAME);
                ps.setString(2, "junit_rollback_user");
                ps.executeUpdate();
            }
        } catch (SQLException ignored) {
            // Cleanup best-effort only.
        }
    }

    @Test
    @Order(1)
    void testDatabaseInitializationAndRepeatability() throws Exception {
        Assumptions.assumeTrue(dbAvailable, "Skipping live MySQL test: database not configured or unreachable.");

        DatabaseInitializer.InitializationStatus firstRun = initializer.initialize();
        assertTrue(firstRun.isSuccess(), firstRun.getMessage());
        assertTrue(firstRun.getMissingTables().isEmpty());
        assertEquals(DatabaseInitializer.REQUIRED_TABLES.size(), firstRun.getVerifiedTables().size());

        // Repeatability check: running initialize() again must succeed idempotently
        DatabaseInitializer.InitializationStatus secondRun = initializer.initialize();
        assertTrue(secondRun.isSuccess(), secondRun.getMessage());
        assertTrue(secondRun.getMissingTables().isEmpty());
    }

    @Test
    @Order(2)
    void testDatabaseConnection() {
        Assumptions.assumeTrue(dbAvailable, "Skipping live MySQL test: database not configured or unreachable.");
        assertTrue(dbConnection.testConnection(), "Expected live connection to routemind_db.");
    }

    @Test
    @Order(3)
    void testInsertRetrieveAndExtendedGtfsTimes() throws Exception {
        Assumptions.assumeTrue(dbAvailable, "Skipping live MySQL test: database not configured or unreachable.");

        long feedId = createTestFeed(TEST_FEED_CODE);

        // 1. AgencyDAO
        AgencyDAO agencyDAO = new AgencyDAO(dbConnection);
        Agency agency = new Agency(feedId, "JUNIT_AG", "JUnit Metro Agency", "https://example.invalid", "Asia/Kolkata", "en");
        long agencyPk = agencyDAO.insert(agency);
        assertTrue(agencyDAO.findById(agencyPk).isPresent());

        // 2. StopDAO
        StopDAO stopDAO = new StopDAO(dbConnection);
        Stop origin = new Stop(feedId, "JUNIT_S1", "JUnit Origin Stop", 13.0827, 80.2707, 0);
        Stop dest = new Stop(feedId, "JUNIT_S2", "JUnit Dest Stop", 13.0604, 80.2496, 0);
        long originPk = stopDAO.insert(origin);
        long destPk = stopDAO.insert(dest);
        assertFalse(stopDAO.search("JUnit Origin").isEmpty());

        // 3. RouteDAO
        RouteDAO routeDAO = new RouteDAO(dbConnection);
        Route route = new Route(feedId, agencyPk, "JUNIT_R1", "JR1", "JUnit Test Corridor", 1, TransportMode.CHENNAI_METRO);
        long routePk = routeDAO.insert(route);
        assertTrue(routeDAO.findById(routePk).isPresent());

        // 4. TripDAO
        TripDAO tripDAO = new TripDAO(dbConnection);
        Trip trip = new Trip(feedId, routePk, null, "JUNIT_T1", "DAILY", "JUnit Dest Stop");
        long tripPk = tripDAO.insert(trip);
        assertTrue(tripDAO.findById(tripPk).isPresent());

        // 5. StopTimeDAO with extended GTFS time 25:15:00 (90900 secs)
        StopTimeDAO stopTimeDAO = new StopTimeDAO(dbConnection);
        long depSecs = GtfsTimeUtils.toSeconds("24:55:00");
        long arrSecs = GtfsTimeUtils.toSeconds("25:15:00");
        StopTime st1 = new StopTime(feedId, tripPk, originPk, 1, depSecs, depSecs, "24:55:00", "24:55:00");
        StopTime st2 = new StopTime(feedId, tripPk, destPk, 2, arrSecs, arrSecs, "25:15:00", "25:15:00");
        stopTimeDAO.insert(st1);
        stopTimeDAO.insert(st2);

        List<StopTime> tripStops = stopTimeDAO.findByTripPk(tripPk);
        assertEquals(2, tripStops.size());
        assertEquals(90900L, tripStops.get(1).getArrivalSecs());
        assertEquals("25:15:00", GtfsTimeUtils.fromSeconds(tripStops.get(1).getArrivalSecs()));

        // 6. UserDAO (BCrypt hash) & JourneyHistoryDAO
        UserDAO userDAO = new UserDAO(dbConnection);
        String hash = BCrypt.hashpw("SecurePass#2026", BCrypt.gensalt(10));
        User user = new User(TEST_USERNAME, "junit_test@example.invalid", hash, "JUnit Tester");
        long userId = userDAO.insert(user);
        Optional<User> loadedUser = userDAO.findByUsername(TEST_USERNAME);
        assertTrue(loadedUser.isPresent());
        assertTrue(BCrypt.checkpw("SecurePass#2026", loadedUser.get().getPasswordHash()));

        JourneyHistoryDAO historyDAO = new JourneyHistoryDAO(dbConnection);
        JourneyHistory history = new JourneyHistory(
                userId, originPk, destPk, "FASTEST", "CHENNAI_METRO",
                LocalDate.of(2026, 6, 1), depSecs, true);
        long historyId = historyDAO.insert(history);
        assertTrue(historyDAO.findById(historyId).isPresent());
    }

    @Test
    @Order(4)
    void testForeignKeyConstraintEnforcement() {
        Assumptions.assumeTrue(dbAvailable, "Skipping live MySQL test: database not configured or unreachable.");

        StopDAO stopDAO = new StopDAO(dbConnection);
        Stop orphanStop = new Stop(999_999_999L, "ORPHAN_STOP", "Invalid Feed Stop", 13.0, 80.2, 0);
        assertThrows(SQLException.class, () -> stopDAO.insert(orphanStop),
                "Expected FK constraint failure when referencing a non-existent feed_id.");
    }

    @Test
    @Order(5)
    void testUniqueConstraintEnforcement() {
        Assumptions.assumeTrue(dbAvailable, "Skipping live MySQL test: database not configured or unreachable.");

        UserDAO userDAO = new UserDAO(dbConnection);
        User duplicateUser = new User(TEST_USERNAME, "different_email@example.invalid", "$2a$10$dummyhashvalueforuniqueconstraint000000000000000000000", "Duplicate");
        assertThrows(SQLException.class, () -> userDAO.insert(duplicateUser),
                "Expected UNIQUE constraint failure on duplicate username.");
    }

    @Test
    @Order(6)
    void testTransactionRollback() throws Exception {
        Assumptions.assumeTrue(dbAvailable, "Skipping live MySQL test: database not configured or unreachable.");

        UserDAO userDAO = new UserDAO(dbConnection);
        String rollbackUsername = "junit_rollback_user";

        assertThrows(IllegalStateException.class, () ->
                transactionManager.executeInTransaction((TransactionManager.TransactionAction) conn -> {
                    User tempUser = new User(rollbackUsername, "rollback@example.invalid",
                            "$2a$10$dummyhashvalueforrollbackcheck00000000000000000000000", "Rollback Test");
                    userDAO.insert(conn, tempUser);
                    throw new IllegalStateException("Simulated failure to trigger rollback");
                })
        );

        assertTrue(userDAO.findByUsername(rollbackUsername).isEmpty(),
                "Rolled-back user must not persist in the database.");
    }

    @Test
    @Order(7)
    void testCrossFeedConsistencyEnforcement() throws Exception {
        Assumptions.assumeTrue(dbAvailable, "Skipping live MySQL test: database not configured or unreachable.");

        long feed1 = createTestFeed(TEST_FEED_CODE);
        long feed2 = createTestFeed(TEST_FEED_CODE_2);

        AgencyDAO agencyDAO = new AgencyDAO(dbConnection);
        long feed1AgencyPk = agencyDAO.insert(
                new Agency(feed1, "F1_AG", "Feed 1 Agency", "https://example.invalid", "Asia/Kolkata", "en"));

        StopDAO stopDAO = new StopDAO(dbConnection);
        long feed1StopPk = stopDAO.insert(new Stop(feed1, "F1_S1", "Feed 1 Stop", 13.08, 80.27, 0));

        RouteDAO routeDAO = new RouteDAO(dbConnection);
        // Attempting to insert a Route in feed2 pointing to an agency from feed1 must fail
        Route crossFeedRoute = new Route(feed2, feed1AgencyPk, "CROSS_R1", "CR1", "Cross-Feed Route", 3, TransportMode.MTC_BUS);
        assertThrows(SQLException.class, () -> routeDAO.insert(crossFeedRoute),
                "Expected composite FK (feed_id, agency_pk) to reject cross-feed agency reference.");

        // Valid route & trip in feed2, then attempt cross-feed stop_time pointing to feed1 stop
        long feed2AgencyPk = agencyDAO.insert(
                new Agency(feed2, "F2_AG", "Feed 2 Agency", "https://example.invalid", "Asia/Kolkata", "en"));
        long feed2RoutePk = routeDAO.insert(
                new Route(feed2, feed2AgencyPk, "F2_R1", "R2", "Feed 2 Route", 3, TransportMode.MTC_BUS));
        TripDAO tripDAO = new TripDAO(dbConnection);
        long feed2TripPk = tripDAO.insert(new Trip(feed2, feed2RoutePk, null, "F2_T1", "DAILY", "Dest"));

        StopTimeDAO stopTimeDAO = new StopTimeDAO(dbConnection);
        StopTime crossFeedStopTime = new StopTime(feed2, feed2TripPk, feed1StopPk, 1, 36000L, 36000L, "10:00:00", "10:00:00");
        assertThrows(SQLException.class, () -> stopTimeDAO.insert(crossFeedStopTime),
                "Expected composite FK (feed_id, stop_pk) to reject cross-feed stop reference.");
    }

    private static long createTestFeed(String feedCode) throws SQLException {
        try (Connection conn = dbConnection.getConnection()) {
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM gtfs_feeds WHERE feed_code = ?")) {
                del.setString(1, feedCode);
                del.executeUpdate();
            }
            String insertSql = "INSERT INTO gtfs_feeds (feed_code, feed_name, publisher_name, feed_version, is_active) "
                    + "VALUES (?, 'JUnit Test Feed', 'RouteMind Tests', 'test-1', 0)";
            try (PreparedStatement ps = conn.prepareStatement(insertSql, Statement.RETURN_GENERATED_KEYS)) {
                ps.setString(1, feedCode);
                ps.executeUpdate();
                try (ResultSet keys = ps.getGeneratedKeys()) {
                    if (keys.next()) {
                        return keys.getLong(1);
                    }
                }
            }
        }
        throw new SQLException("Failed to insert test feed: " + feedCode);
    }
}
