package com.routemind.visualization;

import com.routemind.gui.theme.UIConstants;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;

/**
 * Accessible visual legend explaining transport mode colors, ride vs. dashed
 * transfer strokes, verification tiers, and highlighted journey overlays.
 */
public class GraphLegend extends JPanel {

    public GraphLegend() {
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(UIConstants.BG_SURFACE);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIConstants.BORDER_LIGHT, 1, true),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)
        ));

        JLabel title = new JLabel("Network Legend");
        title.setFont(UIConstants.FONT_SUBTITLE);
        title.setForeground(UIConstants.TEXT_PRIMARY);
        add(title);
        add(Box.createVerticalStrut(6));

        addItem("MTC Bus (Solid)", UIConstants.MODE_BUS, false);
        addItem("Chennai Metro (Solid)", UIConstants.MODE_METRO, false);
        addItem("Suburban Rail (Solid)", UIConstants.MODE_SUBURBAN, false);
        addItem("MRTS (Solid)", UIConstants.MODE_MRTS, false);
        addItem("Official GTFS Transfer (Dashed)", UIConstants.TRANSFER_OFFICIAL, true);
        addItem("Estimated Walking (Dashed)", UIConstants.TRANSFER_ESTIMATED, true);
        addItem("Unverified Potential (Dashed)", UIConstants.TRANSFER_UNVERIFIED, true);
        addItem("Selected Journey Highlight", UIConstants.ROUTE_HIGHLIGHT, false);
    }

    private void addItem(String label, Color color, boolean dashed) {
        JPanel row = new JPanel(new FlowLayout(FlowLayout.LEFT, 6, 2));
        row.setOpaque(false);

        JPanel swatch = new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                g.setColor(color);
                if (dashed) {
                    g.fillRect(0, 5, 7, 3);
                    g.fillRect(10, 5, 7, 3);
                } else {
                    g.fillRect(0, 4, 18, 4);
                }
            }
        };
        swatch.setOpaque(false);
        swatch.setPreferredSize(new Dimension(20, 12));

        JLabel text = new JLabel(label);
        text.setFont(UIConstants.FONT_SMALL);
        text.setForeground(UIConstants.TEXT_SECONDARY);

        row.add(swatch);
        row.add(text);
        add(row);
    }
}
