package com.routemind;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import java.awt.GraphicsEnvironment;

/**
 * Application entry point for RouteMind.
 *
 * <p>Stage 1 bootstrap class that verifies the project configuration,
 * logging setup, and Java Swing runtime environment.</p>
 */
public final class Main {

    private static final Logger LOGGER = LoggerFactory.getLogger(Main.class);
    private static final String APP_TITLE = "RouteMind - Chennai Multimodal Journey Planner";
    private static final String STAGE_MESSAGE =
            "RouteMind Stage 1 Initialization Successful.\n"
            + "Project structure, Maven configuration, and GTFS dataset analysis are ready.\n"
            + "Proceed to Stage 2 for database schema and GTFS ingestion.";

    private Main() {
        // Utility entry-point class; prevent instantiation.
    }

    public static void main(String[] args) {
        LOGGER.info("Starting {} (Stage 1 bootstrap)", APP_TITLE);
        System.out.println("============================================================");
        System.out.println(" " + APP_TITLE);
        System.out.println("============================================================");
        System.out.println(STAGE_MESSAGE);

        if (GraphicsEnvironment.isHeadless()) {
            LOGGER.info("Headless environment detected; skipping Swing confirmation dialog.");
            return;
        }

        SwingUtilities.invokeLater(Main::showConfirmationDialog);
    }

    private static void showConfirmationDialog() {
        try {
            UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
        } catch (Exception ex) {
            LOGGER.warn("Could not apply system Look and Feel; using default Swing theme.", ex);
        }

        JOptionPane.showMessageDialog(
                null,
                STAGE_MESSAGE,
                APP_TITLE,
                JOptionPane.INFORMATION_MESSAGE
        );
    }
}
