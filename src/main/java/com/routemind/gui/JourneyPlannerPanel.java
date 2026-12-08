package com.routemind.gui;

import com.routemind.graph.GraphNode;
import com.routemind.gui.components.StopSearchField;
import com.routemind.gui.components.TransportModeSelector;
import com.routemind.gui.theme.ThemeManager;
import com.routemind.gui.theme.UIConstants;
import com.routemind.model.TransportMode;
import com.routemind.planner.JourneyOption;
import com.routemind.planner.JourneyRanking;
import com.routemind.planner.JourneyRequest;
import com.routemind.planner.JourneyResponse;
import com.routemind.planner.service.JourneyPlanningService;
import com.routemind.utils.GtfsTimeUtils;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JSpinner;
import javax.swing.JSplitPane;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.Collection;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.function.Consumer;

/**
 * Multimodal Journey Planner form and results workspace.
 *
 * <p>Validates user inputs, builds a {@link JourneyRequest}, invokes
 * {@link JourneyPlanningService} asynchronously on a {@link SwingWorker},
 * displays {@link JourneyResultsPanel} cards and {@link JourneyDetailsPanel}
 * timelines, and triggers route highlighting in {@link com.routemind.visualization.TransportGraphPanel}.</p>
 */
public class JourneyPlannerPanel extends JPanel {

    private final StopSearchField sourceField = new StopSearchField("Search source stop by name or GTFS ID");
    private final StopSearchField destField = new StopSearchField("Search destination stop by name or GTFS ID");
    private final JTextField dateField = new JTextField(LocalDate.now().toString(), 11);
    private final JTextField timeField = new JTextField("08:30:00", 9);
    private final TransportModeSelector modeSelector = new TransportModeSelector();
    private final JSpinner maxTransfersSpinner = new JSpinner(new SpinnerNumberModel(3, 0, 8, 1));
    private final JSpinner maxWalkSpinner = new JSpinner(new SpinnerNumberModel(800, 0, 5000, 100));
    private final JCheckBox allowEstWalkCb = new JCheckBox("Allow Estimated Walking", true);
    private final JCheckBox allowUnverifiedCb = new JCheckBox("Allow Unverified Connections", false);
    private final JComboBox<JourneyRanking> rankingBox = new JComboBox<>(JourneyRanking.values());
    private final JButton searchBtn = ThemeManager.createPrimaryButton("Search Journeys");
    private final JButton clearBtn = ThemeManager.createSecondaryButton("Clear");
    private final JLabel searchStatusLabel = new JLabel("Ready");

    private final JourneyResultsPanel resultsPanel = new JourneyResultsPanel();
    private final JourneyDetailsPanel detailsPanel = new JourneyDetailsPanel();

    private JourneyPlanningService planningService;
    private JourneyOption selectedOption;
    private Consumer<JourneyOption> onHighlightJourney;
    private Runnable onClearHighlight;
    private SwingWorker<JourneyResponse, Void> activeSearchWorker;

    public JourneyPlannerPanel() {
        setLayout(new BorderLayout(UIConstants.PADDING_MD, UIConstants.PADDING_MD));
        setBackground(UIConstants.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(UIConstants.PADDING_MD, UIConstants.PADDING_MD,
                UIConstants.PADDING_MD, UIConstants.PADDING_MD));

        add(buildSearchForm(), BorderLayout.NORTH);

        JSplitPane split = new JSplitPane(JSplitPane.HORIZONTAL_SPLIT, resultsPanel, detailsPanel);
        split.setDividerLocation(360);
        split.setBorder(BorderFactory.createEmptyBorder());
        add(split, BorderLayout.CENTER);

        resultsPanel.setOnSelectOption(opt -> {
            selectedOption = opt;
            detailsPanel.displayOption(opt);
            if (opt != null && onHighlightJourney != null) {
                onHighlightJourney.accept(opt);
            }
        });

        detailsPanel.setHighlightActions(
                () -> {
                    if (selectedOption != null && onHighlightJourney != null) {
                        onHighlightJourney.accept(selectedOption);
                    }
                },
                () -> {
                    if (onClearHighlight != null) {
                        onClearHighlight.run();
                    }
                }
        );

        searchBtn.addActionListener(e -> executeSearchAsync());
        clearBtn.addActionListener(e -> clearForm());
    }

    public void setPlanningService(JourneyPlanningService planningService) {
        this.planningService = planningService;
    }

    public void setAvailableStops(Collection<GraphNode> stops) {
        sourceField.setAvailableStops(stops);
        destField.setAvailableStops(stops);
    }

    public void setSourceStop(GraphNode node) {
        sourceField.setSelectedStop(node);
    }

    public void setDestinationStop(GraphNode node) {
        destField.setSelectedStop(node);
    }

    public void setHighlightCallbacks(Consumer<JourneyOption> onHighlight, Runnable onClear) {
        this.onHighlightJourney = onHighlight;
        this.onClearHighlight = onClear;
    }

    /**
     * Validates current form fields and constructs a {@link JourneyRequest}
     * (package-visible/public for headless unit testing).
     */
    public JourneyRequest buildRequestFromForm() {
        GraphNode src = sourceField.getSelectedStop();
        GraphNode dst = destField.getSelectedStop();
        if (src == null) {
            throw new IllegalArgumentException("Please select a valid source stop.");
        }
        if (dst == null) {
            throw new IllegalArgumentException("Please select a valid destination stop.");
        }

        LocalDate travelDate;
        try {
            travelDate = LocalDate.parse(dateField.getText().trim());
        } catch (DateTimeParseException ex) {
            throw new IllegalArgumentException("Invalid travel date format (expected YYYY-MM-DD).");
        }

        long depSecs;
        try {
            depSecs = GtfsTimeUtils.toSeconds(timeField.getText().trim());
        } catch (IllegalArgumentException ex) {
            throw new IllegalArgumentException("Invalid departure time format (expected HH:MM:SS).");
        }

        Set<TransportMode> modes = modeSelector.getSelectedModes();
        if (modes.isEmpty()) {
            throw new IllegalArgumentException("Select at least one transport mode.");
        }

        int maxTransfers = ((Number) maxTransfersSpinner.getValue()).intValue();
        double maxWalk = ((Number) maxWalkSpinner.getValue()).doubleValue();
        JourneyRanking ranking = (JourneyRanking) rankingBox.getSelectedItem();

        return JourneyRequest.builder(src.getStopPk(), dst.getStopPk(), travelDate, depSecs)
                .allowedModes(modes)
                .maxTransfers(maxTransfers)
                .maxWalkingDistanceMeters(maxWalk)
                .estimatedWalkingEnabled(allowEstWalkCb.isSelected())
                .unverifiedConnectionsEnabled(allowUnverifiedCb.isSelected())
                .ranking(ranking != null ? ranking : JourneyRanking.FASTEST)
                .requestedAlternatives(3)
                .build();
    }

    public void setFormDateAndTime(String dateIso, String timeGtfs) {
        dateField.setText(dateIso);
        timeField.setText(timeGtfs);
    }

    public void setSelectedModes(Set<TransportMode> modes) {
        modeSelector.setSelectedModes(modes);
    }

    private void executeSearchAsync() {
        if (planningService == null) {
            JOptionPane.showMessageDialog(this,
                    "Journey planning service is not initialized yet. Verify database connectivity.",
                    "Service Unavailable", JOptionPane.WARNING_MESSAGE);
            return;
        }

        JourneyRequest request;
        try {
            request = buildRequestFromForm();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Invalid Input", JOptionPane.ERROR_MESSAGE);
            return;
        }

        if (activeSearchWorker != null && !activeSearchWorker.isDone()) {
            activeSearchWorker.cancel(true);
        }

        searchBtn.setEnabled(false);
        searchStatusLabel.setText("Searching multimodal schedules...");

        SwingWorker<JourneyResponse, Void> worker = new SwingWorker<>() {
            @Override
            protected JourneyResponse doInBackground() {
                if (isCancelled()) {
                    return null;
                }
                return planningService.planJourney(request);
            }

            @Override
            protected void done() {
                searchBtn.setEnabled(true);
                if (isCancelled()) {
                    searchStatusLabel.setText("Search cancelled");
                    return;
                }
                try {
                    JourneyResponse response = get();
                    if (response == null) {
                        searchStatusLabel.setText("Search cancelled");
                        return;
                    }
                    searchStatusLabel.setText(response.isFound()
                            ? "Completed in " + response.getPlanningDurationMs() + " ms"
                            : "No route found");
                    resultsPanel.displayResponse(response);
                    if (!response.isFound()) {
                        detailsPanel.showEmpty();
                        if (onClearHighlight != null) {
                            onClearHighlight.run();
                        }
                    }
                } catch (CancellationException | InterruptedException ex) {
                    Thread.currentThread().interrupt();
                    searchStatusLabel.setText("Search cancelled");
                } catch (Exception ex) {
                    String safeMsg = RouteMindApplication.sanitizeErrorMessage(ex.getMessage());
                    searchStatusLabel.setText("Search failed");
                    JOptionPane.showMessageDialog(JourneyPlannerPanel.this,
                            "Journey search failed: " + safeMsg,
                            "Routing Error", JOptionPane.ERROR_MESSAGE);
                }
            }
        };
        this.activeSearchWorker = worker;
        worker.execute();
    }

    /**
     * Cancels any in-flight background journey planning worker during application shutdown.
     */
    public void cancelPendingTasks() {
        if (activeSearchWorker != null && !activeSearchWorker.isDone()) {
            activeSearchWorker.cancel(true);
        }
        searchBtn.setEnabled(true);
    }

    private void clearForm() {
        sourceField.clear();
        destField.clear();
        dateField.setText(LocalDate.now().toString());
        timeField.setText("08:30:00");
        modeSelector.selectAll();
        maxTransfersSpinner.setValue(3);
        maxWalkSpinner.setValue(800);
        allowEstWalkCb.setSelected(true);
        allowUnverifiedCb.setSelected(false);
        resultsPanel.clearResults();
        detailsPanel.showEmpty();
        searchStatusLabel.setText("Ready");
        if (onClearHighlight != null) {
            onClearHighlight.run();
        }
    }

    private JPanel buildSearchForm() {
        JPanel form = ThemeManager.createCardPanel();
        form.setLayout(new GridBagLayout());
        GridBagConstraints gc = new GridBagConstraints();
        gc.insets = new Insets(4, 6, 4, 6);
        gc.fill = GridBagConstraints.HORIZONTAL;

        // Row 0: Source & Destination
        gc.gridx = 0; gc.gridy = 0; gc.weightx = 0.0;
        form.add(new JLabel("Source Stop:"), gc);
        gc.gridx = 1; gc.weightx = 0.45;
        form.add(sourceField, gc);
        gc.gridx = 2; gc.weightx = 0.0;
        form.add(new JLabel("Destination Stop:"), gc);
        gc.gridx = 3; gc.weightx = 0.45;
        form.add(destField, gc);

        // Row 1: Date, Time, Modes
        gc.gridx = 0; gc.gridy = 1; gc.weightx = 0.0;
        form.add(new JLabel("Travel Date (YYYY-MM-DD):"), gc);
        gc.gridx = 1; gc.weightx = 0.2;
        form.add(dateField, gc);
        gc.gridx = 2; gc.weightx = 0.0;
        form.add(new JLabel("Departure (HH:MM:SS):"), gc);
        gc.gridx = 3; gc.weightx = 0.2;
        form.add(timeField, gc);

        // Row 2: Modes & Ranking
        gc.gridx = 0; gc.gridy = 2; gc.weightx = 0.0;
        form.add(new JLabel("Transport Modes:"), gc);
        gc.gridx = 1; gc.gridwidth = 2; gc.weightx = 0.6;
        form.add(modeSelector, gc);
        gc.gridx = 3; gc.gridwidth = 1; gc.weightx = 0.2;
        form.add(rankingBox, gc);

        // Row 3: Transfers, Walk limit, checkboxes & buttons
        JPanel optionsRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 2));
        optionsRow.setOpaque(false);
        allowEstWalkCb.setOpaque(false);
        allowUnverifiedCb.setOpaque(false);
        optionsRow.add(new JLabel("Max Transfers:"));
        optionsRow.add(maxTransfersSpinner);
        optionsRow.add(new JLabel("Max Walk (m):"));
        optionsRow.add(maxWalkSpinner);
        optionsRow.add(allowEstWalkCb);
        optionsRow.add(allowUnverifiedCb);
        optionsRow.add(searchBtn);
        optionsRow.add(clearBtn);
        optionsRow.add(searchStatusLabel);

        gc.gridx = 0; gc.gridy = 3; gc.gridwidth = 4; gc.weightx = 1.0;
        form.add(optionsRow, gc);

        return form;
    }
}
