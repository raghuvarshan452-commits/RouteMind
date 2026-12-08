package com.routemind.gui.components;

import com.routemind.gui.theme.UIConstants;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;
import java.awt.FlowLayout;

/**
 * Top application header displaying the active view title and live DB/graph indicators.
 */
public class HeaderPanel extends JPanel {

    private final JLabel titleLabel = new JLabel("Dashboard");
    private final StatusIndicator dbStatus = new StatusIndicator("DB: Checking...", StatusIndicator.Level.LOADING);
    private final StatusIndicator graphStatus = new StatusIndicator("Graph: Not Loaded", StatusIndicator.Level.LOADING);

    public HeaderPanel() {
        setLayout(new BorderLayout());
        setBackground(UIConstants.BG_SURFACE);
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 0, 1, 0, UIConstants.BORDER_LIGHT),
                BorderFactory.createEmptyBorder(12, 20, 12, 20)
        ));

        titleLabel.setFont(UIConstants.FONT_TITLE);
        titleLabel.setForeground(UIConstants.TEXT_PRIMARY);
        add(titleLabel, BorderLayout.WEST);

        JPanel statusBar = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        statusBar.setOpaque(false);
        statusBar.add(dbStatus);
        statusBar.add(graphStatus);
        add(statusBar, BorderLayout.EAST);
    }

    public void setTitle(String title) {
        titleLabel.setText(title);
    }

    public void setDatabaseStatus(String text, StatusIndicator.Level level) {
        dbStatus.setStatus(text, level);
    }

    public void setGraphStatus(String text, StatusIndicator.Level level) {
        graphStatus.setStatus(text, level);
    }
}
