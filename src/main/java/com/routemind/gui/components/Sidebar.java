package com.routemind.gui.components;

import com.routemind.gui.theme.UIConstants;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.SwingConstants;
import java.awt.Component;
import java.awt.Cursor;
import java.awt.Dimension;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Dark-navy vertical navigation sidebar for switching between RouteMind views.
 */
public class Sidebar extends JPanel {

    public static final String NAV_DASHBOARD = "DASHBOARD";
    public static final String NAV_PLANNER = "PLANNER";
    public static final String NAV_VISUALIZATION = "VISUALIZATION";
    public static final String NAV_STATISTICS = "STATISTICS";
    public static final String NAV_SETTINGS = "SETTINGS";

    private final Map<String, JButton> navButtons = new LinkedHashMap<>();
    private final Consumer<String> onNavigate;

    public Sidebar(Consumer<String> onNavigate) {
        this.onNavigate = onNavigate;
        setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
        setBackground(UIConstants.SIDEBAR_BG);
        setPreferredSize(new Dimension(UIConstants.SIDEBAR_WIDTH, 0));
        setBorder(BorderFactory.createEmptyBorder(20, 12, 20, 12));

        JLabel brand = new JLabel("RouteMind");
        brand.setFont(UIConstants.FONT_TITLE);
        brand.setForeground(UIConstants.TEXT_ON_DARK);
        brand.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel sub = new JLabel("Chennai Transit Planner");
        sub.setFont(UIConstants.FONT_SMALL);
        sub.setForeground(new ColorWithAlpha(200, 212, 232));
        sub.setAlignmentX(Component.LEFT_ALIGNMENT);

        add(brand);
        add(Box.createVerticalStrut(2));
        add(sub);
        add(Box.createVerticalStrut(26));

        addNavButton(NAV_DASHBOARD, "  Dashboard");
        addNavButton(NAV_PLANNER, "  Journey Planner");
        addNavButton(NAV_VISUALIZATION, "  Network Visualization");
        addNavButton(NAV_STATISTICS, "  Network Statistics");
        addNavButton(NAV_SETTINGS, "  Settings");

        add(Box.createVerticalGlue());
        setActiveKey(NAV_DASHBOARD);
    }

    private void addNavButton(String key, String label) {
        JButton btn = new JButton(label);
        btn.setHorizontalAlignment(SwingConstants.LEFT);
        btn.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        btn.setPreferredSize(new Dimension(190, 40));
        btn.setFont(UIConstants.FONT_SUBTITLE);
        btn.setForeground(UIConstants.TEXT_ON_DARK);
        btn.setBackground(UIConstants.SIDEBAR_BG);
        btn.setFocusPainted(false);
        btn.setBorderPainted(false);
        btn.setOpaque(true);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setAlignmentX(Component.LEFT_ALIGNMENT);
        btn.addActionListener(e -> {
            setActiveKey(key);
            if (onNavigate != null) {
                onNavigate.accept(key);
            }
        });
        navButtons.put(key, btn);
        add(btn);
        add(Box.createVerticalStrut(6));
    }

    public void setActiveKey(String activeKey) {
        for (Map.Entry<String, JButton> entry : navButtons.entrySet()) {
            boolean active = entry.getKey().equals(activeKey);
            entry.getValue().setBackground(active ? UIConstants.SIDEBAR_ACTIVE : UIConstants.SIDEBAR_BG);
        }
    }

    private static final class ColorWithAlpha extends java.awt.Color {
        ColorWithAlpha(int r, int g, int b) {
            super(r, g, b);
        }
    }
}
