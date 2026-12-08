package com.routemind.gui;

import com.routemind.graph.GraphBuildReport;
import com.routemind.graph.GraphNode;
import com.routemind.graph.GraphValidator;
import com.routemind.graph.TransportGraph;
import com.routemind.gui.theme.ThemeManager;
import com.routemind.gui.theme.UIConstants;
import com.routemind.model.TransportMode;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTable;
import javax.swing.table.DefaultTableModel;
import java.awt.BorderLayout;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Displays live multimodal transport network statistics computed strictly from
 * the loaded {@link TransportGraph} and {@link GraphBuildReport}.
 */
public class NetworkStatisticsPanel extends JPanel {

    private final DefaultTableModel modeTableModel = new DefaultTableModel(
            new String[]{"Transport Mode", "Stops", "Distinct Routes", "Ride Edges"}, 0);
    private final DefaultTableModel summaryTableModel = new DefaultTableModel(
            new String[]{"Metric", "Value"}, 0);

    public NetworkStatisticsPanel() {
        setLayout(new BorderLayout(UIConstants.PADDING_MD, UIConstants.PADDING_MD));
        setBackground(UIConstants.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(UIConstants.PADDING_LG, UIConstants.PADDING_LG,
                UIConstants.PADDING_LG, UIConstants.PADDING_LG));

        JPanel modeCard = ThemeManager.createCardPanel();
        modeCard.setLayout(new BorderLayout(0, 8));
        JLabel modeHdr = new JLabel("Network Breakdown by Transport Mode");
        modeHdr.setFont(UIConstants.FONT_SECTION);
        modeCard.add(modeHdr, BorderLayout.NORTH);
        JTable modeTable = new JTable(modeTableModel);
        modeTable.setRowHeight(26);
        modeTable.setEnabled(false);
        modeCard.add(new JScrollPane(modeTable), BorderLayout.CENTER);

        JPanel summaryCard = ThemeManager.createCardPanel();
        summaryCard.setLayout(new BorderLayout(0, 8));
        JLabel sumHdr = new JLabel("Transfers & Graph Validation Summary");
        sumHdr.setFont(UIConstants.FONT_SECTION);
        summaryCard.add(sumHdr, BorderLayout.NORTH);
        JTable summaryTable = new JTable(summaryTableModel);
        summaryTable.setRowHeight(26);
        summaryTable.setEnabled(false);
        summaryCard.add(new JScrollPane(summaryTable), BorderLayout.CENTER);

        add(modeCard, BorderLayout.NORTH);
        add(summaryCard, BorderLayout.CENTER);
    }

    public void updateStatistics(TransportGraph graph, GraphBuildReport report) {
        modeTableModel.setRowCount(0);
        summaryTableModel.setRowCount(0);

        if (graph == null || graph.getNodeCount() == 0) {
            summaryTableModel.addRow(new Object[]{"Graph Status", "Empty / Not Loaded"});
            return;
        }

        Map<TransportMode, Integer> stopsByMode = new EnumMap<>(TransportMode.class);
        Map<TransportMode, Set<Long>> routesByMode = new EnumMap<>(TransportMode.class);
        Map<TransportMode, Long> rideEdgesByMode = new EnumMap<>(TransportMode.class);
        for (TransportMode m : TransportMode.values()) {
            stopsByMode.put(m, 0);
            routesByMode.put(m, new HashSet<>());
            rideEdgesByMode.put(m, 0L);
        }

        for (GraphNode n : graph.getAllNodes()) {
            if (n.getTransportMode() != null) {
                stopsByMode.merge(n.getTransportMode(), 1, Integer::sum);
            }
        }
        graph.forEachEdge(e -> {
            if (e.isRideEdge() && e.getTransportMode() != null) {
                rideEdgesByMode.merge(e.getTransportMode(), 1L, Long::sum);
                if (e.getRoutePk() != null) {
                    routesByMode.get(e.getTransportMode()).add(e.getRoutePk());
                }
            }
        });

        for (TransportMode m : TransportMode.values()) {
            modeTableModel.addRow(new Object[]{
                    UIConstants.labelForMode(m),
                    String.format("%,d", stopsByMode.get(m)),
                    String.format("%,d", routesByMode.get(m).size()),
                    String.format("%,d", rideEdgesByMode.get(m))
            });
        }

        if (report != null) {
            GraphValidator.ValidationReport vr = report.getValidationReport();
            summaryTableModel.addRow(new Object[]{"Total Ride Edges", String.format("%,d", report.getTotalRideEdges())});
            summaryTableModel.addRow(new Object[]{"Official GTFS Transfers", String.format("%,d", report.getTotalOfficialTransferEdges())});
            summaryTableModel.addRow(new Object[]{"Estimated Walking Connections", String.format("%,d", report.getTotalEstimatedWalkingEdges())});
            summaryTableModel.addRow(new Object[]{"Unverified Potential Connections", String.format("%,d", report.getTotalUnverifiedPotentialEdges())});
            summaryTableModel.addRow(new Object[]{"Weakly Connected Components", report.getDisconnectedComponents()});
            summaryTableModel.addRow(new Object[]{"Total Rejected Records", report.getTotalInvalidRecords()});
            summaryTableModel.addRow(new Object[]{"Graph Validation Status",
                    (vr != null && vr.isValid()) ? "VALID" : "ISSUES DETECTED"});
        }
    }
}
