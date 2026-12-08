package com.routemind.gui;

import com.routemind.algorithm.ScheduleContext;
import com.routemind.graph.GraphBuildReport;
import com.routemind.graph.TransportGraph;
import com.routemind.gui.components.HeaderPanel;
import com.routemind.gui.components.Sidebar;
import com.routemind.gui.components.StatusIndicator;
import com.routemind.gui.theme.UIConstants;
import com.routemind.planner.service.JourneyPlanningService;
import com.routemind.visualization.TransportGraphPanel;

import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

/**
 * Primary RouteMind desktop window integrating the dark-navy {@link Sidebar},
 * {@link HeaderPanel}, and {@link CardLayout} views for Dashboard, Journey Planner,
 * Java2D Network Visualization, Network Statistics, and Settings.
 */
public class MainFrame extends JFrame {

    private final HeaderPanel headerPanel = new HeaderPanel();
    private final CardLayout cardLayout = new CardLayout();
    private final JPanel contentPanel = new JPanel(cardLayout);

    private final DashboardPanel dashboardPanel = new DashboardPanel();
    private final JourneyPlannerPanel plannerPanel = new JourneyPlannerPanel();
    private final TransportGraphPanel graphPanel = new TransportGraphPanel();
    private final NetworkStatisticsPanel statisticsPanel = new NetworkStatisticsPanel();
    private final SettingsPanel settingsPanel;
    private final Sidebar sidebar;

    private final JProgressBar loadingBar = new JProgressBar();
    private final JLabel footerMessage = new JLabel("Initializing RouteMind...");

    public MainFrame(Runnable onReloadGraph) {
        this(onReloadGraph, null);
    }

    public MainFrame(Runnable onReloadGraph, Runnable onShutdown) {
        super("RouteMind \u2014 Chennai Multimodal Public Transport Journey Planner");
        this.settingsPanel = new SettingsPanel(onReloadGraph);
        this.sidebar = new Sidebar(this::navigateTo);

        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                shutdown();
                if (onShutdown != null) {
                    onShutdown.run();
                }
            }
        });
        setMinimumSize(new Dimension(1120, 720));
        setSize(1280, 820);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout());

        contentPanel.setBackground(UIConstants.BG_APP);
        contentPanel.add(dashboardPanel, Sidebar.NAV_DASHBOARD);
        contentPanel.add(plannerPanel, Sidebar.NAV_PLANNER);
        contentPanel.add(graphPanel, Sidebar.NAV_VISUALIZATION);
        contentPanel.add(statisticsPanel, Sidebar.NAV_STATISTICS);
        contentPanel.add(settingsPanel, Sidebar.NAV_SETTINGS);

        // Wire Journey Planner <-> Network Visualization bidirectional integration
        plannerPanel.setHighlightCallbacks(
                option -> graphPanel.highlightJourney(option),
                graphPanel::clearRouteHighlight
        );
        graphPanel.setStopActionListeners(
                node -> {
                    plannerPanel.setSourceStop(node);
                    navigateTo(Sidebar.NAV_PLANNER);
                },
                node -> {
                    plannerPanel.setDestinationStop(node);
                    navigateTo(Sidebar.NAV_PLANNER);
                }
        );

        JPanel rightContainer = new JPanel(new BorderLayout());
        rightContainer.add(headerPanel, BorderLayout.NORTH);
        rightContainer.add(contentPanel, BorderLayout.CENTER);
        rightContainer.add(buildFooter(), BorderLayout.SOUTH);

        add(sidebar, BorderLayout.WEST);
        add(rightContainer, BorderLayout.CENTER);

        navigateTo(Sidebar.NAV_DASHBOARD);
    }

    public void navigateTo(String viewKey) {
        sidebar.setActiveKey(viewKey);
        cardLayout.show(contentPanel, viewKey);
        String title = switch (viewKey) {
            case Sidebar.NAV_PLANNER -> "Multimodal Journey Planner";
            case Sidebar.NAV_VISUALIZATION -> "Transport Network Visualization";
            case Sidebar.NAV_STATISTICS -> "Network Statistics";
            case Sidebar.NAV_SETTINGS -> "Settings";
            default -> "Dashboard";
        };
        headerPanel.setTitle(title);
    }

    public void setLoadingState(boolean loading, String message) {
        loadingBar.setVisible(loading);
        loadingBar.setIndeterminate(loading);
        footerMessage.setText(message);
    }

    public void updateRuntimeData(TransportGraph graph, GraphBuildReport report,
                                  ScheduleContext scheduleContext, String sanitizedDbUrl,
                                  String dbStatusText, StatusIndicator.Level dbLevel,
                                  String graphStatusText, StatusIndicator.Level graphLevel) {
        headerPanel.setDatabaseStatus(dbStatusText, dbLevel);
        headerPanel.setGraphStatus(graphStatusText, graphLevel);
        settingsPanel.setDatabaseUrlSummary(sanitizedDbUrl);
        dashboardPanel.updateMetrics(graph, report, dbStatusText, graphStatusText);
        statisticsPanel.updateStatistics(graph, report);

        if (graph != null && graph.getNodeCount() > 0) {
            JourneyPlanningService planningService = new JourneyPlanningService(graph, scheduleContext);
            plannerPanel.setPlanningService(planningService);
            plannerPanel.setAvailableStops(graph.getAllNodes());
            graphPanel.setTransportGraph(graph);
        } else {
            plannerPanel.setPlanningService(null);
            plannerPanel.setAvailableStops(java.util.List.of());
            graphPanel.setTransportGraph(null);
        }
    }

    public JourneyPlannerPanel getPlannerPanel() {
        return plannerPanel;
    }

    public TransportGraphPanel getGraphPanel() {
        return graphPanel;
    }

    /**
     * Cancels all pending background UI tasks (search and graph layout workers)
     * so the desktop application shuts down cleanly without orphaned threads.
     */
    public void shutdown() {
        plannerPanel.cancelPendingTasks();
        graphPanel.cancelPendingTasks();
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout(10, 0));
        footer.setBackground(UIConstants.BG_SURFACE);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UIConstants.BORDER_LIGHT),
                BorderFactory.createEmptyBorder(6, 16, 6, 16)
        ));
        footerMessage.setFont(UIConstants.FONT_SMALL);
        footerMessage.setForeground(UIConstants.TEXT_SECONDARY);
        loadingBar.setPreferredSize(new Dimension(180, 14));
        loadingBar.setVisible(false);

        footer.add(footerMessage, BorderLayout.WEST);
        footer.add(loadingBar, BorderLayout.EAST);
        return footer;
    }
}
