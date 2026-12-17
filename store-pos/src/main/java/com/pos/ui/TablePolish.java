package com.pos.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.*;
import java.awt.*;
import java.util.Set;

/**
 * One consistent table look for every screen: left-aligned small-caps headers, amounts and
 * quantities right-aligned, roomy rows. Screens with their own custom renderers are left alone.
 */
public final class TablePolish {
    private static final Color HEADER_BG = new Color(237, 242, 247);
    private static final Color HEADER_FG = new Color(71, 85, 105);
    private static final Set<String> NUMERIC_WORDS = Set.of(
            "AMOUNT", "TOTAL", "PRICE", "RATE", "QTY", "QUANTITY", "BALANCE", "VALUE", "STOCK", "LIMIT",
            "DISCOUNT", "GST", "TAX", "SUBTOTAL", "COLLECTED", "SALES", "BILLS", "PAID", "PURCHASED",
            "RETURNED", "CHALLANS", "COUNT", "NOS", "ITEMS", "SECONDARY", "PRIMARY", "OUTSTANDING", "CREDIT",
            "REFUND AMOUNT", "AVG", "ENTRIES", "ROUND");
    private static final Set<String> TEXT_WORDS = Set.of(
            "METHOD", "MODE", "STATUS", "NAME", "DATE", "PHONE", "REASON", "TYPE", "BY", "LAST PURCHASE", "TIME");

    private TablePolish() {}

    /** Walks a window and polishes every table found. Safe to call more than once. */
    public static void polishAll(Container root) {
        for (Component c : root.getComponents()) {
            if (c instanceof JTable t) apply(t);
            if (c instanceof Container inner) polishAll(inner);
        }
    }

    public static boolean isNumericHeader(String header) {
        if (header == null) return false;
        String h = header.toUpperCase();
        if (h.endsWith(" NO")) return false;
        for (String w : TEXT_WORDS) if (h.contains(w) && !h.contains("QTY") && !h.contains("TOTAL") && !h.contains("AMOUNT")) return false;
        for (String w : NUMERIC_WORDS) if (h.contains(w)) return true;
        return false;
    }

    public static void apply(JTable table) {
        if (table.getClientProperty("prixo.polished") == Boolean.TRUE && table.getColumnCount() == (int) table.getClientProperty("prixo.cols")) return;
        table.putClientProperty("prixo.polished", Boolean.TRUE);
        table.putClientProperty("prixo.cols", table.getColumnCount());

        JTableHeader header = table.getTableHeader();
        if (header != null && isDefaultHeader(header.getDefaultRenderer())) {
            header.setDefaultRenderer(new HeaderRenderer(table));
            header.setPreferredSize(new Dimension(0, 40));
            header.setReorderingAllowed(false);
        }
        TableColumnModel cols = table.getColumnModel();
        for (int i = 0; i < cols.getColumnCount(); i++) {
            TableColumn col = cols.getColumn(i);
            if (col.getCellRenderer() != null) continue;
            if (!isDefaultCell(table.getDefaultRenderer(table.getColumnClass(i)))) continue;
            col.setCellRenderer(new CellRenderer(isNumericHeader(String.valueOf(col.getHeaderValue()))));
        }
        if (table.getRowHeight() < 34) table.setRowHeight(36);
    }

    private static boolean isDefaultHeader(TableCellRenderer r) {
        String n = r.getClass().getName();
        return n.startsWith("com.formdev.flatlaf") || n.startsWith("javax.swing.table") || n.contains("sun.swing");
    }

    private static boolean isDefaultCell(TableCellRenderer r) {
        String n = r.getClass().getName();
        return n.startsWith("javax.swing.JTable") || n.startsWith("javax.swing.table.DefaultTableCellRenderer")
                || n.startsWith("com.formdev.flatlaf");
    }

    private static final class HeaderRenderer extends DefaultTableCellRenderer {
        private final JTable table;

        HeaderRenderer(JTable table) { this.table = table; }

        @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean sel,
                boolean focus, int row, int column) {
            super.getTableCellRendererComponent(t, value == null ? "" : String.valueOf(value).toUpperCase(),
                    false, false, row, column);
            boolean right = isNumericHeader(String.valueOf(value));
            setHorizontalAlignment(right ? SwingConstants.RIGHT : SwingConstants.LEFT);
            setBackground(HEADER_BG);
            setForeground(HEADER_FG);
            setFont(table.getFont().deriveFont(Font.BOLD, 11f));
            setBorder(new EmptyBorder(0, 12, 0, 12));
            return this;
        }
    }

    private static final class CellRenderer extends DefaultTableCellRenderer {
        private final boolean right;

        CellRenderer(boolean right) { this.right = right; }

        @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean sel,
                boolean focus, int row, int column) {
            super.getTableCellRendererComponent(t, value, sel, false, row, column);
            setHorizontalAlignment(right ? SwingConstants.RIGHT : SwingConstants.LEFT);
            setBorder(new EmptyBorder(0, 12, 0, 12));
            return this;
        }
    }
}
