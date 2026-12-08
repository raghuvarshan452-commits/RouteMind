package com.routemind.gui.components;

import com.routemind.gui.theme.UIConstants;

import javax.swing.BorderFactory;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.Color;
import java.awt.FlowLayout;

/**
 * Compact colored pill indicator displaying runtime database or graph status.
 */
public class StatusIndicator extends JPanel {

    public enum Level {
        READY(UIConstants.STATUS_SUCCESS),
        LOADING(UIConstants.STATUS_INFO),
        WARNING(UIConstants.STATUS_WARNING),
        ERROR(UIConstants.STATUS_ERROR);

        final Color color;

        Level(Color color) {
            this.color = color;
        }
    }

    private final JLabel dotLabel = new JLabel("\u25CF");
    private final JLabel textLabel = new JLabel();

    public StatusIndicator(String initialText, Level initialLevel) {
        setLayout(new FlowLayout(FlowLayout.LEFT, 6, 3));
        setBackground(UIConstants.BG_SUBTLE);
        setBorder(BorderFactory.createLineBorder(UIConstants.BORDER_LIGHT, 1, true));
        textLabel.setFont(UIConstants.FONT_SMALL);
        textLabel.setForeground(UIConstants.TEXT_PRIMARY);
        add(dotLabel);
        add(textLabel);
        setStatus(initialText, initialLevel);
    }

    public void setStatus(String text, Level level) {
        dotLabel.setForeground(level.color);
        textLabel.setText(text);
    }

    public String getStatusText() {
        return textLabel.getText();
    }
}
