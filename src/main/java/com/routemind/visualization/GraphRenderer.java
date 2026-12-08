package com.routemind.visualization;

import com.routemind.gui.theme.UIConstants;
import com.routemind.visualization.model.VisualizationConfig;
import com.routemind.visualization.model.VisualizationEdge;
import com.routemind.visualization.model.VisualizationNode;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.util.List;
import java.util.Map;

/**
 * Stateless Java2D renderer for the multimodal transport network.
 *
 * <p>Performs zero layout calculations during {@code render(...)}; renders cached
 * {@link VisualizationNode} coordinates with viewport frustum culling, mode/transfer
 * stroke differentiation, subdued background when a route is highlighted, and
 * sequence badges on highlighted journey stops.</p>
 */
public class GraphRenderer {

    private static final Stroke RIDE_STROKE = new BasicStroke(1.6f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke TRANSFER_STROKE = new BasicStroke(
            1.4f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 0f, new float[]{5f, 4f}, 0f);
    private static final Stroke HIGHLIGHT_RIDE_STROKE = new BasicStroke(4.0f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
    private static final Stroke HIGHLIGHT_TRANSFER_STROKE = new BasicStroke(
            3.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 0f, new float[]{7f, 5f}, 0f);
    private static final Font BADGE_FONT = new Font("SansSerif", Font.BOLD, 10);

    public void render(Graphics2D g2, int viewportWidth, int viewportHeight,
                       GraphLayoutEngine.LayoutResult layout,
                       VisualizationConfig config,
                       GraphInteractionHandler interaction,
                       RouteHighlighter highlighter) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

        g2.setColor(UIConstants.BG_SURFACE);
        g2.fillRect(0, 0, viewportWidth, viewportHeight);

        if (layout == null || layout.getNodesByStopPk().isEmpty()) {
            drawEmptyMessage(g2, viewportWidth, viewportHeight);
            return;
        }

        Map<Long, VisualizationNode> nodes = layout.getNodesByStopPk();
        List<VisualizationEdge> edges = layout.getEdges();
        boolean hasHighlight = (highlighter != null && highlighter.hasActiveHighlight());

        // 1. Render base network edges (subdued when a route is highlighted)
        Composite origComposite = g2.getComposite();
        if (hasHighlight) {
            g2.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.22f));
        }

        for (VisualizationEdge edge : edges) {
            if (!config.isEdgeVisible(edge)) {
                continue;
            }
            VisualizationNode from = nodes.get(edge.getFromStopPk());
            VisualizationNode to = nodes.get(edge.getToStopPk());
            if (from == null || to == null) {
                continue;
            }
            Point2D p1 = interaction.worldToScreen(from.getX(), from.getY());
            Point2D p2 = interaction.worldToScreen(to.getX(), to.getY());
            if (config.isViewportCullingEnabled() && isSegmentOutsideViewport(p1, p2, viewportWidth, viewportHeight)) {
                continue;
            }

            g2.setColor(UIConstants.colorForEdge(edge.getEdgeType(), edge.getTransportMode()));
            g2.setStroke(edge.isRideEdge() ? RIDE_STROKE : TRANSFER_STROKE);
            g2.draw(new Line2D.Double(p1.getX(), p1.getY(), p2.getX(), p2.getY()));
        }

        // 2. Render base network nodes
        double radius = Math.max(2.5, Math.min(8.0, config.getNodeRadius() * Math.sqrt(interaction.getZoom())));
        for (VisualizationNode vNode : nodes.values()) {
            if (!config.isModeVisible(vNode.getGraphNode().getTransportMode())) {
                continue;
            }
            Point2D p = interaction.worldToScreen(vNode.getX(), vNode.getY());
            if (config.isViewportCullingEnabled() && isPointOutsideViewport(p, viewportWidth, viewportHeight, radius + 12)) {
                continue;
            }
            g2.setColor(UIConstants.colorForMode(vNode.getGraphNode().getTransportMode()));
            g2.fill(new Ellipse2D.Double(p.getX() - radius, p.getY() - radius, radius * 2, radius * 2));
        }

        g2.setComposite(origComposite);

        // 3. Render highlighted journey route & stop sequence badges at full opacity
        if (hasHighlight) {
            for (RouteHighlighter.HighlightedSegment seg : highlighter.getHighlightedSegments()) {
                VisualizationNode from = nodes.get(seg.fromStopPk());
                VisualizationNode to = nodes.get(seg.toStopPk());
                if (from == null || to == null) {
                    continue;
                }
                Point2D p1 = interaction.worldToScreen(from.getX(), from.getY());
                Point2D p2 = interaction.worldToScreen(to.getX(), to.getY());
                // Preserve exact transfer classification color (OFFICIAL_TRANSFER / ESTIMATED_WALKING / UNVERIFIED_POTENTIAL)
                Color segColor = seg.isTransfer()
                        ? UIConstants.colorForEdge(seg.edgeType(), null)
                        : UIConstants.ROUTE_HIGHLIGHT;
                g2.setColor(segColor);
                g2.setStroke(seg.isTransfer() ? HIGHLIGHT_TRANSFER_STROKE : HIGHLIGHT_RIDE_STROKE);
                g2.draw(new Line2D.Double(p1.getX(), p1.getY(), p2.getX(), p2.getY()));
            }

            g2.setFont(BADGE_FONT);
            for (Map.Entry<Long, Integer> entry : highlighter.getStopSequenceNumbers().entrySet()) {
                VisualizationNode vNode = nodes.get(entry.getKey());
                if (vNode == null) {
                    continue;
                }
                Point2D p = interaction.worldToScreen(vNode.getX(), vNode.getY());
                double hr = Math.max(7.5, radius + 3.0);
                g2.setColor(UIConstants.ROUTE_HIGHLIGHT);
                g2.fill(new Ellipse2D.Double(p.getX() - hr, p.getY() - hr, hr * 2, hr * 2));
                g2.setColor(Color.WHITE);
                g2.setStroke(new BasicStroke(1.5f));
                g2.draw(new Ellipse2D.Double(p.getX() - hr, p.getY() - hr, hr * 2, hr * 2));
                String label = String.valueOf(entry.getValue());
                g2.drawString(label, (float) (p.getX() - (label.length() * 3.0)), (float) (p.getY() + 3.5));
            }
        }

        // 4. Render hover & selected node halos
        Long hoveredPk = interaction.getHoveredStopPk();
        if (hoveredPk != null && nodes.containsKey(hoveredPk)) {
            drawNodeHalo(g2, nodes.get(hoveredPk), interaction, radius + 4.0, UIConstants.NODE_HOVER);
        }
        Long selectedPk = interaction.getSelectedStopPk();
        if (selectedPk != null && nodes.containsKey(selectedPk)) {
            drawNodeHalo(g2, nodes.get(selectedPk), interaction, radius + 5.0, UIConstants.NODE_SELECTED);
        }
    }

    private static void drawNodeHalo(Graphics2D g2, VisualizationNode node,
                                     GraphInteractionHandler interaction, double r, Color color) {
        Point2D p = interaction.worldToScreen(node.getX(), node.getY());
        g2.setColor(color);
        g2.setStroke(new BasicStroke(2.5f));
        g2.draw(new Ellipse2D.Double(p.getX() - r, p.getY() - r, r * 2, r * 2));
    }

    private static void drawEmptyMessage(Graphics2D g2, int w, int h) {
        g2.setColor(UIConstants.TEXT_MUTED);
        g2.setFont(UIConstants.FONT_SECTION);
        String msg = "No transport graph loaded. Connect MySQL and load active GTFS feeds to visualize the network.";
        int textWidth = g2.getFontMetrics().stringWidth(msg);
        g2.drawString(msg, Math.max(20, (w - textWidth) / 2), h / 2);
    }

    private static boolean isPointOutsideViewport(Point2D p, int w, int h, double pad) {
        return p.getX() < -pad || p.getX() > w + pad || p.getY() < -pad || p.getY() > h + pad;
    }

    private static boolean isSegmentOutsideViewport(Point2D p1, Point2D p2, int w, int h) {
        return (p1.getX() < 0 && p2.getX() < 0) || (p1.getX() > w && p2.getX() > w)
                || (p1.getY() < 0 && p2.getY() < 0) || (p1.getY() > h && p2.getY() > h);
    }
}
