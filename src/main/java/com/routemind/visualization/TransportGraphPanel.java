package com.routemind.visualization;

import com.routemind.graph.GraphNode;
import com.routemind.graph.TransportGraph;
import com.routemind.gui.theme.ThemeManager;
import com.routemind.gui.theme.UIConstants;
import com.routemind.model.TransportMode;
import com.routemind.planner.JourneyOption;
import com.routemind.visualization.model.VisualizationConfig;
import com.routemind.visualization.model.VisualizationNode;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.SwingWorker;
import java.awt.BorderLayout;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;

/**
 * Interactive Java2D multimodal transport network visualization panel.
 *
 * <p>Computes layouts off the EDT via {@link SwingWorker}, supports mouse-wheel zoom,
 * drag panning, hover &amp; click node inspection, mode/transfer filters, route
 * highlighting via {@link RouteHighlighter}, and one-click "Set as Source" /
 * "Set as Destination" integration with the Journey Planner.</p>
 */
public class TransportGraphPanel extends JPanel {

    private final GraphLayoutEngine layoutEngine = new GraphLayoutEngine();
    private final GraphRenderer renderer = new GraphRenderer();
    private final GraphInteractionHandler interaction = new GraphInteractionHandler();
    private final RouteHighlighter routeHighlighter = new RouteHighlighter();
    private final VisualizationConfig config = new VisualizationConfig();

    private final AtomicLong layoutGeneration = new AtomicLong(0L);
    private SwingWorker<GraphLayoutEngine.LayoutResult, Void> activeLayoutWorker;

    private TransportGraph graph;
    private GraphLayoutEngine.LayoutResult layoutResult;
    private GraphNode selectedNode;
    private Consumer<GraphNode> onSetSource;
    private Consumer<GraphNode> onSetDestination;

    private final CanvasPanel canvas = new CanvasPanel();
    private final JLabel stopNameLbl = new JLabel("Select a stop node");
    private final JLabel stopMetaLbl = new JLabel("<html>Click any stop on the graph to inspect metadata.</html>");
    private final JButton setSourceBtn = ThemeManager.createPrimaryButton("Set as Source");
    private final JButton setDestBtn = ThemeManager.createSecondaryButton("Set as Destination");

    public TransportGraphPanel() {
        setLayout(new BorderLayout(UIConstants.PADDING_SM, UIConstants.PADDING_SM));
        setBackground(UIConstants.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(UIConstants.PADDING_MD, UIConstants.PADDING_MD,
                UIConstants.PADDING_MD, UIConstants.PADDING_MD));

        add(buildToolbar(), BorderLayout.NORTH);
        add(canvas, BorderLayout.CENTER);
        add(buildRightInspector(), BorderLayout.EAST);

        setSourceBtn.setEnabled(false);
        setDestBtn.setEnabled(false);
        setSourceBtn.addActionListener(e -> {
            if (selectedNode != null && onSetSource != null) {
                onSetSource.accept(selectedNode);
            }
        });
        setDestBtn.addActionListener(e -> {
            if (selectedNode != null && onSetDestination != null) {
                onSetDestination.accept(selectedNode);
            }
        });
    }

    public void setStopActionListeners(Consumer<GraphNode> onSetSource, Consumer<GraphNode> onSetDestination) {
        this.onSetSource = onSetSource;
        this.onSetDestination = onSetDestination;
    }

    /**
     * Computes the graph layout asynchronously on a {@link SwingWorker}, cancelling
     * any prior in-flight layout worker and ignoring stale results via generation tokens.
     */
    public void setTransportGraph(TransportGraph graph) {
        long generation = nextLayoutGeneration();
        if (activeLayoutWorker != null && !activeLayoutWorker.isDone()) {
            activeLayoutWorker.cancel(true);
        }

        this.graph = graph;
        this.routeHighlighter.clear();
        this.selectedNode = null;
        updateStopInspector(null);

        if (graph == null || graph.getNodeCount() == 0) {
            this.layoutResult = null;
            this.interaction.indexNodes(null);
            canvas.repaint();
            return;
        }

        SwingWorker<GraphLayoutEngine.LayoutResult, Void> worker = new SwingWorker<>() {
            @Override
            protected GraphLayoutEngine.LayoutResult doInBackground() {
                if (isCancelled()) {
                    return null;
                }
                return layoutEngine.computeLayout(graph);
            }

            @Override
            protected void done() {
                if (isCancelled()) {
                    return;
                }
                try {
                    applyLayoutIfCurrent(generation, get());
                } catch (CancellationException | InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                } catch (Exception ex) {
                    JOptionPane.showMessageDialog(TransportGraphPanel.this,
                            "Unable to compute transport graph layout: "
                                    + com.routemind.gui.RouteMindApplication.sanitizeErrorMessage(ex.getMessage()),
                            "Graph Layout Error", JOptionPane.WARNING_MESSAGE);
                }
            }
        };
        this.activeLayoutWorker = worker;
        worker.execute();
    }

    /**
     * Advances and returns a new monotonic layout generation token.
     */
    public long nextLayoutGeneration() {
        return layoutGeneration.incrementAndGet();
    }

    /**
     * Applies a completed {@link GraphLayoutEngine.LayoutResult} only if its
     * {@code generation} matches the latest requested graph load. Stale worker
     * results are safely ignored.
     *
     * @return {@code true} if applied, {@code false} if ignored as stale
     */
    public boolean applyLayoutIfCurrent(long generation, GraphLayoutEngine.LayoutResult result) {
        if (generation != layoutGeneration.get() || result == null) {
            return false;
        }
        this.layoutResult = result;
        this.interaction.indexNodes(result.getNodesByStopPk().values());
        this.interaction.fitToViewport(result.getNodesByStopPk().values(),
                Math.max(600, canvas.getWidth()), Math.max(400, canvas.getHeight()));
        canvas.repaint();
        return true;
    }

    public GraphLayoutEngine.LayoutResult getCurrentLayoutResult() {
        return layoutResult;
    }

    public void highlightJourney(JourneyOption option) {
        routeHighlighter.highlightJourney(option, graph);
        if (routeHighlighter.hasInconsistencies()) {
            stopNameLbl.setText("Route Highlight Warning");
            stopMetaLbl.setText("<html>Some route edges were missing from the graph:<br/>"
                    + String.join("<br/>", routeHighlighter.getInconsistencies()) + "</html>");
        }
        canvas.repaint();
    }

    public void clearRouteHighlight() {
        routeHighlighter.clear();
        canvas.repaint();
    }

    /**
     * Cancels any in-flight background layout worker during application shutdown.
     */
    public void cancelPendingTasks() {
        layoutGeneration.incrementAndGet();
        if (activeLayoutWorker != null && !activeLayoutWorker.isDone()) {
            activeLayoutWorker.cancel(true);
        }
    }

    public RouteHighlighter getRouteHighlighter() {
        return routeHighlighter;
    }

    public VisualizationConfig getVisualizationConfig() {
        return config;
    }

    private JPanel buildToolbar() {
        JPanel toolbar = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 6));
        toolbar.setBackground(UIConstants.BG_SURFACE);
        toolbar.setBorder(BorderFactory.createLineBorder(UIConstants.BORDER_LIGHT, 1, true));

        JButton zoomIn = ThemeManager.createSecondaryButton("Zoom +");
        JButton zoomOut = ThemeManager.createSecondaryButton("Zoom -");
        JButton fitBtn = ThemeManager.createSecondaryButton("Fit Screen");
        JButton resetBtn = ThemeManager.createSecondaryButton("Reset");
        JButton clearHlBtn = ThemeManager.createSecondaryButton("Clear Highlight");

        zoomIn.addActionListener(e -> {
            interaction.zoomAt(1.25, canvas.getWidth() / 2.0, canvas.getHeight() / 2.0);
            canvas.repaint();
        });
        zoomOut.addActionListener(e -> {
            interaction.zoomAt(0.8, canvas.getWidth() / 2.0, canvas.getHeight() / 2.0);
            canvas.repaint();
        });
        fitBtn.addActionListener(e -> {
            if (layoutResult != null) {
                interaction.fitToViewport(layoutResult.getNodesByStopPk().values(),
                        canvas.getWidth(), canvas.getHeight());
                canvas.repaint();
            }
        });
        resetBtn.addActionListener(e -> {
            interaction.resetView();
            canvas.repaint();
        });
        clearHlBtn.addActionListener(e -> clearRouteHighlight());

        toolbar.add(zoomIn);
        toolbar.add(zoomOut);
        toolbar.add(fitBtn);
        toolbar.add(resetBtn);
        toolbar.add(clearHlBtn);

        // Mode visibility toggles
        for (TransportMode mode : TransportMode.values()) {
            JCheckBox cb = new JCheckBox(UIConstants.labelForMode(mode), true);
            cb.setOpaque(false);
            cb.setFont(UIConstants.FONT_SMALL);
            cb.addActionListener(e -> {
                config.setModeVisible(mode, cb.isSelected());
                canvas.repaint();
            });
            toolbar.add(cb);
        }

        // Transfer visibility toggles
        JCheckBox offCb = new JCheckBox("Official Trf", true);
        offCb.setOpaque(false);
        offCb.setFont(UIConstants.FONT_SMALL);
        offCb.addActionListener(e -> {
            config.setShowOfficialTransfers(offCb.isSelected());
            canvas.repaint();
        });

        JCheckBox estCb = new JCheckBox("Est. Walk", true);
        estCb.setOpaque(false);
        estCb.setFont(UIConstants.FONT_SMALL);
        estCb.addActionListener(e -> {
            config.setShowEstimatedWalking(estCb.isSelected());
            canvas.repaint();
        });

        JCheckBox unvCb = new JCheckBox("Unverified", false);
        unvCb.setOpaque(false);
        unvCb.setFont(UIConstants.FONT_SMALL);
        unvCb.addActionListener(e -> {
            config.setShowUnverifiedConnections(unvCb.isSelected());
            canvas.repaint();
        });

        toolbar.add(offCb);
        toolbar.add(estCb);
        toolbar.add(unvCb);
        return toolbar;
    }

    private JPanel buildRightInspector() {
        JPanel right = new JPanel();
        right.setLayout(new BoxLayout(right, BoxLayout.Y_AXIS));
        right.setOpaque(false);
        right.setPreferredSize(new Dimension(250, 0));

        JPanel detailsCard = ThemeManager.createCardPanel();
        detailsCard.setLayout(new BoxLayout(detailsCard, BoxLayout.Y_AXIS));
        JLabel hdr = new JLabel("Selected Stop Details");
        hdr.setFont(UIConstants.FONT_SUBTITLE);
        hdr.setForeground(UIConstants.TEXT_PRIMARY);
        stopNameLbl.setFont(UIConstants.FONT_SUBTITLE);
        stopNameLbl.setForeground(UIConstants.ACCENT_PRIMARY);
        stopMetaLbl.setFont(UIConstants.FONT_SMALL);
        stopMetaLbl.setForeground(UIConstants.TEXT_SECONDARY);

        detailsCard.add(hdr);
        detailsCard.add(Box.createVerticalStrut(6));
        detailsCard.add(stopNameLbl);
        detailsCard.add(Box.createVerticalStrut(6));
        detailsCard.add(stopMetaLbl);
        detailsCard.add(Box.createVerticalStrut(10));
        detailsCard.add(setSourceBtn);
        detailsCard.add(Box.createVerticalStrut(6));
        detailsCard.add(setDestBtn);

        right.add(detailsCard);
        right.add(Box.createVerticalStrut(10));
        right.add(new GraphLegend());
        right.add(Box.createVerticalGlue());
        return right;
    }

    private void updateStopInspector(GraphNode node) {
        this.selectedNode = node;
        if (node == null) {
            stopNameLbl.setText("Select a stop node");
            stopMetaLbl.setText("<html>Click any stop on the graph to inspect metadata.</html>");
            setSourceBtn.setEnabled(false);
            setDestBtn.setEnabled(false);
            return;
        }
        stopNameLbl.setText(node.getStopName());
        stopMetaLbl.setText(String.format(
                "<html><b>GTFS Stop ID:</b> %s<br/><b>Stop PK:</b> %d<br/><b>Feed ID:</b> %d<br/>"
                        + "<b>Mode:</b> %s<br/><b>Lat:</b> %.6f<br/><b>Lon:</b> %.6f</html>",
                node.getGtfsStopId(), node.getStopPk(), node.getFeedId(),
                UIConstants.labelForMode(node.getTransportMode()),
                node.getLatitude(), node.getLongitude()));
        setSourceBtn.setEnabled(true);
        setDestBtn.setEnabled(true);
    }

    private final class CanvasPanel extends JPanel {
        private Point lastDragPoint;

        CanvasPanel() {
            setBackground(UIConstants.BG_SURFACE);
            setBorder(BorderFactory.createLineBorder(UIConstants.BORDER_LIGHT, 1, true));

            MouseAdapter adapter = new MouseAdapter() {
                @Override
                public void mousePressed(MouseEvent e) {
                    lastDragPoint = e.getPoint();
                }

                @Override
                public void mouseDragged(MouseEvent e) {
                    if (lastDragPoint != null) {
                        interaction.panBy(e.getX() - lastDragPoint.x, e.getY() - lastDragPoint.y);
                        lastDragPoint = e.getPoint();
                        repaint();
                    }
                }

                @Override
                public void mouseMoved(MouseEvent e) {
                    if (layoutResult == null) {
                        return;
                    }
                    VisualizationNode hit = interaction.findNodeAt(
                            layoutResult.getNodesByStopPk().values(), config, e.getX(), e.getY(), 10.0);
                    Long newHover = (hit != null) ? hit.getStopPk() : null;
                    if (!java.util.Objects.equals(newHover, interaction.getHoveredStopPk())) {
                        interaction.setHoveredStopPk(newHover);
                        setToolTipText(hit != null ? hit.getGraphNode().getStopName() : null);
                        repaint();
                    }
                }

                @Override
                public void mouseClicked(MouseEvent e) {
                    if (layoutResult == null) {
                        return;
                    }
                    VisualizationNode hit = interaction.findNodeAt(
                            layoutResult.getNodesByStopPk().values(), config, e.getX(), e.getY(), 10.0);
                    interaction.setSelectedStopPk(hit != null ? hit.getStopPk() : null);
                    updateStopInspector(hit != null ? hit.getGraphNode() : null);
                    repaint();
                }

                @Override
                public void mouseWheelMoved(MouseWheelEvent e) {
                    double factor = (e.getWheelRotation() < 0) ? 1.15 : 0.87;
                    interaction.zoomAt(factor, e.getX(), e.getY());
                    repaint();
                }
            };
            addMouseListener(adapter);
            addMouseMotionListener(adapter);
            addMouseWheelListener(adapter);
        }

        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            renderer.render((Graphics2D) g, getWidth(), getHeight(),
                    layoutResult, config, interaction, routeHighlighter);
        }
    }
}
