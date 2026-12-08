package com.routemind.gui.components;

import com.routemind.gui.theme.UIConstants;
import com.routemind.planner.JourneyOption;
import com.routemind.planner.JourneySummary;
import com.routemind.utils.GtfsTimeUtils;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.stream.Collectors;

/**
 * Clickable rounded card summarizing a single {@link JourneyOption} alternative.
 */
public class JourneyCard extends JPanel {

    private final JourneyOption option;
    private boolean selected;

    public JourneyCard(JourneyOption option, Runnable onClick) {
        this.option = option;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(UIConstants.BG_SURFACE);
        setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        setMaximumSize(new Dimension(Integer.MAX_VALUE, 118));
        applyBorder(false);

        JourneySummary sum = option.getSummary();
        JLabel rankLabel = new JLabel(option.getOptionLabel());
        rankLabel.setFont(UIConstants.FONT_SUBTITLE);
        rankLabel.setForeground(UIConstants.ACCENT_PRIMARY);

        String timesText = GtfsTimeUtils.fromSeconds(sum.getDepartureSeconds())
                + "  \u2192  " + GtfsTimeUtils.fromSeconds(sum.getArrivalSeconds())
                + "   (" + (sum.getTotalJourneySeconds() / 60) + " min)";
        JLabel timesLabel = new JLabel(timesText);
        timesLabel.setFont(UIConstants.FONT_SECTION);
        timesLabel.setForeground(UIConstants.TEXT_PRIMARY);

        String metricsText = "Transfers: " + sum.getTotalTransfers()
                + "  |  Walk: " + (sum.getTotalWalkingSeconds() / 60) + " min"
                + "  |  Wait: " + (sum.getTotalWaitingSeconds() / 60) + " min";
        JLabel metricsLabel = new JLabel(metricsText);
        metricsLabel.setFont(UIConstants.FONT_SMALL);
        metricsLabel.setForeground(UIConstants.TEXT_SECONDARY);

        String modesText = sum.getTransportModesUsed().isEmpty()
                ? "Walk / Same Stop"
                : sum.getTransportModesUsed().stream()
                .map(UIConstants::labelForMode)
                .collect(Collectors.joining(" + "));
        JLabel modesLabel = new JLabel("Modes: " + modesText);
        modesLabel.setFont(UIConstants.FONT_SMALL);
        modesLabel.setForeground(UIConstants.TEXT_MUTED);

        add(rankLabel);
        add(Box.createVerticalStrut(4));
        add(timesLabel);
        add(Box.createVerticalStrut(4));
        add(metricsLabel);
        add(Box.createVerticalStrut(2));
        add(modesLabel);

        addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (onClick != null) {
                    onClick.run();
                }
            }
        });
    }

    public JourneyOption getOption() {
        return option;
    }

    public void setSelected(boolean selected) {
        this.selected = selected;
        applyBorder(selected);
        repaint();
    }

    public boolean isSelected() {
        return selected;
    }

    private void applyBorder(boolean isSelected) {
        setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(
                        isSelected ? UIConstants.ACCENT_PRIMARY : UIConstants.BORDER_LIGHT,
                        isSelected ? 2 : 1, true),
                BorderFactory.createEmptyBorder(10, 12, 10, 12)
        ));
    }
}
