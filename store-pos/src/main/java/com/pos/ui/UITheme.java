package com.pos.ui;

import com.formdev.flatlaf.FlatLightLaf;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.plaf.FontUIResource;
import java.awt.*;

/**
 * Shared Prixo Billing visual system.
 * Install once, before creating any Swing windows.
 */
public final class UITheme {
    public static final Color NAVY = new Color(20, 35, 58);
    public static final Color NAVY_LIGHT = new Color(31, 51, 79);
    public static final Color TEAL = new Color(0, 145, 140);
    public static final Color TEAL_DARK = new Color(0, 116, 112);
    public static final Color CANVAS = new Color(244, 247, 251);
    public static final Color SURFACE = Color.WHITE;
    public static final Color TEXT = new Color(35, 48, 66);
    public static final Color MUTED = new Color(112, 126, 145);
    public static final Color BORDER = new Color(225, 231, 239);
    public static final Color SUCCESS = new Color(30, 137, 90);
    public static final Color WARNING = new Color(190, 125, 25);
    public static final Color DANGER = new Color(190, 65, 65);

    private UITheme() {}

    public static void install() {
        FlatLightLaf.setup();
        FontUIResource font = new FontUIResource("Segoe UI", Font.PLAIN, 13);
        UIManager.getDefaults().keys().asIterator().forEachRemaining(key -> {
            if (key.toString().endsWith("font")) UIManager.put(key, font);
        });

        UIManager.put("defaultFont", font);
        UIManager.put("Component.arc", 12);
        UIManager.put("Button.arc", 12);
        UIManager.put("TextComponent.arc", 10);
        UIManager.put("ProgressBar.arc", 10);
        UIManager.put("ScrollBar.thumbArc", 999);
        UIManager.put("ScrollBar.width", 12);
        UIManager.put("Button.margin", new Insets(9, 16, 9, 16));
        UIManager.put("Button.focusedBackground", new Color(226, 244, 243));
        UIManager.put("Button.hoverBackground", new Color(232, 241, 246));
        UIManager.put("Component.focusColor", new Color(0, 145, 140, 90));
        UIManager.put("TextComponent.selectionBackground", new Color(190, 231, 228));
        UIManager.put("TextComponent.selectionForeground", TEXT);

        UIManager.put("Panel.background", CANVAS);
        UIManager.put("OptionPane.background", SURFACE);
        UIManager.put("TabbedPane.background", CANVAS);
        UIManager.put("TabbedPane.selectedBackground", SURFACE);
        UIManager.put("TabbedPane.underlineColor", TEAL);
        UIManager.put("TabbedPane.contentAreaColor", SURFACE);
        UIManager.put("TabbedPane.tabHeight", 38);
        UIManager.put("TabbedPane.tabInsets", new Insets(8, 16, 8, 16));

        UIManager.put("Table.background", SURFACE);
        UIManager.put("Table.foreground", TEXT);
        UIManager.put("Table.alternateRowColor", new Color(247, 249, 252));
        UIManager.put("Table.selectionBackground", new Color(218, 240, 238));
        UIManager.put("Table.selectionForeground", TEXT);
        UIManager.put("Table.gridColor", BORDER);
        UIManager.put("Table.rowHeight", 34);
        UIManager.put("Table.showHorizontalLines", true);
        UIManager.put("Table.showVerticalLines", false);
        UIManager.put("TableHeader.background", new Color(237, 242, 247));
        UIManager.put("TableHeader.foreground", NAVY);
        UIManager.put("TableHeader.height", 38);

        UIManager.put("Separator.foreground", BORDER);
        UIManager.put("TitledBorder.titleColor", NAVY);
        UIManager.put("List.selectionBackground", new Color(218, 240, 238));
        UIManager.put("List.selectionForeground", TEXT);
    }

    public static void stylePrimary(JButton button) {
        button.setBackground(TEAL);
        button.setForeground(Color.WHITE);
        button.setFont(button.getFont().deriveFont(Font.BOLD, 13f));
        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setOpaque(true);
    }

    public static void styleSecondary(JButton button) {
        button.setBackground(new Color(235, 241, 247));
        button.setForeground(NAVY);
        button.setFont(button.getFont().deriveFont(Font.BOLD, 12f));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    public static void styleDanger(JButton button) {
        button.setBackground(new Color(253, 237, 237));
        button.setForeground(DANGER);
        button.setFont(button.getFont().deriveFont(Font.BOLD, 12f));
        button.setFocusPainted(false);
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    public static JPanel pageHeader(String title, String subtitle) {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        JLabel heading = new JLabel(title);
        heading.setForeground(NAVY);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 25f));
        JLabel description = new JLabel(subtitle);
        description.setForeground(MUTED);
        description.setFont(description.getFont().deriveFont(13f));
        description.setBorder(new EmptyBorder(5, 1, 0, 0));
        panel.add(heading);
        panel.add(description);
        return panel;
    }

    public static void styleTable(JTable table) {
        table.setRowHeight(36);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(BORDER);
        table.setFillsViewportHeight(true);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.getTableHeader().setFont(table.getFont().deriveFont(Font.BOLD, 12f));
        table.getTableHeader().setPreferredSize(new Dimension(0, 40));
        table.setFont(table.getFont().deriveFont(13f));
    }
}
