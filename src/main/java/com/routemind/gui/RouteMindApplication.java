package com.routemind.gui;

import com.routemind.algorithm.ScheduleContext;
import com.routemind.database.DBConnection;
import com.routemind.database.DatabaseConfig;
import com.routemind.database.DatabaseInitializer;
import com.routemind.graph.GraphBuildReport;
import com.routemind.graph.GraphBuilder;
import com.routemind.graph.GraphValidator;
import com.routemind.graph.TransportGraph;
import com.routemind.graph.repository.GraphRepository;
import com.routemind.gui.components.StatusIndicator;
import com.routemind.gui.theme.ThemeManager;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JOptionPane;
import javax.swing.SwingWorker;
import java.awt.EventQueue;
import java.awt.GraphicsEnvironment;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Main Java Swing desktop application entry point for RouteMind.
 *
 * <p>Prevents overlapping simultaneous reload operations via {@link ReloadCoordinator},
 * ignores stale worker completions, restores loading indicators on all success/error/cancel
 * paths, and sanitizes all error messages so database credentials are never exposed.</p>
 */
public final class RouteMindApplication {

    private static final Logger LOGGER = LoggerFactory.getLogger(RouteMindApplication.class);

    private final ReloadCoordinator reloadCoordinator = new ReloadCoordinator();
    private final AtomicBoolean shuttingDown = new AtomicBoolean(false);
    private SwingWorker<BootstrapData, Void> activeBootstrapWorker;
    private MainFrame mainFrame;

    public static void main(String[] args) {
        if (GraphicsEnvironment.isHeadless()) {
            LOGGER.error("Cannot launch RouteMind Swing GUI in a headless environment.");
            return;
        }
        EventQueue.invokeLater(() -> {
            ThemeManager.applyTheme();
            RouteMindApplication app = new RouteMindApplication();
            app.start();
        });
    }

    public void start() {
        mainFrame = new MainFrame(this::loadBackendAsync, this::shutdown);
        mainFrame.setVisible(true);
        loadBackendAsync();
    }

    /**
     * Cancels any active bootstrap worker and panel background tasks during window close.
     */
    public void shutdown() {
        if (!shuttingDown.compareAndSet(false, true)) {
            return;
        }
        if (activeBootstrapWorker != null && !activeBootstrapWorker.isDone()) {
            activeBootstrapWorker.cancel(true);
        }
        if (mainFrame != null) {
            mainFrame.shutdown();
        }
        LOGGER.info("RouteMind desktop application shutdown complete.");
    }

    /**
     * Loads database configuration, verifies tables, builds the multimodal
     * {@link TransportGraph}, and loads {@link ScheduleContext} on a background thread.
     * Prevents simultaneous overlapping reload operations.
     */
    public void loadBackendAsync() {
        long generation = reloadCoordinator.tryBeginReload();
        if (generation < 0) {
            LOGGER.info("Ignoring duplicate reload request while a graph load is already in progress.");
            return;
        }

        if (activeBootstrapWorker != null && !activeBootstrapWorker.isDone()) {
            activeBootstrapWorker.cancel(true);
        }

        mainFrame.setLoadingState(true, "Connecting to MySQL and loading Chennai multimodal transport graph...");

        SwingWorker<BootstrapData, Void> worker = new SwingWorker<>() {
            @Override
            protected BootstrapData doInBackground() {
                if (isCancelled()) {
                    return null;
                }
                return loadBootstrapData();
            }

            @Override
            protected void done() {
                try {
                    if (isCancelled() || shuttingDown.get() || !reloadCoordinator.isCurrent(generation)) {
                        return;
                    }
                    BootstrapData data = get();
                    if (data == null) {
                        mainFrame.setLoadingState(false, "Graph load cancelled.");
                        return;
                    }
                    if (data.errorMessage() != null) {
                        mainFrame.setLoadingState(false, "Initialization warning: " + data.errorMessage());
                        mainFrame.updateRuntimeData(
                                null, null, ScheduleContext.empty(), data.sanitizedUrl(),
                                "DB: Disconnected", StatusIndicator.Level.ERROR,
                                "Graph: Unavailable", StatusIndicator.Level.WARNING);
                        JOptionPane.showMessageDialog(mainFrame,
                                "RouteMind could not connect to MySQL or load the transport graph:\n\n"
                                        + data.errorMessage()
                                        + "\n\nConfigure config/database.properties and import GTFS feeds, then click Reload in Settings.",
                                "Database Initialization Notice", JOptionPane.WARNING_MESSAGE);
                    } else {
                        String graphMsg = String.format("Graph: %,d stops / %,d edges",
                                data.graph().getNodeCount(), data.graph().getEdgeCount());
                        mainFrame.setLoadingState(false, "Ready (" + graphMsg + ")");
                        mainFrame.updateRuntimeData(
                                data.graph(), data.report(), data.scheduleContext(), data.sanitizedUrl(),
                                "DB: Connected", StatusIndicator.Level.READY,
                                graphMsg, StatusIndicator.Level.READY);
                    }
                } catch (CancellationException | InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    mainFrame.setLoadingState(false, "Background graph loading was interrupted.");
                } catch (Exception ex) {
                    String safeMsg = sanitizeErrorMessage(ex.getMessage());
                    LOGGER.error("Unexpected error completing Swing initialization: {}", safeMsg);
                    mainFrame.setLoadingState(false, "Initialization failed: " + safeMsg);
                } finally {
                    reloadCoordinator.finishReload(generation);
                }
            }
        };
        this.activeBootstrapWorker = worker;
        worker.execute();
    }

    public static BootstrapData loadBootstrapData() {
        String sanitizedUrl = null;
        try {
            DatabaseConfig config = DatabaseConfig.load();
            sanitizedUrl = sanitizeUrl(config.getUrl());
            DBConnection dbConnection = new DBConnection(config);

            if (!dbConnection.testConnection()) {
                return new BootstrapData(null, null, ScheduleContext.empty(), sanitizedUrl,
                        "MySQL server is unreachable at " + sanitizedUrl);
            }

            DatabaseInitializer initializer = new DatabaseInitializer(dbConnection);
            DatabaseInitializer.InitializationStatus initStatus = initializer.verifyRequiredTables();
            if (!initStatus.isSuccess()) {
                return new BootstrapData(null, null, ScheduleContext.empty(), sanitizedUrl,
                        initStatus.getMessage());
            }

            GraphRepository repo = new GraphRepository(dbConnection);
            GraphBuilder builder = new GraphBuilder(repo);
            builder.setValidationMode(GraphValidator.ValidationMode.LIGHTWEIGHT_PRODUCTION);
            GraphBuilder.BuildResult built = builder.buildFromDatabase();
            ScheduleContext scheduleContext = ScheduleContext.fromDatabase(dbConnection);

            return new BootstrapData(built.graph(), built.report(), scheduleContext, sanitizedUrl, null);
        } catch (Exception ex) {
            String safeMsg = sanitizeErrorMessage(ex.getMessage());
            LOGGER.warn("Backend bootstrap failed: {}", safeMsg);
            return new BootstrapData(null, null, ScheduleContext.empty(), sanitizedUrl, safeMsg);
        }
    }

    /**
     * Strips query parameters and potential password fragments from JDBC URLs or
     * error strings so sensitive credentials are never exposed in logs or UI dialogs.
     */
    public static String sanitizeErrorMessage(String raw) {
        if (raw == null || raw.isBlank()) {
            return "Unknown database or graph initialization error.";
        }
        return raw.replaceAll("(?i)(password|pwd)\\s*=\\s*[^&\\s;]+", "$1=***");
    }

    private static String sanitizeUrl(String url) {
        if (url == null) {
            return null;
        }
        int q = url.indexOf('?');
        return (q >= 0) ? url.substring(0, q) : url;
    }

    /**
     * Thread-safe coordinator preventing simultaneous overlapping reload requests
     * and identifying stale background worker completions.
     */
    public static final class ReloadCoordinator {
        private final AtomicBoolean inProgress = new AtomicBoolean(false);
        private final AtomicLong generation = new AtomicLong(0L);

        /**
         * Attempts to start a reload. Returns a positive generation token on success,
         * or {@code -1L} if another reload is already active.
         */
        public long tryBeginReload() {
            if (!inProgress.compareAndSet(false, true)) {
                return -1L;
            }
            return generation.incrementAndGet();
        }

        public boolean isCurrent(long gen) {
            return gen > 0 && gen == generation.get();
        }

        public boolean isInProgress() {
            return inProgress.get();
        }

        public void finishReload(long gen) {
            if (gen == generation.get()) {
                inProgress.set(false);
            }
        }
    }

    public record BootstrapData(
            TransportGraph graph,
            GraphBuildReport report,
            ScheduleContext scheduleContext,
            String sanitizedUrl,
            String errorMessage
    ) {
    }
}
