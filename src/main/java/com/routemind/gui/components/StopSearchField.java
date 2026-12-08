package com.routemind.gui.components;

import com.routemind.graph.GraphNode;
import com.routemind.gui.theme.UIConstants;

import javax.swing.DefaultComboBoxModel;
import javax.swing.JComboBox;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import java.awt.BorderLayout;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Searchable stop selector with live filtering over {@link GraphNode} names and
 * GTFS stop IDs. Supports programmatic selection from the Graph Visualization panel.
 */
public class StopSearchField extends JPanel {

    private static final int MAX_SUGGESTIONS = 50;

    private final JTextField searchField = new JTextField();
    private final JComboBox<StopItem> dropdown = new JComboBox<>();
    private List<GraphNode> allStops = List.of();
    private boolean updating = false;

    public StopSearchField(String placeholderTooltip) {
        setLayout(new BorderLayout(0, 4));
        setOpaque(false);

        searchField.setToolTipText(placeholderTooltip);
        searchField.setFont(UIConstants.FONT_BODY);
        dropdown.setFont(UIConstants.FONT_SMALL);

        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override
            public void insertUpdate(DocumentEvent e) {
                filterStops();
            }

            @Override
            public void removeUpdate(DocumentEvent e) {
                filterStops();
            }

            @Override
            public void changedUpdate(DocumentEvent e) {
                filterStops();
            }
        });

        add(searchField, BorderLayout.NORTH);
        add(dropdown, BorderLayout.CENTER);
    }

    public void setAvailableStops(Collection<GraphNode> stops) {
        if (stops == null) {
            this.allStops = List.of();
        } else {
            List<GraphNode> sorted = new ArrayList<>(stops);
            sorted.sort(Comparator.comparing(GraphNode::getStopName, String.CASE_INSENSITIVE_ORDER));
            this.allStops = sorted;
        }
        filterStops();
    }

    public void setSelectedStop(GraphNode node) {
        updating = true;
        try {
            if (node == null) {
                searchField.setText("");
                dropdown.setSelectedIndex(-1);
            } else {
                searchField.setText(node.getStopName());
                DefaultComboBoxModel<StopItem> model = new DefaultComboBoxModel<>();
                StopItem target = new StopItem(node);
                model.addElement(target);
                dropdown.setModel(model);
                dropdown.setSelectedItem(target);
            }
        } finally {
            updating = false;
        }
    }

    public GraphNode getSelectedStop() {
        Object sel = dropdown.getSelectedItem();
        return (sel instanceof StopItem item) ? item.node : null;
    }

    public void clear() {
        setSelectedStop(null);
        filterStops();
    }

    private void filterStops() {
        if (updating) {
            return;
        }
        String query = searchField.getText().trim().toLowerCase(Locale.ROOT);
        DefaultComboBoxModel<StopItem> model = new DefaultComboBoxModel<>();
        int count = 0;
        for (GraphNode node : allStops) {
            if (query.isEmpty()
                    || node.getStopName().toLowerCase(Locale.ROOT).contains(query)
                    || node.getGtfsStopId().toLowerCase(Locale.ROOT).contains(query)) {
                model.addElement(new StopItem(node));
                count++;
                if (count >= MAX_SUGGESTIONS) {
                    break;
                }
            }
        }
        dropdown.setModel(model);
        if (model.getSize() > 0) {
            dropdown.setSelectedIndex(0);
        }
    }

    private static final class StopItem {
        final GraphNode node;

        StopItem(GraphNode node) {
            this.node = node;
        }

        @Override
        public String toString() {
            return node.getStopName() + " [" + UIConstants.labelForMode(node.getTransportMode())
                    + " #" + node.getStopPk() + "]";
        }
    }
}
