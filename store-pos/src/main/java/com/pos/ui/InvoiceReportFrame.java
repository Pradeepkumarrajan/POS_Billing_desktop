package com.pos.ui;

import com.pos.dao.InvoiceReportDao;
import com.pos.dao.InvoiceReportDao.InvoiceRow;
import com.pos.dao.InvoiceReportDao.Summary;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

import static javax.swing.WindowConstants.DISPOSE_ON_CLOSE;

public class InvoiceReportFrame extends JFrame {

    // ---------- theme (same as dashboard / billing / products) ----------
    private static final Color NAVY  = new Color(15, 29, 49);
    private static final Color NAVY2 = new Color(24, 43, 68);
    private static final Color TEAL  = new Color(0, 150, 143);
    private static final Color BG    = new Color(244, 247, 251);
    private static final Color TEXT  = new Color(34, 48, 68);
    private static final Color MUTED = new Color(113, 129, 149);
    private static final Color LINE  = new Color(229, 235, 242);
    private static final Color BLUE  = new Color(69, 112, 190);
    private static final Color GREEN = new Color(45, 135, 105);
    private static final Color AMBER = new Color(220, 147, 45);
    private static final Color RED   = new Color(200, 60, 60);

    private final InvoiceReportDao dao = new InvoiceReportDao();

    private final RoundField fromField = new RoundField("yyyy-MM-dd");
    private final RoundField toField = new RoundField("yyyy-MM-dd");
    private final RoundField invoiceField = new RoundField("e.g. INV-0001");
    private final RoundField cashierField = new RoundField("Cashier name");
    private final JComboBox<String> statusBox =
            new JComboBox<>(new String[]{"ALL", "PAID", "PARTIAL", "UNPAID"});

    private final JLabel countValue = new JLabel("0");
    private final JLabel salesValue = new JLabel("₹ 0.00");
    private final JLabel paidValue = new JLabel("₹ 0.00");
    private final JLabel balanceValue = new JLabel("₹ 0.00");

    private final JLabel periodLbl = new JLabel(" ");
    private final JLabel countLbl = new JLabel("0 invoices");
    private final JLabel messageLbl = new JLabel("Ready");

    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Invoice No", "Date & Time", "Cashier", "Subtotal", "Discount", "Tax",
                    "Total", "Paid", "Balance", "Payment", "Status"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };

    private final JTable table = new JTable(model) {
        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getRowCount() == 0) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(new Color(160, 172, 188));
                g2.setFont(ui(Font.BOLD, 16));
                String a = "No invoices found";
                g2.drawString(a, (getWidth() - g2.getFontMetrics().stringWidth(a)) / 2, getHeight() / 2 - 2);
                g2.setFont(ui(Font.PLAIN, 12));
                String b = "Try a different date range or filter";
                g2.drawString(b, (getWidth() - g2.getFontMetrics().stringWidth(b)) / 2, getHeight() / 2 + 20);
                g2.dispose();
            }
        }
    };

    private TableRowSorter<DefaultTableModel> sorter;
    private List<InvoiceRow> currentRows = List.of();

    public InvoiceReportFrame() {
        super("SmartPOS | Invoice Reports");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1280, 800);
        setMinimumSize(new Dimension(1100, 700));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG);
        setLayout(new BorderLayout());

        add(buildHeader(), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(18, 24, 10, 24));

        JPanel top = new JPanel(new BorderLayout(0, 14));
        top.setOpaque(false);
        top.add(buildFilters(), BorderLayout.NORTH);
        top.add(buildMetrics(), BorderLayout.CENTER);

        body.add(top, BorderLayout.NORTH);
        body.add(buildTableCard(), BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);

        add(buildBottom(), BorderLayout.SOUTH);

        setToday();
        loadReport();
    }

    // =====================================================================
    //  SMALL COMPONENTS
    // =====================================================================

    private static Font ui(int style, int size) {
        return new Font("Segoe UI", style, size);
    }

    private static JLabel lbl(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        return l;
    }

    private static class RoundedPanel extends JPanel {
        private final int radius;
        private final Color fill;

        RoundedPanel(int radius, Color fill, LayoutManager lm) {
            super(lm);
            this.radius = radius;
            this.fill = fill;
            setOpaque(false);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth() - 3, h = getHeight() - 4;
            g2.setColor(new Color(15, 29, 49, 10));
            g2.fillRoundRect(1, 3, w, h, radius, radius);
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, w, h, radius, radius);
            g2.setColor(new Color(224, 231, 239));
            g2.drawRoundRect(0, 0, w, h, radius, radius);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static class RoundField extends JTextField {
        private final String hint;
        private boolean focused;

        RoundField(String hint) {
            this.hint = hint;
            setOpaque(false);
            setBorder(new EmptyBorder(8, 12, 8, 12));
            setFont(ui(Font.PLAIN, 14));
            setForeground(TEXT);
            setCaretColor(TEAL);
            setPreferredSize(new Dimension(100, 40));
            setMinimumSize(new Dimension(80, 40));
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { focused = true; repaint(); }
                @Override public void focusLost(FocusEvent e) { focused = false; repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(247, 249, 252));
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            g2.setStroke(new BasicStroke(focused ? 2f : 1f));
            g2.setColor(focused ? TEAL : LINE);
            g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
            g2.dispose();
            super.paintComponent(g);
            if (getText().isEmpty()) {
                Graphics2D h = (Graphics2D) g.create();
                h.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                h.setColor(new Color(160, 172, 188));
                h.setFont(ui(Font.PLAIN, 13));
                FontMetrics fm = h.getFontMetrics();
                h.drawString(hint, getInsets().left, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                h.dispose();
            }
        }
    }

    private enum Kind { PRIMARY, SOFT }

    private static class AppButton extends JButton {
        private final Kind kind;
        private boolean hover;

        AppButton(String text, Kind kind) {
            super(text);
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setFocusable(false);
            setOpaque(false);
            setFont(ui(Font.BOLD, 13));
            setBorder(new EmptyBorder(10, 20, 10, 20));
            setForeground(kind == Kind.PRIMARY ? Color.WHITE : TEXT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        AppButton small() {
            setFont(ui(Font.BOLD, 11));
            setBorder(new EmptyBorder(6, 14, 6, 14));
            return this;
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (kind == Kind.PRIMARY) {
                g2.setColor(hover ? new Color(0, 128, 122) : TEAL);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            } else {
                g2.setColor(hover ? new Color(225, 243, 241) : new Color(240, 244, 249));
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g2.setColor(LINE);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // =====================================================================
    //  HEADER
    // =====================================================================

    private JPanel buildHeader() {
        JPanel header = new JPanel(new BorderLayout(16, 0));
        header.setBackground(NAVY);
        header.setBorder(new EmptyBorder(14, 24, 14, 24));

        JLabel mark = new JLabel("S", SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(TEAL);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        mark.setForeground(Color.WHITE);
        mark.setFont(ui(Font.BOLD, 22));
        mark.setPreferredSize(new Dimension(46, 46));

        JPanel markWrap = new JPanel(new GridBagLayout());
        markWrap.setOpaque(false);
        markWrap.add(mark);

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(lbl("SMARTPOS  /  SALES", ui(Font.BOLD, 10), new Color(119, 200, 190)));
        titles.add(Box.createVerticalStrut(3));
        titles.add(lbl("Invoice Reports", ui(Font.BOLD, 23), Color.WHITE));
        titles.add(Box.createVerticalStrut(2));
        titles.add(lbl("Review sales invoices, payment collection and outstanding balances",
                ui(Font.PLAIN, 12), new Color(190, 210, 228)));

        JPanel left = new JPanel(new BorderLayout(14, 0));
        left.setOpaque(false);
        left.add(markWrap, BorderLayout.WEST);
        left.add(titles, BorderLayout.CENTER);

        periodLbl.setFont(ui(Font.BOLD, 12));
        periodLbl.setForeground(new Color(190, 235, 228));
        JPanel periodChip = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(NAVY2);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        periodChip.setOpaque(false);
        periodChip.setBorder(new EmptyBorder(9, 16, 9, 16));
        periodChip.add(lbl("PERIOD", ui(Font.BOLD, 9), new Color(140, 175, 200)), BorderLayout.NORTH);
        periodChip.add(periodLbl, BorderLayout.CENTER);

        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        right.add(periodChip);

        header.add(left, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    // =====================================================================
    //  FILTERS
    // =====================================================================

    private JPanel buildFilters() {
        RoundedPanel card = new RoundedPanel(16, Color.WHITE, new BorderLayout(0, 12));
        card.setBorder(new EmptyBorder(14, 20, 18, 20));

        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        heading.add(lbl("FILTERS", ui(Font.BOLD, 11), MUTED), BorderLayout.WEST);

        AppButton today = new AppButton("Today", Kind.SOFT).small();
        AppButton week = new AppButton("This Week", Kind.SOFT).small();
        AppButton month = new AppButton("This Month", Kind.SOFT).small();
        today.addActionListener(e -> quickRange(LocalDate.now(), LocalDate.now()));
        week.addActionListener(e -> quickRange(
                LocalDate.now().with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)),
                LocalDate.now()));
        month.addActionListener(e -> quickRange(LocalDate.now().withDayOfMonth(1), LocalDate.now()));

        JPanel quick = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        quick.setOpaque(false);
        quick.add(lbl("Quick range:", ui(Font.PLAIN, 11), MUTED));
        quick.add(today);
        quick.add(week);
        quick.add(month);
        heading.add(quick, BorderLayout.EAST);

        statusBox.setFont(ui(Font.PLAIN, 14));
        statusBox.setBackground(Color.WHITE);
        statusBox.setFocusable(false);
        statusBox.setPreferredSize(new Dimension(120, 40));

        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.SOUTH;

        addField(row, gbc, 0, "From", fromField, 1.0);
        addField(row, gbc, 1, "To", toField, 1.0);
        addField(row, gbc, 2, "Invoice No", invoiceField, 1.3);
        addField(row, gbc, 3, "Cashier", cashierField, 1.2);
        addField(row, gbc, 4, "Payment", statusBox, 0.7);

        AppButton search = new AppButton("Search", Kind.PRIMARY);
        AppButton reset = new AppButton("Reset", Kind.SOFT);
        search.addActionListener(e -> loadReport());
        reset.addActionListener(e -> {
            setToday();
            invoiceField.setText("");
            cashierField.setText("");
            statusBox.setSelectedItem("ALL");
            loadReport();
        });

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(reset);
        buttons.add(search);

        gbc.gridx = 5;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        gbc.insets = new Insets(0, 4, 0, 0);
        row.add(buttons, gbc);

        card.add(heading, BorderLayout.NORTH);
        card.add(row, BorderLayout.CENTER);

        // Enter inside a filter field runs the search
        for (JTextField f : new JTextField[]{fromField, toField, invoiceField, cashierField}) {
            f.addActionListener(e -> loadReport());
        }
        return card;
    }

    private void addField(JPanel panel, GridBagConstraints gbc, int column,
                          String labelText, JComponent field, double weight) {
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setOpaque(false);
        p.add(lbl(labelText, ui(Font.BOLD, 12), TEXT), BorderLayout.NORTH);
        p.add(field, BorderLayout.CENTER);

        gbc.gridx = column;
        gbc.weightx = weight;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(0, 0, 0, 12);
        panel.add(p, gbc);
    }

    private void quickRange(LocalDate from, LocalDate to) {
        fromField.setText(from.toString());
        toField.setText(to.toString());
        loadReport();
    }

    // =====================================================================
    //  METRIC CARDS
    // =====================================================================

    private JPanel buildMetrics() {
        JPanel metrics = new JPanel(new GridLayout(1, 4, 16, 0));
        metrics.setOpaque(false);
        metrics.add(metric("INVOICES", countValue, "Filtered invoice count", TEAL, "#"));
        metrics.add(metric("SALES TOTAL", salesValue, "Invoice grand total", BLUE, "₹"));
        metrics.add(metric("AMOUNT COLLECTED", paidValue, "Payments recorded", GREEN, "+"));
        metrics.add(metric("OUTSTANDING", balanceValue, "Balance pending", AMBER, "!"));
        return metrics;
    }

    private JPanel metric(String title, JLabel value, String note, Color accent, String symbol) {
        RoundedPanel card = new RoundedPanel(16, Color.WHITE, new BorderLayout(14, 0));
        card.setBorder(new EmptyBorder(16, 18, 18, 18));

        RoundedPanel icon = new RoundedPanel(12,
                new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 28), new GridBagLayout());
        Dimension d = new Dimension(44, 44);
        icon.setPreferredSize(d);
        icon.setMinimumSize(d);
        JLabel glyph = new JLabel(symbol, SwingConstants.CENTER);
        glyph.setForeground(accent);
        glyph.setFont(ui(Font.BOLD, 18));
        icon.add(glyph);

        JPanel iconWrap = new JPanel(new GridBagLayout());
        iconWrap.setOpaque(false);
        iconWrap.add(icon);

        value.setFont(ui(Font.BOLD, 24));
        value.setForeground(TEXT);

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(lbl(title, ui(Font.BOLD, 10), MUTED));
        texts.add(Box.createVerticalStrut(7));
        texts.add(value);
        texts.add(Box.createVerticalStrut(4));
        texts.add(lbl(note, ui(Font.PLAIN, 11), new Color(148, 160, 176)));

        card.add(iconWrap, BorderLayout.WEST);
        card.add(texts, BorderLayout.CENTER);
        return card;
    }

    // =====================================================================
    //  TABLE
    // =====================================================================

    private static final Comparator<Object> NUMERIC = (a, b) -> toNumber(a).compareTo(toNumber(b));

    private static BigDecimal toNumber(Object o) {
        try {
            return new BigDecimal(String.valueOf(o).replaceAll("[^0-9.\\-]", ""));
        } catch (Exception ex) {
            return BigDecimal.ZERO;
        }
    }

    private JPanel buildTableCard() {
        RoundedPanel card = new RoundedPanel(16, Color.WHITE, new BorderLayout(0, 12));
        card.setBorder(new EmptyBorder(16, 20, 20, 20));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.add(lbl("Invoice List", ui(Font.BOLD, 18), TEXT));
        left.add(Box.createVerticalStrut(3));
        countLbl.setFont(ui(Font.PLAIN, 12));
        countLbl.setForeground(MUTED);
        left.add(countLbl);

        head.add(left, BorderLayout.WEST);
        head.add(lbl("Click a column to sort   |   Double-click a row for details",
                ui(Font.PLAIN, 11), new Color(148, 160, 176)), BorderLayout.EAST);

        table.setFont(ui(Font.PLAIN, 13));
        table.setForeground(TEXT);
        table.setBackground(Color.WHITE);
        table.setRowHeight(40);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setSelectionBackground(new Color(225, 243, 241));
        table.setSelectionForeground(TEXT);
        table.setFillsViewportHeight(true);
        table.setFocusable(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, new CellRenderer());

        JTableHeader th = table.getTableHeader();
        th.setPreferredSize(new Dimension(0, 38));
        th.setReorderingAllowed(false);
        th.setDefaultRenderer(new HeaderRenderer());

        sorter = new TableRowSorter<>(model);
        for (int c = 3; c <= 8; c++) sorter.setComparator(c, NUMERIC);
        table.setRowSorter(sorter);

        int[] widths = {130, 140, 110, 95, 90, 85, 100, 95, 95, 105, 95};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        table.getColumnModel().getColumn(10).setCellRenderer(new StatusRenderer());

        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.getSelectedRow() >= 0) viewSelected();
            }
        });

        JScrollPane sp = new JScrollPane(table);
        sp.setBorder(BorderFactory.createLineBorder(LINE));
        sp.getViewport().setBackground(Color.WHITE);
        sp.getVerticalScrollBar().setUnitIncrement(18);
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(9, 0));

        card.add(head, BorderLayout.NORTH);
        card.add(sp, BorderLayout.CENTER);
        return card;
    }

    private static int alignFor(int col) {
        return col >= 3 && col <= 8 ? SwingConstants.RIGHT : SwingConstants.LEFT;
    }

    private static class HeaderRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, v == null ? "" : v.toString().toUpperCase(), false, false, row, col);
            setHorizontalAlignment(alignFor(col));
            setBackground(new Color(247, 249, 252));
            setForeground(MUTED);
            setFont(ui(Font.BOLD, 10));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, LINE),
                    new EmptyBorder(0, 12, 0, 12)));
            return this;
        }
    }

    private static class CellRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                                                                 boolean focused, int row, int column) {
            super.getTableCellRendererComponent(t, value, false, false, row, column);

            setHorizontalAlignment(alignFor(column));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(238, 242, 247)),
                    new EmptyBorder(0, 12, 0, 12)));
            setBackground(selected ? new Color(225, 243, 241)
                    : row % 2 == 0 ? Color.WHITE : new Color(250, 251, 253));
            setForeground(TEXT);
            setFont(ui(Font.PLAIN, 13));

            switch (column) {
                case 0 -> { setFont(ui(Font.BOLD, 13)); setForeground(new Color(0, 120, 114)); }
                case 1 -> setForeground(MUTED);
                case 6 -> setFont(ui(Font.BOLD, 13));
                case 7 -> setForeground(GREEN);
                case 8 -> {
                    boolean due = toNumber(value).signum() > 0;
                    setForeground(due ? RED : MUTED);
                    setFont(ui(Font.BOLD, 13));
                }
                default -> { }
            }
            return this;
        }
    }

    /** Draws PAID / PARTIAL / UNPAID as a coloured pill. */
    private static class StatusRenderer extends DefaultTableCellRenderer {
        private String text = "";
        private Color pillBg = LINE, pillFg = TEXT, rowBg = Color.WHITE;

        @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                                                                 boolean focused, int row, int column) {
            super.getTableCellRendererComponent(t, "", false, false, row, column);
            text = value == null ? "" : value.toString();
            rowBg = selected ? new Color(225, 243, 241)
                    : row % 2 == 0 ? Color.WHITE : new Color(250, 251, 253);
            switch (text) {
                case "PAID" -> { pillBg = new Color(45, 135, 105, 32); pillFg = new Color(30, 120, 80); }
                case "UNPAID" -> { pillBg = new Color(200, 60, 60, 30); pillFg = new Color(190, 50, 50); }
                default -> { pillBg = new Color(220, 147, 45, 40); pillFg = new Color(190, 110, 15); }
            }
            return this;
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(rowBg);
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setColor(new Color(238, 242, 247));
            g2.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);

            g2.setFont(ui(Font.BOLD, 10));
            FontMetrics fm = g2.getFontMetrics();
            int w = fm.stringWidth(text) + 22, h = 22;
            int x = 12, y = (getHeight() - h) / 2;
            g2.setColor(pillBg);
            g2.fillRoundRect(x, y, w, h, h, h);
            g2.setColor(pillFg);
            g2.drawString(text, x + 11, y + (h + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }
    }

    // =====================================================================
    //  BOTTOM BAR
    // =====================================================================

    private JPanel buildBottom() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Color.WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE),
                new EmptyBorder(10, 24, 10, 24)));

        messageLbl.setFont(ui(Font.BOLD, 12));
        messageLbl.setForeground(MUTED);

        AppButton view = new AppButton("View Invoice Details", Kind.SOFT);
        view.addActionListener(e -> viewSelected());
        AppButton print = new AppButton("Print Report", Kind.PRIMARY);
        print.addActionListener(e -> printTable());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(view);
        buttons.add(print);

        p.add(messageLbl, BorderLayout.WEST);
        p.add(buttons, BorderLayout.EAST);
        return p;
    }

    private void message(String text, Color color) {
        messageLbl.setText(text);
        messageLbl.setForeground(color);
    }

    // =====================================================================
    //  DATA
    // =====================================================================

    private void setToday() {
        String today = LocalDate.now().toString();
        fromField.setText(today);
        toField.setText(today);
    }

    private void loadReport() {
        try {
            LocalDate from = LocalDate.parse(fromField.getText().trim());
            LocalDate to = LocalDate.parse(toField.getText().trim());

            if (to.isBefore(from)) {
                message("To date must be on or after From date", RED);
                JOptionPane.showMessageDialog(this, "To date must be on or after From date.");
                return;
            }

            currentRows = dao.search(from, to,
                    invoiceField.getText().trim(),
                    cashierField.getText().trim(),
                    (String) statusBox.getSelectedItem());

            model.setRowCount(0);
            DateTimeFormatter dt = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");

            for (InvoiceRow r : currentRows) {
                model.addRow(new Object[]{
                        r.invoiceNo(),
                        Instant.ofEpochMilli(r.createdAt()).atZone(ZoneId.systemDefault()).format(dt),
                        r.cashier(),
                        money(r.subtotal()),
                        money(r.discount()),
                        money(r.tax()),
                        money(r.grandTotal()),
                        money(r.paid()),
                        money(r.balance()),
                        r.paymentModes(),
                        r.status()
                });
            }

            Summary s = dao.summarize(currentRows);
            countValue.setText(String.valueOf(s.count()));
            salesValue.setText(money(s.sales()));
            paidValue.setText(money(s.paid()));
            balanceValue.setText(money(s.balance()));

            periodLbl.setText(from.format(DateTimeFormatter.ofPattern("dd MMM yyyy"))
                    + "  to  " + to.format(DateTimeFormatter.ofPattern("dd MMM yyyy")));
            countLbl.setText(s.count() + (s.count() == 1 ? " invoice" : " invoices"));
            message("Report loaded: " + s.count() + " invoice(s)", TEAL);

        } catch (Exception ex) {
            message("Invalid date. Use yyyy-MM-dd", RED);
            JOptionPane.showMessageDialog(this,
                    "Invalid date. Use yyyy-MM-dd.\n" + ex.getMessage(),
                    "Report", JOptionPane.WARNING_MESSAGE);
        }
    }

    private String money(BigDecimal n) {
        return "₹ " + n.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    // =====================================================================
    //  INVOICE DETAILS
    // =====================================================================

    private void viewSelected() {
        int row = table.getSelectedRow();
        if (row < 0) {
            message("Select an invoice first", RED);
            JOptionPane.showMessageDialog(this, "Select an invoice first.");
            return;
        }
        InvoiceRow r = currentRows.get(table.convertRowIndexToModel(row));
        showDetails(r);
    }

    private void showDetails(InvoiceRow r) {
        JDialog d = new JDialog(this, "Invoice Details", true);
        d.setLayout(new BorderLayout());
        d.getContentPane().setBackground(BG);

        JPanel head = new JPanel(new BorderLayout());
        head.setBackground(NAVY);
        head.setBorder(new EmptyBorder(16, 22, 16, 22));
        JPanel ht = new JPanel();
        ht.setOpaque(false);
        ht.setLayout(new BoxLayout(ht, BoxLayout.Y_AXIS));
        ht.add(lbl("INVOICE", ui(Font.BOLD, 10), new Color(119, 200, 190)));
        ht.add(Box.createVerticalStrut(3));
        ht.add(lbl(r.invoiceNo(), ui(Font.BOLD, 20), Color.WHITE));
        head.add(ht, BorderLayout.WEST);
        head.add(lbl(r.status(), ui(Font.BOLD, 13),
                "PAID".equals(r.status()) ? new Color(120, 235, 190)
                        : "UNPAID".equals(r.status()) ? new Color(255, 150, 150) : new Color(255, 200, 120)),
                BorderLayout.EAST);

        JPanel rows = new JPanel(new GridLayout(0, 2, 20, 0));
        rows.setBackground(Color.WHITE);
        rows.setBorder(new EmptyBorder(14, 22, 14, 22));
        DateTimeFormatter dt = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");
        addDetail(rows, "Date & Time",
                Instant.ofEpochMilli(r.createdAt()).atZone(ZoneId.systemDefault()).format(dt), false);
        addDetail(rows, "Cashier", String.valueOf(r.cashier()), false);
        addDetail(rows, "Payment mode", String.valueOf(r.paymentModes()), false);
        addDetail(rows, "Subtotal", money(r.subtotal()), false);
        addDetail(rows, "Discount", money(r.discount()), false);
        addDetail(rows, "Tax", money(r.tax()), false);
        addDetail(rows, "Grand Total", money(r.grandTotal()), true);
        addDetail(rows, "Paid", money(r.paid()), false);
        addDetail(rows, "Balance", money(r.balance()), r.balance().signum() > 0);

        AppButton close = new AppButton("Close", Kind.PRIMARY);
        close.addActionListener(e -> d.dispose());
        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0));
        foot.setBackground(BG);
        foot.setBorder(new EmptyBorder(12, 22, 14, 22));
        foot.add(close);

        d.add(head, BorderLayout.NORTH);
        d.add(rows, BorderLayout.CENTER);
        d.add(foot, BorderLayout.SOUTH);
        d.setSize(480, 470);
        d.setLocationRelativeTo(this);
        d.setVisible(true);
    }

    private void addDetail(JPanel p, String name, String value, boolean strong) {
        p.add(lbl(name, ui(Font.PLAIN, 13), MUTED));
        JLabel v = lbl(value, ui(strong ? Font.BOLD : Font.PLAIN, 14), strong ? new Color(0, 120, 114) : TEXT);
        v.setHorizontalAlignment(SwingConstants.RIGHT);
        v.setBorder(new EmptyBorder(11, 0, 11, 0));
        p.add(v);
    }

    // =====================================================================
    //  PRINT
    // =====================================================================

    private void printTable() {

        if (table.getRowCount() == 0) {
            JOptionPane.showMessageDialog(this,
                    "No invoices to print for the selected filters.",
                    "Print Report", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        try {
            // rows exactly in the order the user sees on screen (sorted / filtered)
            List<String[]> data = new ArrayList<>();
            BigDecimal[] sums = new BigDecimal[model.getColumnCount()];
            Arrays.fill(sums, BigDecimal.ZERO);

            for (int i = 0; i < table.getRowCount(); i++) {
                int mi = table.convertRowIndexToModel(i);
                String[] r = new String[model.getColumnCount()];
                for (int c = 0; c < r.length; c++) {
                    Object v = model.getValueAt(mi, c);
                    r[c] = v == null ? "" : v.toString().replace("₹ ", "");
                    if (c >= 3 && c <= 8) {
                        try {
                            sums[c] = sums[c].add(new BigDecimal(r[c]));
                        } catch (NumberFormatException ignored) {
                        }
                    }
                }
                data.add(r);
            }

            // totals row
            String[] totals = new String[model.getColumnCount()];
            Arrays.fill(totals, "");
            totals[0] = "TOTAL  (" + data.size() + " invoices)";
            for (int c = 3; c <= 8; c++) {
                totals[c] = sums[c].setScale(2, RoundingMode.HALF_UP).toPlainString();
            }
            data.add(totals);

            String[] heads = {"INVOICE NO", "DATE & TIME", "CASHIER", "SUBTOTAL", "DISCOUNT",
                    "TAX", "TOTAL", "PAID", "BALANCE", "PAYMENT", "STATUS"};

            String period = "Period: " + fromField.getText().trim() + "  to  " + toField.getText().trim()
                    + "     |     Invoice: " + (invoiceField.getText().trim().isEmpty() ? "All" : invoiceField.getText().trim())
                    + "     |     Cashier: " + (cashierField.getText().trim().isEmpty() ? "All" : cashierField.getText().trim())
                    + "     |     Payment: " + statusBox.getSelectedItem();

            String[] sumLabels = {"INVOICES", "SALES TOTAL", "AMOUNT COLLECTED", "OUTSTANDING"};
            String[] sumValues = {
                    countValue.getText(),
                    salesValue.getText().replace("₹ ", "Rs. "),
                    paidValue.getText().replace("₹ ", "Rs. "),
                    balanceValue.getText().replace("₹ ", "Rs. ")
            };

            PrinterJob job = PrinterJob.getPrinterJob();
            job.setJobName("SmartPOS - Invoice Report");

            PageFormat pf = job.defaultPage();
            pf.setOrientation(PageFormat.LANDSCAPE);
            Paper paper = pf.getPaper();
            double m = 28;
            paper.setImageableArea(m, m, paper.getWidth() - 2 * m, paper.getHeight() - 2 * m);
            pf.setPaper(paper);
            pf = job.validatePage(pf);

            job.setPrintable(new ReportPrintable(heads, data, period, sumLabels, sumValues), pf);

            if (job.printDialog()) {
                job.print();
            }

        } catch (PrinterException ex) {
            JOptionPane.showMessageDialog(this,
                    "Unable to print report: " + ex.getMessage(),
                    "Print Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    /** Prints the report: header + summary on page 1, repeated column header, totals row, page numbers. */
    private static class ReportPrintable implements Printable {

        private static final double[] WEIGHTS = {1.35, 1.4, 1.0, 0.9, 0.9, 0.8, 0.95, 0.9, 0.9, 1.0, 0.8};
        private static final Color P_TEAL = new Color(0, 130, 124);
        private static final Color P_GRAY = new Color(110, 120, 135);
        private static final Color P_LINE = new Color(205, 212, 222);

        private final String[] heads;
        private final List<String[]> rows;
        private final String period;
        private final String[] sumLabels, sumValues;
        private final String generated =
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"));

        ReportPrintable(String[] heads, List<String[]> rows, String period,
                        String[] sumLabels, String[] sumValues) {
            this.heads = heads;
            this.rows = rows;
            this.period = period;
            this.sumLabels = sumLabels;
            this.sumValues = sumValues;
        }

        @Override
        public int print(Graphics g, PageFormat pf, int pageIndex) {

            double w = pf.getImageableWidth(), h = pf.getImageableHeight();
            final double rowH = 19, headH = 22, footerH = 26, firstTop = 128, nextTop = 30;

            int perFirst = Math.max(1, (int) ((h - firstTop - headH - footerH) / rowH));
            int perNext = Math.max(1, (int) ((h - nextTop - headH - footerH) / rowH));
            int total = rows.size();
            int pages = total <= perFirst ? 1 : 1 + (int) Math.ceil((total - perFirst) / (double) perNext);
            if (pageIndex >= pages) return NO_SUCH_PAGE;

            int start = pageIndex == 0 ? 0 : perFirst + (pageIndex - 1) * perNext;
            int end = Math.min(total, start + (pageIndex == 0 ? perFirst : perNext));

            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(pf.getImageableX(), pf.getImageableY());
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            // column positions
            double sumW = 0;
            for (double x : WEIGHTS) sumW += x;
            double[] colX = new double[WEIGHTS.length + 1];
            for (int i = 0; i < WEIGHTS.length; i++) colX[i + 1] = colX[i] + w * WEIGHTS[i] / sumW;

            double top;

            if (pageIndex == 0) {
                g2.setFont(new Font("SansSerif", Font.BOLD, 11));
                g2.setColor(P_TEAL);
                g2.drawString("SmartPOS", 0, 12);

                g2.setFont(new Font("SansSerif", Font.PLAIN, 8));
                g2.setColor(P_GRAY);
                String gen = "Generated: " + generated;
                g2.drawString(gen, (float) (w - g2.getFontMetrics().stringWidth(gen)), 12);

                g2.setFont(new Font("SansSerif", Font.BOLD, 20));
                g2.setColor(new Color(25, 35, 50));
                g2.drawString("Invoice Report", 0, 38);

                g2.setFont(new Font("SansSerif", Font.PLAIN, 9));
                g2.setColor(P_GRAY);
                g2.drawString(fit(period, g2.getFontMetrics(), w), 0, 54);

                // summary boxes
                double gap = 10, bw = (w - gap * 3) / 4, by = 66, bh = 46;
                for (int i = 0; i < 4; i++) {
                    double bx = i * (bw + gap);
                    g2.setColor(new Color(247, 249, 252));
                    g2.fillRoundRect((int) bx, (int) by, (int) bw, (int) bh, 10, 10);
                    g2.setColor(P_LINE);
                    g2.drawRoundRect((int) bx, (int) by, (int) bw, (int) bh, 10, 10);
                    g2.setColor(P_TEAL);
                    g2.fillRect((int) bx, (int) by + 8, 3, (int) bh - 16);

                    g2.setFont(new Font("SansSerif", Font.BOLD, 7));
                    g2.setColor(P_GRAY);
                    g2.drawString(sumLabels[i], (float) bx + 12, (float) by + 16);
                    g2.setFont(new Font("SansSerif", Font.BOLD, 14));
                    g2.setColor(new Color(25, 35, 50));
                    g2.drawString(sumValues[i], (float) bx + 12, (float) by + 36);
                }
                top = firstTop;
            } else {
                g2.setFont(new Font("SansSerif", Font.BOLD, 10));
                g2.setColor(new Color(25, 35, 50));
                g2.drawString("SmartPOS  -  Invoice Report (continued)", 0, 14);
                g2.setColor(P_LINE);
                g2.drawLine(0, 22, (int) w, 22);
                top = nextTop;
            }

            // table header
            g2.setColor(new Color(236, 240, 245));
            g2.fillRect(0, (int) top, (int) w, (int) headH);
            g2.setColor(new Color(150, 160, 175));
            g2.drawLine(0, (int) (top + headH), (int) w, (int) (top + headH));

            g2.setFont(new Font("SansSerif", Font.BOLD, 7));
            g2.setColor(new Color(70, 82, 100));
            drawRow(g2, heads, colX, top, headH);

            // body rows
            Font plain = new Font("SansSerif", Font.PLAIN, 8);
            Font bold = new Font("SansSerif", Font.BOLD, 8);

            for (int i = start; i < end; i++) {
                double y = top + headH + (i - start) * rowH;
                boolean isTotal = i == total - 1;

                if (isTotal) {
                    g2.setColor(new Color(225, 243, 241));
                    g2.fillRect(0, (int) y, (int) w, (int) rowH);
                    g2.setColor(new Color(90, 110, 130));
                    g2.drawLine(0, (int) y, (int) w, (int) y);
                } else {
                    if (i % 2 == 1) {
                        g2.setColor(new Color(248, 250, 252));
                        g2.fillRect(0, (int) y, (int) w, (int) rowH);
                    }
                    g2.setColor(new Color(232, 236, 242));
                    g2.drawLine(0, (int) (y + rowH), (int) w, (int) (y + rowH));
                }

                g2.setColor(new Color(30, 40, 55));
                g2.setFont(isTotal ? bold : plain);
                drawRow(g2, rows.get(i), colX, y, rowH);

                // status column in bold + colour for normal rows
                if (!isTotal) {
                    g2.setFont(bold);
                    String st = rows.get(i)[rows.get(i).length - 1];
                    g2.setColor("PAID".equals(st) ? new Color(30, 120, 80)
                            : "UNPAID".equals(st) ? new Color(190, 55, 55) : new Color(190, 120, 20));
                    int last = heads.length - 1;
                    drawCell(g2, st, colX[last], colX[last + 1], y, rowH, false);
                }
            }

            // bottom line of the table on this page
            double tableBottom = top + headH + (end - start) * rowH;
            g2.setColor(new Color(150, 160, 175));
            g2.drawLine(0, (int) tableBottom, (int) w, (int) tableBottom);

            // footer
            g2.setColor(P_LINE);
            g2.drawLine(0, (int) (h - footerH + 8), (int) w, (int) (h - footerH + 8));
            g2.setFont(new Font("SansSerif", Font.PLAIN, 8));
            g2.setColor(P_GRAY);
            g2.drawString("SmartPOS  |  Invoice Report  |  Amounts in Rs.", 0, (float) (h - 6));
            String pg = "Page " + (pageIndex + 1) + " of " + pages;
            g2.drawString(pg, (float) (w - g2.getFontMetrics().stringWidth(pg)), (float) (h - 6));

            g2.dispose();
            return PAGE_EXISTS;
        }

        /** Draws one row of cells; the totals label spans the first three columns. */
        private void drawRow(Graphics2D g2, String[] cells, double[] colX, double y, double rowH) {
            boolean spanLabel = cells[0].startsWith("TOTAL") && cells[1].isEmpty() && cells[2].isEmpty();
            for (int c = 0; c < cells.length; c++) {
                if (spanLabel && c == 0) {
                    drawCell(g2, cells[0], colX[0], colX[3], y, rowH, false);
                    continue;
                }
                if (spanLabel && (c == 1 || c == 2)) continue;
                drawCell(g2, cells[c], colX[c], colX[c + 1], y, rowH, c >= 3 && c <= 8);
            }
        }

        private void drawCell(Graphics2D g2, String s, double x1, double x2,
                              double y, double rowH, boolean right) {
            FontMetrics fm = g2.getFontMetrics();
            double pad = 5;
            String text = fit(s, fm, x2 - x1 - pad * 2);
            float base = (float) (y + (rowH + fm.getAscent() - fm.getDescent()) / 2.0);
            float x = right ? (float) (x2 - pad - fm.stringWidth(text)) : (float) (x1 + pad);
            g2.drawString(text, x, base);
        }

        private static String fit(String s, FontMetrics fm, double max) {
            if (s == null) return "";
            if (fm.stringWidth(s) <= max) return s;
            String e = "...";
            while (s.length() > 1 && fm.stringWidth(s + e) > max) s = s.substring(0, s.length() - 1);
            return s + e;
        }
    }
}