package com.routemind.gui.components;

import com.routemind.gui.theme.UIConstants;
import com.routemind.model.TransportMode;

import javax.swing.JCheckBox;
import javax.swing.JPanel;
import java.awt.FlowLayout;
import java.util.EnumSet;
import java.util.Set;

/**
 * Reusable transport mode selector supporting MTC Bus, Chennai Metro,
 * Suburban Railway, MRTS, and an "All Modes" convenience toggle.
 */
public class TransportModeSelector extends JPanel {

    private final JCheckBox busCb = createBox("MTC Bus", true);
    private final JCheckBox metroCb = createBox("Metro", true);
    private final JCheckBox suburbanCb = createBox("Suburban", true);
    private final JCheckBox mrtsCb = createBox("MRTS", true);
    private final JCheckBox allCb = createBox("All Modes", true);

    public TransportModeSelector() {
        setLayout(new FlowLayout(FlowLayout.LEFT, 8, 2));
        setOpaque(false);

        allCb.addActionListener(e -> {
            boolean sel = allCb.isSelected();
            busCb.setSelected(sel);
            metroCb.setSelected(sel);
            suburbanCb.setSelected(sel);
            mrtsCb.setSelected(sel);
        });

        Runnable syncAll = () -> allCb.setSelected(
                busCb.isSelected() && metroCb.isSelected() && suburbanCb.isSelected() && mrtsCb.isSelected());
        busCb.addActionListener(e -> syncAll.run());
        metroCb.addActionListener(e -> syncAll.run());
        suburbanCb.addActionListener(e -> syncAll.run());
        mrtsCb.addActionListener(e -> syncAll.run());

        add(allCb);
        add(busCb);
        add(metroCb);
        add(suburbanCb);
        add(mrtsCb);
    }

    public Set<TransportMode> getSelectedModes() {
        EnumSet<TransportMode> set = EnumSet.noneOf(TransportMode.class);
        if (busCb.isSelected()) {
            set.add(TransportMode.MTC_BUS);
        }
        if (metroCb.isSelected()) {
            set.add(TransportMode.CHENNAI_METRO);
        }
        if (suburbanCb.isSelected()) {
            set.add(TransportMode.SUBURBAN_RAIL);
        }
        if (mrtsCb.isSelected()) {
            set.add(TransportMode.MRTS);
        }
        return set;
    }

    public void selectAll() {
        allCb.setSelected(true);
        busCb.setSelected(true);
        metroCb.setSelected(true);
        suburbanCb.setSelected(true);
        mrtsCb.setSelected(true);
    }

    public void setSelectedModes(Set<TransportMode> modes) {
        busCb.setSelected(modes.contains(TransportMode.MTC_BUS));
        metroCb.setSelected(modes.contains(TransportMode.CHENNAI_METRO));
        suburbanCb.setSelected(modes.contains(TransportMode.SUBURBAN_RAIL));
        mrtsCb.setSelected(modes.contains(TransportMode.MRTS));
        allCb.setSelected(modes.size() == TransportMode.values().length);
    }

    private static JCheckBox createBox(String label, boolean selected) {
        JCheckBox cb = new JCheckBox(label, selected);
        cb.setOpaque(false);
        cb.setFont(UIConstants.FONT_SMALL);
        return cb;
    }
}
