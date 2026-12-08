package com.routemind.gui.theme;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JPanel;
import javax.swing.UIManager;
import javax.swing.border.Border;
import java.awt.Color;
import java.awt.Cursor;

/**
 * Applies the RouteMind enterprise light theme and provides reusable Swing styling helpers.
 */
public final class ThemeManager {

    private static final Logger LOGGER = LoggerFactory.getLogger(ThemeManager.class);

    private ThemeManager() {
    }

    public static void applyTheme() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ex) {
            LOGGER.warn("Could not apply system Look & Feel; falling back to default.", ex);
        }
        UIManager.put("Panel.background", UIConstants.BG_APP);
        UIManager.put("Label.font", UIConstants.FONT_BODY);
        UIManager.put("Button.font", UIConstants.FONT_BODY);
        UIManager.put("TextField.font", UIConstants.FONT_BODY);
        UIManager.put("ComboBox.font", UIConstants.FONT_BODY);
    }

    public static Border createCardBorder() {
        return BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIConstants.BORDER_LIGHT, 1, true),
                BorderFactory.createEmptyBorder(UIConstants.PADDING_MD, UIConstants.PADDING_MD,
                        UIConstants.PADDING_MD, UIConstants.PADDING_MD)
        );
    }

    public static JPanel createCardPanel() {
        JPanel panel = new JPanel();
        panel.setBackground(UIConstants.BG_SURFACE);
        panel.setBorder(createCardBorder());
        return panel;
    }

    public static JButton createPrimaryButton(String text) {
        JButton btn = new JButton(text);
        btn.setBackground(UIConstants.ACCENT_PRIMARY);
        btn.setForeground(Color.WHITE);
        btn.setFocusPainted(false);
        btn.setOpaque(true);
        btn.setBorderPainted(false);
        btn.setFont(UIConstants.FONT_SUBTITLE);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setBorder(BorderFactory.createEmptyBorder(8, 16, 8, 16));
        return btn;
    }

    public static JButton createSecondaryButton(String text) {
        JButton btn = new JButton(text);
        btn.setBackground(UIConstants.BG_SURFACE);
        btn.setForeground(UIConstants.TEXT_PRIMARY);
        btn.setFocusPainted(false);
        btn.setOpaque(true);
        btn.setFont(UIConstants.FONT_BODY);
        btn.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        btn.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UIConstants.BORDER_LIGHT, 1, true),
                BorderFactory.createEmptyBorder(7, 14, 7, 14)
        ));
        return btn;
    }
}
