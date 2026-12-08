package com.routemind.gui;

import com.routemind.gui.theme.ThemeManager;
import com.routemind.gui.theme.UIConstants;
import com.routemind.planner.JourneyLeg;
import com.routemind.planner.JourneyOption;
import com.routemind.planner.JourneySummary;
import com.routemind.utils.GtfsTimeUtils;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.awt.FlowLayout;

/**
 * Displays a selected {@link JourneyOption} as an ordered vertical timeline
 * clearly distinguishing vehicle legs, official transfers, estimated walking,
 * unverified connections, and frequency-based estimates.
 */
public class JourneyDetailsPanel extends JPanel {

    private final JPanel timelineContainer = new JPanel();
    private final JLabel headerLabel = new JLabel("Journey Timeline");
    private final JButton highlightBtn = ThemeManager.createPrimaryButton("Highlight on Graph");
    private final JButton clearHlBtn = ThemeManager.createSecondaryButton("Clear Highlight");

    private JourneyOption currentOption;
    private Runnable onHighlightRequested;
    private Runnable onClearHighlightRequested;

    public JourneyDetailsPanel() {
        setLayout(new BorderLayout(0, 8));
        setBackground(UIConstants.BG_SURFACE);
        setBorder(ThemeManager.createCardBorder());

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        headerLabel.setFont(UIConstants.FONT_SECTION);
        headerLabel.setForeground(UIConstants.TEXT_PRIMARY);
        top.add(headerLabel, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 6, 0));
        actions.setOpaque(false);
        highlightBtn.setEnabled(false);
        clearHlBtn.setEnabled(false);
        highlightBtn.addActionListener(e -> {
            if (currentOption != null && onHighlightRequested != null) {
                onHighlightRequested.run();
            }
        });
        clearHlBtn.addActionListener(e -> {
            if (onClearHighlightRequested != null) {
                onClearHighlightRequested.run();
            }
        });
        actions.add(highlightBtn);
        actions.add(clearHlBtn);
        top.add(actions, BorderLayout.EAST);

        timelineContainer.setLayout(new BoxLayout(timelineContainer, BoxLayout.Y_AXIS));
        timelineContainer.setBackground(UIConstants.BG_SURFACE);

        JScrollPane scroll = new JScrollPane(timelineContainer);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(UIConstants.BG_SURFACE);

        add(top, BorderLayout.NORTH);
        add(scroll, BorderLayout.CENTER);
        showEmpty();
    }

    public void setHighlightActions(Runnable onHighlight, Runnable onClear) {
        this.onHighlightRequested = onHighlight;
        this.onClearHighlightRequested = onClear;
    }

    public void displayOption(JourneyOption option) {
        this.currentOption = option;
        timelineContainer.removeAll();

        if (option == null) {
            showEmpty();
            return;
        }

        highlightBtn.setEnabled(true);
        clearHlBtn.setEnabled(true);
        JourneySummary sum = option.getSummary();
        headerLabel.setText("Journey Timeline — " + option.getOptionLabel());

        JLabel summaryLbl = new JLabel(String.format(
                "<html><b>Total:</b> %d min &nbsp;|&nbsp; <b>Ride:</b> %d min &nbsp;|&nbsp; "
                        + "<b>Wait:</b> %d min &nbsp;|&nbsp; <b>Walk:</b> %d min &nbsp;|&nbsp; "
                        + "<b>Transfers:</b> %d<br/><i>%s</i></html>",
                sum.getTotalJourneySeconds() / 60, sum.getTotalTravelSeconds() / 60,
                sum.getTotalWaitingSeconds() / 60, sum.getTotalWalkingSeconds() / 60,
                sum.getTotalTransfers(), sum.getFareStatusNote()));
        summaryLbl.setFont(UIConstants.FONT_SMALL);
        summaryLbl.setForeground(UIConstants.TEXT_SECONDARY);
        timelineContainer.add(summaryLbl);
        timelineContainer.add(Box.createVerticalStrut(12));

        if (option.getLegs().isEmpty()) {
            timelineContainer.add(new JLabel("Origin and destination are the same stop."));
        } else {
            for (JourneyLeg leg : option.getLegs()) {
                timelineContainer.add(buildLegBlock(leg));
                timelineContainer.add(Box.createVerticalStrut(8));
            }
        }

        revalidate();
        repaint();
    }

    public void showEmpty() {
        this.currentOption = null;
        highlightBtn.setEnabled(false);
        clearHlBtn.setEnabled(false);
        headerLabel.setText("Journey Timeline");
        timelineContainer.removeAll();
        JLabel empty = new JLabel("Select a journey alternative to inspect step-by-step timeline details.");
        empty.setFont(UIConstants.FONT_BODY);
        empty.setForeground(UIConstants.TEXT_MUTED);
        timelineContainer.add(empty);
        revalidate();
        repaint();
    }

    private JPanel buildLegBlock(JourneyLeg leg) {
        JPanel block = new JPanel();
        block.setLayout(new BoxLayout(block, BoxLayout.Y_AXIS));
        block.setBackground(UIConstants.BG_SUBTLE);
        block.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 4, 0, 0,
                        UIConstants.colorForEdge(leg.getEdgeType(), leg.getTransportMode())),
                BorderFactory.createEmptyBorder(8, 12, 8, 12)
        ));

        String depStr = GtfsTimeUtils.fromSeconds(leg.getDepartureSeconds());
        String arrStr = GtfsTimeUtils.fromSeconds(leg.getArrivalSeconds());

        if (leg.isVehicleLeg()) {
            String boardLine = depStr + " \u2014 Board " + UIConstants.labelForMode(leg.getTransportMode())
                    + " (Route " + leg.getRouteShortName() + ") at " + leg.getBoardingStopName();
            String alightLine = arrStr + " \u2014 Alight at " + leg.getAlightingStopName()
                    + " (" + leg.getStopCount() + " stop(s), " + (leg.getTravelDurationSeconds() / 60) + " min ride, "
                    + (leg.getWaitingSeconds() / 60) + " min wait)";

            JLabel l1 = new JLabel(boardLine);
            l1.setFont(UIConstants.FONT_SUBTITLE);
            l1.setForeground(UIConstants.TEXT_PRIMARY);
            JLabel l2 = new JLabel(alightLine);
            l2.setFont(UIConstants.FONT_SMALL);
            l2.setForeground(UIConstants.TEXT_SECONDARY);
            block.add(l1);
            block.add(Box.createVerticalStrut(3));
            block.add(l2);

            if (leg.isFrequencyBased()) {
                JLabel freqNote = new JLabel("Note: Frequency-based headway estimate (not an exact timetable departure).");
                freqNote.setFont(UIConstants.FONT_SMALL);
                freqNote.setForeground(UIConstants.STATUS_WARNING);
                block.add(Box.createVerticalStrut(2));
                block.add(freqNote);
            }
        } else {
            String trfLine = depStr + " \u2192 " + arrStr + " \u2014 " + leg.getTransferDetails();
            String subLine = leg.getBoardingStopName() + " \u2192 " + leg.getAlightingStopName()
                    + "  [" + leg.getVerificationLevel() + "]";
            JLabel l1 = new JLabel(trfLine);
            l1.setFont(UIConstants.FONT_SUBTITLE);
            l1.setForeground(UIConstants.colorForEdge(leg.getEdgeType(), null));
            JLabel l2 = new JLabel(subLine);
            l2.setFont(UIConstants.FONT_SMALL);
            l2.setForeground(UIConstants.TEXT_SECONDARY);
            block.add(l1);
            block.add(Box.createVerticalStrut(3));
            block.add(l2);
        }
        return block;
    }
}
