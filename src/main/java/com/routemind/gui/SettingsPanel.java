package com.routemind.gui;

import com.routemind.gui.theme.ThemeManager;
import com.routemind.gui.theme.UIConstants;

import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import java.awt.BorderLayout;

/**
 * Settings view displaying safe (password-free) database configuration info
 * and a manual graph reload trigger.
 */
public class SettingsPanel extends JPanel {

    private final JLabel dbUrlLabel = new JLabel("Database URL: Not configured");
    private final JButton reloadBtn = ThemeManager.createPrimaryButton("Reload Graph from MySQL");

    public SettingsPanel(Runnable onReloadGraph) {
        setLayout(new BorderLayout());
        setBackground(UIConstants.BG_APP);
        setBorder(BorderFactory.createEmptyBorder(UIConstants.PADDING_LG, UIConstants.PADDING_LG,
                UIConstants.PADDING_LG, UIConstants.PADDING_LG));

        JPanel card = ThemeManager.createCardPanel();
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));

        JLabel title = new JLabel("Application & Database Settings");
        title.setFont(UIConstants.FONT_SECTION);
        title.setForeground(UIConstants.TEXT_PRIMARY);

        JLabel info = new JLabel("<html>Credentials are loaded exclusively from external "
                + "<code>config/database.properties</code> or <code>ROUTEMIND_DB_*</code> environment variables.</html>");
        info.setFont(UIConstants.FONT_BODY);
        info.setForeground(UIConstants.TEXT_SECONDARY);

        dbUrlLabel.setFont(UIConstants.FONT_BODY);
        reloadBtn.addActionListener(e -> {
            if (onReloadGraph != null) {
                onReloadGraph.run();
            }
        });

        card.add(title);
        card.add(Box.createVerticalStrut(10));
        card.add(info);
        card.add(Box.createVerticalStrut(10));
        card.add(dbUrlLabel);
        card.add(Box.createVerticalStrut(16));
        card.add(reloadBtn);
        card.add(Box.createVerticalGlue());

        add(card, BorderLayout.NORTH);
    }

    public void setDatabaseUrlSummary(String sanitizedUrl) {
        dbUrlLabel.setText("Database URL: " + (sanitizedUrl != null ? sanitizedUrl : "Not configured"));
    }
}
