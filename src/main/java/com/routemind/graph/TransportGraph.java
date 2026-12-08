package com.routemind.graph;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * In-memory directed multimodal transport network graph keyed by {@code stops.stop_pk}.
 *
 * <p>Preserves distinct feed-scoped nodes, validates that both endpoints exist before
 * adding any edge, preserves multiple scheduled trips between the same stop pair,
 * and never exposes mutable internal collections.</p>
 */
public class TransportGraph {

    private final Map<Long, GraphNode> nodes = new HashMap<>();
    private final Map<Long, List<GraphEdge>> adjacencyList = new HashMap<>();
    private long edgeCount = 0L;

    /**
     * Adds a node to the graph if its {@code stopPk} is not already present.
     *
     * @param node non-null graph node
     * @return {@code true} if the node was inserted, {@code false} if a node with the same {@code stopPk} already exists
     */
    public boolean addNode(GraphNode node) {
        Objects.requireNonNull(node, "GraphNode must not be null");
        if (nodes.containsKey(node.getStopPk())) {
            return false;
        }
        nodes.put(node.getStopPk(), node);
        adjacencyList.put(node.getStopPk(), new ArrayList<>());
        return true;
    }

    /**
     * Adds a directed edge after verifying that both {@code fromStopPk} and {@code toStopPk}
     * already exist as nodes in the graph.
     *
     * @param edge non-null directed edge
     * @throws IllegalArgumentException if either endpoint node does not exist in this graph
     */
    public void addEdge(GraphEdge edge) {
        Objects.requireNonNull(edge, "GraphEdge must not be null");
        if (!nodes.containsKey(edge.getFromStopPk())) {
            throw new IllegalArgumentException(
                    "Cannot add edge: origin stopPk " + edge.getFromStopPk() + " does not exist in graph.");
        }
        if (!nodes.containsKey(edge.getToStopPk())) {
            throw new IllegalArgumentException(
                    "Cannot add edge: destination stopPk " + edge.getToStopPk() + " does not exist in graph.");
        }
        adjacencyList.get(edge.getFromStopPk()).add(edge);
        edgeCount++;
    }

    public Optional<GraphNode> getNode(long stopPk) {
        return Optional.ofNullable(nodes.get(stopPk));
    }

    public boolean containsNode(long stopPk) {
        return nodes.containsKey(stopPk);
    }

    /**
     * Returns an unmodifiable view of all outgoing directed edges from {@code stopPk}.
     */
    public List<GraphEdge> getOutgoingEdges(long stopPk) {
        List<GraphEdge> edges = adjacencyList.get(stopPk);
        return (edges == null) ? List.of() : Collections.unmodifiableList(edges);
    }

    /**
     * Returns an unmodifiable view of all nodes in the graph.
     */
    public Collection<GraphNode> getAllNodes() {
        return Collections.unmodifiableCollection(nodes.values());
    }

    /**
     * Streams every directed edge in the graph to {@code consumer} without allocating
     * an intermediate copy of the entire edge collection (critical for large GTFS networks).
     */
    public void forEachEdge(java.util.function.Consumer<GraphEdge> consumer) {
        Objects.requireNonNull(consumer, "consumer must not be null");
        for (List<GraphEdge> list : adjacencyList.values()) {
            for (GraphEdge edge : list) {
                consumer.accept(edge);
            }
        }
    }

    /**
     * Returns an unmodifiable list containing all directed edges in the graph.
     * Prefer {@link #forEachEdge(java.util.function.Consumer)} for large graphs to avoid copying.
     */
    public List<GraphEdge> getAllEdges() {
        List<GraphEdge> all = new ArrayList<>((int) Math.min(edgeCount, Integer.MAX_VALUE));
        for (List<GraphEdge> list : adjacencyList.values()) {
            all.addAll(list);
        }
        return Collections.unmodifiableList(all);
    }

    public int getNodeCount() {
        return nodes.size();
    }

    public long getEdgeCount() {
        return edgeCount;
    }
}
