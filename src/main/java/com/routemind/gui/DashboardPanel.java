package com.routemind.gui;

import com.routemind.graph.GraphBuildReport;
import com.routemind.graph.TransportGraph;
import com.routemind.gui.theme.ThemeManager;
import com.routemind.gui.theme.UIConstants;
import com.routemind.model.TransportMode;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.GridLayout;
import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Executive dashboard displaying real-time loaded counts for stops, routes,
 * trips, graph connections, available modes, and DB/graph status (zero hardcoded stats).
 */
public class DashboardPanel extends JPanel {

    private final JLabel stopsValue = createMetricLabel("—");
    private final JLabel routesValue = createMetricLabel("—");
    private final JLabel tripsValue = createMetricLabel("—");
    private final JLabel edgesValue = createMetricLabel("—");
    private final JLabel modesLabel = new JLabel("Available Modes: Not loaded");
    private final JLabel dbStatusLabel = new JLabel("Database Status: Pending initialization");
    private final JLabel graphStatusLabel = new JLabel("Graph Status: Not loaded");

    public DashboardPanel() {
        setLayout(new BorderLayout(UIConstants.PADDING_MD, UIConstants.PADDING_MD));
        setBackground(UIConstants.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(UIConstants.PADDING_LG, UIConstants.PADDING_LG,
                UIConstants.PADDING_LG, UIConstants.PADDING_LG));

        JPanel cardsGrid = new JPanel(new GridLayout(1, 4, UIConstants.PADDING_MD, UIConstants.PADDING_MD));
        cardsGrid.setOpaque(false);
        cardsGrid.add(buildMetricCard("Total Transport Stops", stopsValue));
        cardsGrid.add(buildMetricCard("Distinct Routes", routesValue));
        cardsGrid.add(buildMetricCard("Distinct Trips", tripsValue));
        cardsGrid.add(buildMetricCard("Total Graph Connections", edgesValue));

        JPanel statusCard = ThemeManager.createCardPanel();
        statusCard.setLayout(new BoxLayout(statusCard, BoxLayout.Y_AXIS));
        JLabel statusHdr = new JLabel("System Readiness");
        statusHdr.setFont(UIConstants.FONT_SECTION);
        statusHdr.setForeground(UIConstants.TEXT_PRIMARY);

        modesLabel.setFont(UIConstants.FONT_BODY);
        dbStatusLabel.setFont(UIConstants.FONT_BODY);
        graphStatusLabel.setFont(UIConstants.FONT_BODY);

        statusCard.add(statusHdr);
        statusCard.add(Box.createVerticalStrut(10));
        statusCard.add(dbStatusLabel);
        statusCard.add(Box.createVerticalStrut(6));
        statusCard.add(graphStatusLabel);
        statusCard.add(Box.createVerticalStrut(6));
        statusCard.add(modesLabel);

        add(cardsGrid, BorderLayout.NORTH);
        add(statusCard, BorderLayout.CENTER);
    }

    public void updateMetrics(TransportGraph graph, GraphBuildReport report,
                              String dbStatusText, String graphStatusText) {
        dbStatusLabel.setText("Database Status: " + dbStatusText);
        graphStatusLabel.setText("Graph Status: " + graphStatusText);

        if (graph == null || graph.getNodeCount() == 0) {
            stopsValue.setText("0");
            routesValue.setText("0");
            tripsValue.setText("0");
            edgesValue.setText("0");
            modesLabel.setText("Available Modes: None");
            return;
        }

        java.util.Set<Long> routeIds = new java.util.HashSet<>();
        java.util.Set<Long> tripIds = new java.util.HashSet<>();
        Set<TransportMode> modes = EnumSet.noneOf(TransportMode.class);

        graph.forEachEdge(edge -> {
            if (edge.getRoutePk() != null) {
                routeIds.add(edge.getRoutePk());
            }
            if (edge.getTripPk() != null) {
                tripIds.add(edge.getTripPk());
            }
            if (edge.getTransportMode() != null) {
                modes.add(edge.getTransportMode());
            }
        });

        stopsValue.setText(String.format("%,d", graph.getNodeCount()));
        routesValue.setText(String.format("%,d", routeIds.size()));
        tripsValue.setText(String.format("%,d", tripIds.size()));
        edgesValue.setText(String.format("%,d", graph.getEdgeCount()));

        String modeList = modes.isEmpty()
                ? "None"
                : modes.stream().map(UIConstants::labelForMode).collect(Collectors.joining(", "));
        modesLabel.setText("Available Modes: " + modeList);
    }

    private static JPanel buildMetricCard(String title, JLabel valueLabel) {
        JPanel card = ThemeManager.createCardPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        JLabel titleLbl = new JLabel(title);
        titleLbl.setFont(UIConstants.FONT_SMALL);
        titleLbl.setForeground(UIConstants.TEXT_SECONDARY);
        card.add(titleLbl);
        card.add(Box.createVerticalStrut(8));
        card.add(valueLabel);
        return card;
    }

    private static JLabel createMetricLabel(String text) {
        JLabel lbl = new JLabel(text);
        lbl.setFont(UIConstants.FONT_METRIC);
        lbl.setForeground(UIConstants.ACCENT_PRIMARY);
        return lbl;
    }
}
