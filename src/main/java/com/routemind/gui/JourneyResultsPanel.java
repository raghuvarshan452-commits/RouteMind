package com.routemind.gui;

import com.routemind.gui.components.JourneyCard;
import com.routemind.gui.theme.UIConstants;
import com.routemind.planner.JourneyOption;
import com.routemind.planner.JourneyResponse;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Displays planned {@link JourneyOption} alternatives as selectable {@link JourneyCard}s.
 */
public class JourneyResultsPanel extends JPanel {

    private final JPanel listContainer = new JPanel();
    private final JLabel statusLabel = new JLabel("Search for a journey to view alternatives.");
    private final List<JourneyCard> cards = new ArrayList<>();
    private Consumer<JourneyOption> onSelectOption;

    public JourneyResultsPanel() {
        setLayout(new BorderLayout(0, 8));
        setOpaque(false);

        statusLabel.setFont(UIConstants.FONT_SMALL);
        statusLabel.setForeground(UIConstants.TEXT_SECONDARY);
        add(statusLabel, BorderLayout.NORTH);

        listContainer.setLayout(new BoxLayout(listContainer, BoxLayout.Y_AXIS));
        listContainer.setBackground(UIConstants.BG_APP);

        JScrollPane scroll = new JScrollPane(listContainer);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(UIConstants.BG_APP);
        add(scroll, BorderLayout.CENTER);
    }

    public void setOnSelectOption(Consumer<JourneyOption> onSelectOption) {
        this.onSelectOption = onSelectOption;
    }

    public void displayResponse(JourneyResponse response) {
        listContainer.removeAll();
        cards.clear();

        if (response == null) {
            statusLabel.setText("No journey response available.");
            revalidate();
            repaint();
            return;
        }

        statusLabel.setText(response.getStatusMessage() + " (" + response.getPlanningDurationMs() + " ms)");
        if (!response.isFound() || response.getOptions().isEmpty()) {
            JLabel empty = new JLabel("No valid multimodal journey matched the selected constraints.");
            empty.setFont(UIConstants.FONT_BODY);
            empty.setForeground(UIConstants.TEXT_MUTED);
            listContainer.add(empty);
            revalidate();
            repaint();
            return;
        }

        for (JourneyOption option : response.getOptions()) {
            JourneyCard card = new JourneyCard(option, () -> selectCard(option));
            cards.add(card);
            listContainer.add(card);
            listContainer.add(Box.createVerticalStrut(8));
        }

        selectCard(response.getOptions().get(0));
        revalidate();
        repaint();
    }

    public void clearResults() {
        listContainer.removeAll();
        cards.clear();
        statusLabel.setText("Search for a journey to view alternatives.");
        revalidate();
        repaint();
    }

    public int getDisplayedCardCount() {
        return cards.size();
    }

    private void selectCard(JourneyOption chosen) {
        for (JourneyCard c : cards) {
            c.setSelected(c.getOption() == chosen);
        }
        if (onSelectOption != null) {
            onSelectOption.accept(chosen);
        }
    }
}
