package com.routemind.gui.theme;

import com.routemind.graph.EdgeType;
import com.routemind.model.TransportMode;

import java.awt.Color;
import java.awt.Font;

/**
 * Centralized light-theme palette, typography, spacing, and accessible transit
 * mode color constants for the RouteMind Java Swing & Java2D interface.
 */
public final class UIConstants {

    private UIConstants() {
    }

    // Core Enterprise Light Palette
    public static final Color BG_APP = new Color(245, 247, 250);
    public static final Color BG_SURFACE = Color.WHITE;
    public static final Color BG_SUBTLE = new Color(238, 242, 247);
    public static final Color BORDER_LIGHT = new Color(218, 224, 234);

    // Dark Navy Sidebar & Blue Accent
    public static final Color SIDEBAR_BG = new Color(20, 33, 61);
    public static final Color SIDEBAR_HOVER = new Color(33, 52, 92);
    public static final Color SIDEBAR_ACTIVE = new Color(29, 78, 216);
    public static final Color ACCENT_PRIMARY = new Color(29, 78, 216);
    public static final Color ACCENT_PRIMARY_DARK = new Color(22, 62, 175);

    // Typography Colors
    public static final Color TEXT_PRIMARY = new Color(17, 24, 39);
    public static final Color TEXT_SECONDARY = new Color(75, 85, 99);
    public static final Color TEXT_MUTED = new Color(107, 114, 128);
    public static final Color TEXT_ON_DARK = Color.WHITE;

    // Status Colors
    public static final Color STATUS_SUCCESS = new Color(22, 163, 74);
    public static final Color STATUS_WARNING = new Color(217, 119, 6);
    public static final Color STATUS_ERROR = new Color(220, 38, 38);
    public static final Color STATUS_INFO = new Color(37, 99, 235);

    // Transit Mode Colors (High-Contrast)
    public static final Color MODE_BUS = new Color(217, 119, 6);        // Amber/Orange
    public static final Color MODE_METRO = new Color(29, 78, 216);      // Royal Blue
    public static final Color MODE_SUBURBAN = new Color(5, 150, 105);   // Emerald Green
    public static final Color MODE_MRTS = new Color(124, 58, 237);      // Violet
    public static final Color MODE_UNKNOWN = new Color(100, 116, 139);  // Slate

    // Transfer & Highlight Colors
    public static final Color TRANSFER_OFFICIAL = new Color(15, 118, 110);
    public static final Color TRANSFER_ESTIMATED = new Color(234, 88, 12);
    public static final Color TRANSFER_UNVERIFIED = new Color(220, 38, 38);
    public static final Color ROUTE_HIGHLIGHT = new Color(225, 29, 72); // Crimson Rose
    public static final Color NODE_SELECTED = new Color(37, 99, 235);
    public static final Color NODE_HOVER = new Color(245, 158, 11);

    // Fonts
    public static final Font FONT_TITLE = new Font("SansSerif", Font.BOLD, 20);
    public static final Font FONT_SECTION = new Font("SansSerif", Font.BOLD, 15);
    public static final Font FONT_SUBTITLE = new Font("SansSerif", Font.BOLD, 13);
    public static final Font FONT_BODY = new Font("SansSerif", Font.PLAIN, 13);
    public static final Font FONT_SMALL = new Font("SansSerif", Font.PLAIN, 11);
    public static final Font FONT_METRIC = new Font("SansSerif", Font.BOLD, 26);

    // Layout Spacing
    public static final int PADDING_SM = 8;
    public static final int PADDING_MD = 14;
    public static final int PADDING_LG = 20;
    public static final int SIDEBAR_WIDTH = 220;

    public static Color colorForMode(TransportMode mode) {
        if (mode == null) {
            return MODE_UNKNOWN;
        }
        return switch (mode) {
            case MTC_BUS -> MODE_BUS;
            case CHENNAI_METRO -> MODE_METRO;
            case SUBURBAN_RAIL -> MODE_SUBURBAN;
            case MRTS -> MODE_MRTS;
        };
    }

    public static Color colorForEdge(EdgeType type, TransportMode mode) {
        if (type == null || type == EdgeType.RIDE) {
            return colorForMode(mode);
        }
        return switch (type) {
            case OFFICIAL_TRANSFER -> TRANSFER_OFFICIAL;
            case ESTIMATED_WALKING -> TRANSFER_ESTIMATED;
            case UNVERIFIED_POTENTIAL -> TRANSFER_UNVERIFIED;
            default -> MODE_UNKNOWN;
        };
    }

    public static String labelForMode(TransportMode mode) {
        if (mode == null) {
            return "Unknown";
        }
        return switch (mode) {
            case MTC_BUS -> "MTC Bus";
            case CHENNAI_METRO -> "Chennai Metro";
            case SUBURBAN_RAIL -> "Suburban Rail";
            case MRTS -> "MRTS";
        };
    }
}
