package com.pos.ui;

import com.pos.dao.InvoiceReportDao;
import com.pos.dao.InvoiceReportDao.InvoiceRow;
import com.pos.dao.InvoiceReportDao.Summary;
import com.pos.security.Permission;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableColumnModel;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.prefs.Preferences;

import static javax.swing.WindowConstants.DISPOSE_ON_CLOSE;

public class InvoiceReportFrame extends JFrame {

    // ---------- theme ----------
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

    private static final Preferences PREFS = Preferences.userNodeForPackage(InvoiceReportFrame.class);
    private static final DateTimeFormatter D_DATE = DateTimeFormatter.ofPattern("dd-MM-yyyy");
    private static final DateTimeFormatter D_TIME = DateTimeFormatter.ofPattern("HH:mm");

    /** Every column the report can show. */
    private enum Col {
        INVOICE("Invoice No", false, true),
        DATE("Date", false, true),
        TIME("Time", false, false),
        CUSTOMER("Customer", false, true),
        MOBILE("Mobile", false, true),
        CASHIER("Cashier", false, false),
        ITEMS("Items", true, false),
        SUBTOTAL("Subtotal", true, false),
        DISCOUNT("Discount", true, false),
        TAX("Tax", true, false),
        TOTAL("Total", true, true),
        PAID("Paid", true, true),
        BALANCE("Balance", true, true),
        PAYMENT("Payment Mode", false, true),
        STATUS("Status", false, true);

        final String label;
        final boolean numeric;
        final boolean defaultOn;

        Col(String label, boolean numeric, boolean defaultOn) {
            this.label = label;
            this.numeric = numeric;
            this.defaultOn = defaultOn;
        }
    }

    private final InvoiceReportDao dao = new InvoiceReportDao();

    private final RoundField fromField = new RoundField("yyyy-MM-dd");
    private final RoundField toField = new RoundField("yyyy-MM-dd");
    private final RoundField invoiceField = new RoundField("e.g. BR1-C1-000001");
    private final RoundField customerField = new RoundField("Name or mobile");
    private final RoundField cashierField = new RoundField("Cashier name");
    private final JComboBox<String> statusBox =
            new JComboBox<>(new String[]{"ALL", "PAID", "PARTIAL", "UNPAID"});

    private final JLabel countValue = new JLabel("0");
    private final JLabel salesValue = new JLabel("₹ 0.00");
    private final JLabel paidValue = new JLabel("₹ 0.00");
    private final JLabel balanceValue = new JLabel("₹ 0.00");

    private final JLabel periodLbl = new JLabel(" ");
    private final JLabel countLbl = new JLabel("0 invoices");
    private final JLabel columnsLbl = new JLabel(" ");
    private final JLabel messageLbl = new JLabel("Ready");

    // ---------- report settings (remembered between runs) ----------
    private final Set<Col> shown = EnumSet.noneOf(Col.class);
    private boolean landscape = true;
    private int fontSizeIdx = 1;                 // 0 small, 1 medium, 2 large
    private String reportTitle = "Invoice Report";
    private boolean optSummary = true, optTotals = true, optFilters = true;

    private List<Col> tableCols = new ArrayList<>();
    private List<InvoiceRow> currentRows = List.of();

    private final DefaultTableModel model = new DefaultTableModel() {
        @Override public boolean isCellEditable(int r, int c) { return false; }
        @Override public Class<?> getColumnClass(int c) {
            if (c < 0 || c >= tableCols.size()) return Object.class;
            Col col = tableCols.get(c);
            return col == Col.ITEMS ? Integer.class : col.numeric ? BigDecimal.class : String.class;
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

    public InvoiceReportFrame() {
        super("Prixo Billing | Invoice Reports");
        loadSettings();
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1300, 810);
        setMinimumSize(new Dimension(1120, 700));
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
    //  SETTINGS
    // =====================================================================

    private void loadSettings() {
        shown.clear();
        String saved = PREFS.get("cols", null);
        if (saved != null) {
            for (String s : saved.split(",")) {
                try { shown.add(Col.valueOf(s.trim())); } catch (IllegalArgumentException ignored) { }
            }
        }
        if (shown.isEmpty()) for (Col c : Col.values()) if (c.defaultOn) shown.add(c);
        landscape = PREFS.getBoolean("landscape", true);
        fontSizeIdx = Math.max(0, Math.min(2, PREFS.getInt("fontSize", 1)));
        reportTitle = PREFS.get("title", "Invoice Report");
        optSummary = PREFS.getBoolean("summary", true);
        optTotals = PREFS.getBoolean("totals", true);
        optFilters = PREFS.getBoolean("filters", true);
    }

    private void saveSettings() {
        StringBuilder sb = new StringBuilder();
        for (Col c : visible()) sb.append(sb.length() == 0 ? "" : ",").append(c.name());
        PREFS.put("cols", sb.toString());
        PREFS.putBoolean("landscape", landscape);
        PREFS.putInt("fontSize", fontSizeIdx);
        PREFS.put("title", reportTitle);
        PREFS.putBoolean("summary", optSummary);
        PREFS.putBoolean("totals", optTotals);
        PREFS.putBoolean("filters", optFilters);
    }

    private List<Col> visible() {
        List<Col> list = new ArrayList<>();
        for (Col c : Col.values()) if (shown.contains(c)) list.add(c);
        return list;
    }

    // =====================================================================
    //  SMALL COMPONENTS
    // =====================================================================

    private static Font ui(int style, int size) { return new Font("Segoe UI", style, size); }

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
    //  HEADER / FILTERS / METRICS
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
        titles.add(lbl("PRIXO BILLING  /  SALES", ui(Font.BOLD, 10), new Color(119, 200, 190)));
        titles.add(Box.createVerticalStrut(3));
        titles.add(lbl("Invoice Reports", ui(Font.BOLD, 23), Color.WHITE));
        titles.add(Box.createVerticalStrut(2));
        titles.add(lbl("Customer-wise invoices, payments and balances  |  choose your own columns and print layout",
                ui(Font.PLAIN, 12), new Color(190, 210, 228)));

        JPanel left = new JPanel(new BorderLayout(14, 0));
        left.setOpaque(false);
        left.add(markWrap, BorderLayout.WEST);
        left.add(titles, BorderLayout.CENTER);

        periodLbl.setFont(ui(Font.BOLD, 12));
        periodLbl.setForeground(new Color(190, 235, 228));
        JPanel chip = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(NAVY2);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        chip.setOpaque(false);
        chip.setBorder(new EmptyBorder(9, 16, 9, 16));
        chip.add(lbl("PERIOD", ui(Font.BOLD, 9), new Color(140, 175, 200)), BorderLayout.NORTH);
        chip.add(periodLbl, BorderLayout.CENTER);
        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        right.add(chip);

        header.add(left, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        return header;
    }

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
                LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)), LocalDate.now()));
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
        statusBox.setPreferredSize(new Dimension(110, 40));

        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);
        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.anchor = GridBagConstraints.SOUTH;

        addField(row, gbc, 0, "From", fromField, 0.9);
        addField(row, gbc, 1, "To", toField, 0.9);
        addField(row, gbc, 2, "Invoice No", invoiceField, 1.3);
        addField(row, gbc, 3, "Customer", customerField, 1.4);
        addField(row, gbc, 4, "Cashier", cashierField, 1.0);
        addField(row, gbc, 5, "Payment", statusBox, 0.6);

        AppButton search = new AppButton("Search", Kind.PRIMARY);
        AppButton reset = new AppButton("Reset", Kind.SOFT);
        search.addActionListener(e -> loadReport());
        reset.addActionListener(e -> {
            setToday();
            invoiceField.setText("");
            customerField.setText("");
            cashierField.setText("");
            statusBox.setSelectedItem("ALL");
            loadReport();
        });
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(reset);
        buttons.add(search);

        gbc.gridx = 6;
        gbc.weightx = 0;
        gbc.fill = GridBagConstraints.NONE;
        gbc.insets = new Insets(0, 4, 0, 0);
        row.add(buttons, gbc);

        card.add(heading, BorderLayout.NORTH);
        card.add(row, BorderLayout.CENTER);

        for (JTextField f : new JTextField[]{fromField, toField, invoiceField, customerField, cashierField}) {
            f.addActionListener(e -> loadReport());
        }
        return card;
    }

    private void addField(JPanel panel, GridBagConstraints gbc, int column, String label,
                          JComponent field, double weight) {
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setOpaque(false);
        p.add(lbl(label, ui(Font.BOLD, 12), TEXT), BorderLayout.NORTH);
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
        icon.setPreferredSize(new Dimension(44, 44));
        icon.setMinimumSize(new Dimension(44, 44));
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
        columnsLbl.setFont(ui(Font.PLAIN, 11));
        columnsLbl.setForeground(new Color(148, 160, 176));
        head.add(columnsLbl, BorderLayout.EAST);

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
        table.setAutoCreateRowSorter(true);
        CellRenderer cr = new CellRenderer();
        table.setDefaultRenderer(Object.class, cr);
        table.setDefaultRenderer(BigDecimal.class, cr);
        table.setDefaultRenderer(Integer.class, cr);
        table.setDefaultRenderer(String.class, cr);

        JTableHeader th = table.getTableHeader();
        th.setPreferredSize(new Dimension(0, 38));
        th.setReorderingAllowed(false);
        th.setDefaultRenderer(new HeaderRenderer());

        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.getSelectedRow() >= 0) viewSelected();
            }
        });

        JScrollPane sp = new JScrollPane(table);
        sp.setBorder(BorderFactory.createLineBorder(LINE));
        sp.getViewport().setBackground(Color.WHITE);
        sp.getVerticalScrollBar().setUnitIncrement(24);
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(9, 0));

        card.add(head, BorderLayout.NORTH);
        card.add(sp, BorderLayout.CENTER);
        return card;
    }

    private Object valueOf(Col c, InvoiceRow r) {
        return switch (c) {
            case INVOICE -> r.invoiceNo();
            case DATE -> Instant.ofEpochMilli(r.createdAt()).atZone(ZoneId.systemDefault()).format(D_DATE);
            case TIME -> Instant.ofEpochMilli(r.createdAt()).atZone(ZoneId.systemDefault()).format(D_TIME);
            case CUSTOMER -> r.customer() == null || r.customer().isBlank() ? "Walk-in" : r.customer();
            case MOBILE -> r.customerPhone() == null || r.customerPhone().isBlank() ? "-" : r.customerPhone();
            case CASHIER -> r.cashier();
            case ITEMS -> r.items();
            case SUBTOTAL -> r.subtotal();
            case DISCOUNT -> r.discount();
            case TAX -> r.tax();
            case TOTAL -> r.grandTotal();
            case PAID -> r.paid();
            case BALANCE -> r.balance();
            case PAYMENT -> r.paymentModes() == null || r.paymentModes().isBlank() ? "-" : r.paymentModes();
            case STATUS -> r.status();
        };
    }

    private static int width(Col c) {
        return switch (c) {
            case INVOICE -> 140;
            case DATE -> 100;
            case TIME -> 70;
            case CUSTOMER -> 190;
            case MOBILE -> 115;
            case CASHIER -> 105;
            case ITEMS -> 70;
            case PAYMENT -> 120;
            case STATUS -> 105;
            default -> 105;
        };
    }

    private void fillTable() {
        tableCols = visible();
        model.setRowCount(0);
        Object[] heads = new Object[tableCols.size()];
        for (int i = 0; i < heads.length; i++) heads[i] = tableCols.get(i).label;
        model.setColumnIdentifiers(heads);

        for (InvoiceRow r : currentRows) {
            Object[] row = new Object[tableCols.size()];
            for (int i = 0; i < row.length; i++) row[i] = valueOf(tableCols.get(i), r);
            model.addRow(row);
        }

        TableColumnModel cm = table.getColumnModel();
        for (int i = 0; i < tableCols.size() && i < cm.getColumnCount(); i++) {
            cm.getColumn(i).setPreferredWidth(width(tableCols.get(i)));
            if (tableCols.get(i) == Col.STATUS) cm.getColumn(i).setCellRenderer(new StatusRenderer());
        }
        columnsLbl.setText(tableCols.size() + " columns   |   print: " + (landscape ? "Landscape" : "Portrait")
                + "   |   use \"Customize Report\" to change   |   click a header to sort");
    }

    private Col colAt(JTable t, int viewCol) {
        int mc = t.convertColumnIndexToModel(viewCol);
        return mc >= 0 && mc < tableCols.size() ? tableCols.get(mc) : null;
    }

    private class HeaderRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, v == null ? "" : v.toString().toUpperCase(), false, false, row, col);
            Col c = colAt(t, col);
            setHorizontalAlignment(c != null && c.numeric ? SwingConstants.RIGHT : SwingConstants.LEFT);
            setBackground(new Color(247, 249, 252));
            setForeground(MUTED);
            setFont(ui(Font.BOLD, 10));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, LINE), new EmptyBorder(0, 12, 0, 12)));
            return this;
        }
    }

    private class CellRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            Col c = colAt(t, col);
            String text = v instanceof BigDecimal b ? money(b) : v == null ? "" : String.valueOf(v);
            super.getTableCellRendererComponent(t, text, false, false, row, col);

            setHorizontalAlignment(c != null && c.numeric ? SwingConstants.RIGHT : SwingConstants.LEFT);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(238, 242, 247)),
                    new EmptyBorder(0, 12, 0, 12)));
            setBackground(sel ? new Color(225, 243, 241)
                    : row % 2 == 0 ? Color.WHITE : new Color(250, 251, 253));
            setForeground(TEXT);
            setFont(ui(Font.PLAIN, 13));

            if (c != null) {
                switch (c) {
                    case INVOICE -> { setFont(ui(Font.BOLD, 13)); setForeground(new Color(0, 120, 114)); }
                    case CUSTOMER -> setFont(ui(Font.BOLD, 13));
                    case DATE, TIME, MOBILE, CASHIER -> setForeground(MUTED);
                    case TOTAL -> setFont(ui(Font.BOLD, 13));
                    case PAID -> setForeground(GREEN);
                    case BALANCE -> {
                        boolean due = v instanceof BigDecimal b && b.signum() > 0;
                        setForeground(due ? RED : MUTED);
                        setFont(ui(Font.BOLD, 13));
                    }
                    default -> { }
                }
            }
            return this;
        }
    }

    /** PAID / PARTIAL / UNPAID as a coloured pill. */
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
            int w = fm.stringWidth(text) + 22, h = 22, x = 12, y = (getHeight() - h) / 2;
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
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(10, 24, 10, 24)));

        messageLbl.setFont(ui(Font.BOLD, 12));
        messageLbl.setForeground(MUTED);

            AppButton view = new AppButton("View Invoice", Kind.SOFT);
        AppButton excel = new AppButton("Export Excel", Kind.SOFT);
        AppButton custom = new AppButton("Customize Report", Kind.SOFT);
        AppButton print = new AppButton("Print Report", Kind.SOFT);
        AppButton invoice = new AppButton("Print Invoice", Kind.PRIMARY);
        invoice.addActionListener(e -> printSelectedInvoice());
        view.addActionListener(e -> viewSelected());
        excel.addActionListener(e -> exportExcel());
        custom.addActionListener(e -> customize(false));
        print.addActionListener(e -> showPreview());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(view);
        buttons.add(excel);
        buttons.add(custom);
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

            List<InvoiceRow> all = dao.search(from, to, invoiceField.getText().trim(),
                    cashierField.getText().trim(), (String) statusBox.getSelectedItem());

            String cf = customerField.getText().trim().toLowerCase();
            List<InvoiceRow> filtered = new ArrayList<>();
            for (InvoiceRow r : all) {
                String name = r.customer() == null ? "" : r.customer().toLowerCase();
                String phone = r.customerPhone() == null ? "" : r.customerPhone();
                boolean match = cf.isEmpty() || name.contains(cf) || phone.contains(cf)
                        || (name.isEmpty() && "walk-in".contains(cf));
                if (match) filtered.add(r);
            }
            currentRows = filtered;
            fillTable();

            Summary s = dao.summarize(currentRows);
            countValue.setText(String.valueOf(s.count()));
            salesValue.setText(money(s.sales()));
            paidValue.setText(money(s.paid()));
            balanceValue.setText(money(s.balance()));
            periodLbl.setText(from.format(DateTimeFormatter.ofPattern("dd MMM yyyy"))
                    + "  to  " + to.format(DateTimeFormatter.ofPattern("dd MMM yyyy")));
            countLbl.setText(s.count() + (s.count() == 1 ? " invoice" : " invoices"));
            message("Report loaded: " + s.count() + " invoice(s)", TEAL);

        } catch (java.time.format.DateTimeParseException ex) {
            message("Invalid date. Use yyyy-MM-dd", RED);
            JOptionPane.showMessageDialog(this, "Invalid date. Use yyyy-MM-dd.", "Report",
                    JOptionPane.WARNING_MESSAGE);
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            message("Could not load the report", RED);
            JOptionPane.showMessageDialog(this, "Could not load the report:\n" + ex.getMessage(), "Report",
                    JOptionPane.ERROR_MESSAGE);
        }
    }

    private static String money(BigDecimal n) {
        return "₹ " + n.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }
    
        private void printSelectedInvoice() {
        int row = table.getSelectedRow();
        if (row < 0) {
            message("Select an invoice first", RED);
            JOptionPane.showMessageDialog(this, "Select an invoice from the list, then click Print Invoice.");
            return;
        }
        InvoicePrinter.print(this, currentRows.get(table.convertRowIndexToModel(row)).id());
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
        showDetails(currentRows.get(table.convertRowIndexToModel(row)));
    }

    private void showDetails(InvoiceRow r) {
        JDialog d = new JDialog(this, "Invoice Details", true);
        d.getContentPane().setBackground(BG);
        d.setLayout(new BorderLayout());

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
        rows.setBorder(new EmptyBorder(12, 22, 12, 22));
        DateTimeFormatter dt = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");
        addDetail(rows, "Date & Time", Instant.ofEpochMilli(r.createdAt()).atZone(ZoneId.systemDefault()).format(dt), false);
        addDetail(rows, "Customer", valueOf(Col.CUSTOMER, r).toString(), true);
        addDetail(rows, "Mobile", valueOf(Col.MOBILE, r).toString(), false);
        addDetail(rows, "Cashier", String.valueOf(r.cashier()), false);
        addDetail(rows, "Items", String.valueOf(r.items()), false);
        addDetail(rows, "Payment mode", valueOf(Col.PAYMENT, r).toString(), false);
        addDetail(rows, "Subtotal", money(r.subtotal()), false);
        addDetail(rows, "Discount", money(r.discount()), false);
        addDetail(rows, "Tax", money(r.tax()), false);
        addDetail(rows, "Grand Total", money(r.grandTotal()), true);
        addDetail(rows, "Paid", money(r.paid()), false);
        addDetail(rows, "Balance", money(r.balance()), r.balance().signum() > 0);

                AppButton close = new AppButton("Close", Kind.SOFT);
        close.addActionListener(e -> d.dispose());
        AppButton printInv = new AppButton("Print Invoice", Kind.PRIMARY);
        printInv.addActionListener(e -> InvoicePrinter.print(d, r.id()));
        JPanel foot = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        foot.setBackground(BG);
        foot.setBorder(new EmptyBorder(12, 22, 14, 22));
        foot.add(close);
        foot.add(printInv);

        d.add(head, BorderLayout.NORTH);
        d.add(rows, BorderLayout.CENTER);
        d.add(foot, BorderLayout.SOUTH);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setSize(500, 620);
        d.setLocationRelativeTo(this);
        d.setVisible(true);
    }

    private void addDetail(JPanel p, String name, String value, boolean strong) {
        p.add(lbl(name, ui(Font.PLAIN, 13), MUTED));
        JLabel v = lbl(value, ui(strong ? Font.BOLD : Font.PLAIN, 14), strong ? new Color(0, 120, 114) : TEXT);
        v.setHorizontalAlignment(SwingConstants.RIGHT);
        v.setBorder(new EmptyBorder(9, 0, 9, 0));
        p.add(v);
    }

    // =====================================================================
    //  CUSTOMIZE REPORT
    // =====================================================================

    private void customize(boolean thenPreview) {
        JDialog d = new JDialog(this, "Customize Report", true);
        d.getContentPane().setBackground(BG);
        d.setLayout(new BorderLayout());

        JPanel head = new JPanel();
        head.setBackground(NAVY);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.setBorder(new EmptyBorder(16, 24, 16, 24));
        head.add(lbl("REPORT SETUP", ui(Font.BOLD, 10), new Color(119, 200, 190)));
        head.add(Box.createVerticalStrut(3));
        head.add(lbl("Customize Report", ui(Font.BOLD, 22), Color.WHITE));
        head.add(Box.createVerticalStrut(2));
        head.add(lbl("Choose the columns, page layout and what to print. Your choices are remembered.",
                ui(Font.PLAIN, 12), new Color(190, 210, 228)));

        Map<Col, JCheckBox> boxes = new EnumMap<>(Col.class);
        JRadioButton portraitBtn = new JRadioButton("Portrait  (tall page)", !landscape);
        JRadioButton landscapeBtn = new JRadioButton("Landscape  (wide page)", landscape);
        JLabel hint = lbl(" ", ui(Font.BOLD, 12), AMBER);

        Runnable updateHint = () -> {
            int n = 0;
            for (JCheckBox b : boxes.values()) if (b.isSelected()) n++;
            if (n == 0) hint.setText("Select at least one column.");
            else if (portraitBtn.isSelected() && n > 7)
                hint.setText(n + " columns selected. Landscape is recommended so the text stays readable.");
            else hint.setText(" ");
        };

        // ---- columns card ----
        JPanel colGrid = new JPanel(new GridLayout(0, 3, 14, 6));
        colGrid.setOpaque(false);
        for (Col c : Col.values()) {
            JCheckBox cb = new JCheckBox(c.label, shown.contains(c));
            styleBox(cb);
            cb.addActionListener(e -> updateHint.run());
            boxes.put(c, cb);
            colGrid.add(cb);
        }

        Consumer<Set<Col>> preset = set -> {
            boxes.forEach((k, v) -> v.setSelected(set.contains(k)));
            updateHint.run();
        };
        AppButton pStandard = new AppButton("Standard", Kind.SOFT).small();
        AppButton pCustomer = new AppButton("Customer wise", Kind.SOFT).small();
        AppButton pShort = new AppButton("Short", Kind.SOFT).small();
        AppButton pAll = new AppButton("All columns", Kind.SOFT).small();
        pStandard.addActionListener(e -> {
            Set<Col> s = EnumSet.noneOf(Col.class);
            for (Col c : Col.values()) if (c.defaultOn) s.add(c);
            preset.accept(s);
        });
        pCustomer.addActionListener(e -> preset.accept(EnumSet.of(Col.INVOICE, Col.DATE, Col.CUSTOMER,
                Col.MOBILE, Col.TOTAL, Col.PAID, Col.BALANCE, Col.STATUS)));
        pShort.addActionListener(e -> preset.accept(EnumSet.of(Col.INVOICE, Col.DATE, Col.CUSTOMER,
                Col.TOTAL, Col.STATUS)));
        pAll.addActionListener(e -> preset.accept(EnumSet.allOf(Col.class)));

        JPanel presets = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        presets.setOpaque(false);
        presets.add(lbl("Presets:", ui(Font.BOLD, 12), TEXT));
        presets.add(pStandard);
        presets.add(pCustomer);
        presets.add(pShort);
        presets.add(pAll);

        RoundedPanel colCard = new RoundedPanel(14, Color.WHITE, new BorderLayout(0, 10));
        colCard.setBorder(new EmptyBorder(12, 16, 16, 16));
        JPanel colTop = new JPanel(new BorderLayout());
        colTop.setOpaque(false);
        colTop.add(lbl("COLUMNS  (tick what the customer needs)", ui(Font.BOLD, 10), MUTED), BorderLayout.NORTH);
        colTop.add(presets, BorderLayout.CENTER);
        colCard.add(colTop, BorderLayout.NORTH);
        colCard.add(colGrid, BorderLayout.CENTER);

        // ---- page card ----
        ButtonGroup bg = new ButtonGroup();
        bg.add(portraitBtn);
        bg.add(landscapeBtn);
        for (JRadioButton rb : new JRadioButton[]{portraitBtn, landscapeBtn}) {
            rb.setOpaque(false);
            rb.setFocusable(false);
            rb.setFont(ui(Font.PLAIN, 13));
            rb.setForeground(TEXT);
            rb.addActionListener(e -> updateHint.run());
        }
        JComboBox<String> fontBox = new JComboBox<>(new String[]{"Small", "Medium", "Large"});
        fontBox.setSelectedIndex(fontSizeIdx);
        fontBox.setFont(ui(Font.PLAIN, 13));
        fontBox.setBackground(Color.WHITE);
        fontBox.setFocusable(false);

        RoundedPanel pageCard = new RoundedPanel(14, Color.WHITE, new BorderLayout(0, 10));
        pageCard.setBorder(new EmptyBorder(12, 16, 16, 16));
        pageCard.add(lbl("PAGE", ui(Font.BOLD, 10), MUTED), BorderLayout.NORTH);
        JPanel pageRow = new JPanel(new FlowLayout(FlowLayout.LEFT, 18, 0));
        pageRow.setOpaque(false);
        pageRow.add(portraitBtn);
        pageRow.add(landscapeBtn);
        pageRow.add(lbl("Text size:", ui(Font.BOLD, 12), TEXT));
        pageRow.add(fontBox);
        pageCard.add(pageRow, BorderLayout.CENTER);

        // ---- content card ----
        RoundField titleField = new RoundField("Report title");
        titleField.setText(reportTitle);
        JCheckBox cbSummary = new JCheckBox("Summary boxes (invoices, sales, collected, outstanding)", optSummary);
        JCheckBox cbTotals = new JCheckBox("Totals row at the end", optTotals);
        JCheckBox cbFilters = new JCheckBox("Filter line (period, customer, cashier, payment)", optFilters);
        styleBox(cbSummary);
        styleBox(cbTotals);
        styleBox(cbFilters);

        RoundedPanel contentCard = new RoundedPanel(14, Color.WHITE, new BorderLayout(0, 10));
        contentCard.setBorder(new EmptyBorder(12, 16, 16, 16));
        contentCard.add(lbl("PRINT CONTENT", ui(Font.BOLD, 10), MUTED), BorderLayout.NORTH);
        JPanel contentBody = new JPanel();
        contentBody.setOpaque(false);
        contentBody.setLayout(new BoxLayout(contentBody, BoxLayout.Y_AXIS));
        JPanel titleRow = new JPanel(new BorderLayout(10, 0));
        titleRow.setOpaque(false);
        titleRow.add(lbl("Title:", ui(Font.BOLD, 12), TEXT), BorderLayout.WEST);
        titleRow.add(titleField, BorderLayout.CENTER);
        titleRow.setAlignmentX(Component.LEFT_ALIGNMENT);
        titleRow.setMaximumSize(new Dimension(Integer.MAX_VALUE, 42));
        contentBody.add(titleRow);
        contentBody.add(Box.createVerticalStrut(8));
        for (JCheckBox cb : new JCheckBox[]{cbSummary, cbTotals, cbFilters}) {
            cb.setAlignmentX(Component.LEFT_ALIGNMENT);
            contentBody.add(cb);
        }
        contentCard.add(contentBody, BorderLayout.CENTER);

        JPanel stack = new JPanel();
        stack.setOpaque(false);
        stack.setLayout(new BoxLayout(stack, BoxLayout.Y_AXIS));
        stack.setBorder(new EmptyBorder(16, 22, 6, 22));
        for (JComponent c : new JComponent[]{colCard, pageCard, contentCard}) {
            c.setAlignmentX(Component.LEFT_ALIGNMENT);
            c.setMaximumSize(new Dimension(Integer.MAX_VALUE, c.getPreferredSize().height));
            stack.add(c);
            stack.add(Box.createVerticalStrut(10));
        }
        hint.setAlignmentX(Component.LEFT_ALIGNMENT);
        stack.add(hint);

        JScrollPane scroll = new JScrollPane(stack);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(24);

        // ---- footer ----
        AppButton cancel = new AppButton("Cancel", Kind.SOFT);
        AppButton apply = new AppButton("Apply", Kind.SOFT);
        AppButton applyPreview = new AppButton("Apply & Preview", Kind.PRIMARY);
        cancel.addActionListener(e -> d.dispose());

        java.util.function.BooleanSupplier doApply = () -> {
            Set<Col> chosen = EnumSet.noneOf(Col.class);
            boxes.forEach((k, v) -> { if (v.isSelected()) chosen.add(k); });
            if (chosen.isEmpty()) {
                hint.setText("Select at least one column.");
                return false;
            }
            shown.clear();
            shown.addAll(chosen);
            landscape = landscapeBtn.isSelected();
            fontSizeIdx = fontBox.getSelectedIndex();
            reportTitle = titleField.getText().trim().isEmpty() ? "Invoice Report" : titleField.getText().trim();
            optSummary = cbSummary.isSelected();
            optTotals = cbTotals.isSelected();
            optFilters = cbFilters.isSelected();
            saveSettings();
            fillTable();
            message("Report settings saved (" + chosen.size() + " columns, "
                    + (landscape ? "Landscape" : "Portrait") + ")", TEAL);
            return true;
        };
        apply.addActionListener(e -> { if (doApply.getAsBoolean()) d.dispose(); });
        applyPreview.addActionListener(e -> {
            if (doApply.getAsBoolean()) {
                d.dispose();
                SwingUtilities.invokeLater(this::showPreview);
            }
        });

        JPanel foot = new JPanel(new BorderLayout());
        foot.setBackground(Color.WHITE);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(10, 24, 10, 24)));
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btns.setOpaque(false);
        btns.add(cancel);
        btns.add(apply);
        btns.add(applyPreview);
        foot.add(btns, BorderLayout.EAST);

        updateHint.run();
        d.add(head, BorderLayout.NORTH);
        d.add(scroll, BorderLayout.CENTER);
        d.add(foot, BorderLayout.SOUTH);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setSize(760, 780);
        d.setMinimumSize(new Dimension(640, 560));
        d.setLocationRelativeTo(this);
        d.setVisible(true);
    }

    private void styleBox(JCheckBox cb) {
        cb.setOpaque(false);
        cb.setFocusable(false);
        cb.setFont(ui(Font.PLAIN, 13));
        cb.setForeground(TEXT);
        cb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    }

    // =====================================================================
    //  PREVIEW & PRINT
    // =====================================================================

    private PageFormat pageFormat() {
        Paper paper = new Paper();
        double w = 595.28, h = 841.89, m = 28;     // A4 in points
        paper.setSize(w, h);
        paper.setImageableArea(m, m, w - 2 * m, h - 2 * m);
        PageFormat pf = new PageFormat();
        pf.setPaper(paper);
        pf.setOrientation(landscape ? PageFormat.LANDSCAPE : PageFormat.PORTRAIT);
        return pf;
    }

    private static String printText(Object v) {
        if (v instanceof BigDecimal b) return b.setScale(2, RoundingMode.HALF_UP).toPlainString();
        return v == null ? "" : String.valueOf(v);
    }

    private ReportPrintable buildPrintable() {
        List<Col> cols = visible();
        int n = cols.size();
        String[] heads = new String[n];
        boolean[] right = new boolean[n];
        int[] maxLen = new int[n];
        BigDecimal[] sums = new BigDecimal[n];
        Arrays.fill(sums, BigDecimal.ZERO);
        for (int c = 0; c < n; c++) {
            heads[c] = cols.get(c).label.toUpperCase();
            right[c] = cols.get(c).numeric;
            maxLen[c] = heads[c].length();
        }

        List<String[]> rows = new ArrayList<>();
        for (int i = 0; i < table.getRowCount(); i++) {
            InvoiceRow r = currentRows.get(table.convertRowIndexToModel(i));
            String[] cells = new String[n];
            for (int c = 0; c < n; c++) {
                Object v = valueOf(cols.get(c), r);
                cells[c] = printText(v);
                maxLen[c] = Math.max(maxLen[c], cells[c].length());
                if (cols.get(c).numeric && v instanceof Number num) sums[c] = sums[c].add(new BigDecimal(num.toString()));
            }
            rows.add(cells);
        }

        boolean totals = optTotals && !rows.isEmpty();
        if (totals) {
            String[] t = new String[n];
            Arrays.fill(t, "");
            for (int c = 0; c < n; c++) {
                if (cols.get(c).numeric) {
                    t[c] = cols.get(c) == Col.ITEMS ? sums[c].toPlainString()
                            : sums[c].setScale(2, RoundingMode.HALF_UP).toPlainString();
                }
            }
            if (!cols.get(0).numeric) t[0] = "TOTAL  (" + rows.size() + " invoices)";
            for (int c = 0; c < n; c++) maxLen[c] = Math.max(maxLen[c], t[c].length());
            rows.add(t);
        }

        double[] weights = new double[n];
        for (int c = 0; c < n; c++) weights[c] = Math.min(28, maxLen[c]) + 3;

        String filters = null;
        if (optFilters) {
            filters = "Period: " + fromField.getText().trim() + "  to  " + toField.getText().trim()
                    + "     |     Customer: " + (customerField.getText().trim().isEmpty() ? "All" : customerField.getText().trim())
                    + "     |     Invoice: " + (invoiceField.getText().trim().isEmpty() ? "All" : invoiceField.getText().trim())
                    + "     |     Cashier: " + (cashierField.getText().trim().isEmpty() ? "All" : cashierField.getText().trim())
                    + "     |     Payment: " + statusBox.getSelectedItem();
        }

        String[] sumLabels = null, sumValues = null;
        if (optSummary) {
            sumLabels = new String[]{"INVOICES", "SALES TOTAL", "AMOUNT COLLECTED", "OUTSTANDING"};
            sumValues = new String[]{countValue.getText(),
                    salesValue.getText().replace("₹ ", "Rs. "),
                    paidValue.getText().replace("₹ ", "Rs. "),
                    balanceValue.getText().replace("₹ ", "Rs. ")};
        }

        double scale = fontSizeIdx == 0 ? 0.88 : fontSizeIdx == 2 ? 1.18 : 1.0;
        return new ReportPrintable(reportTitle, filters, heads, right, weights, rows, totals,
                sumLabels, sumValues, scale);
    }

    private void showPreview() {
        if (table.getRowCount() == 0) {
            message("No invoices to print for the selected filters", RED);
            JOptionPane.showMessageDialog(this, "No invoices to print for the selected filters.",
                    "Print Report", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        ReportPrintable printable = buildPrintable();
        PageFormat pf = pageFormat();
        int pages = printable.pages(pf);
        int[] index = {0};

        JDialog d = new JDialog(this, "Print Preview", true);
        d.getContentPane().setBackground(BG);
        d.setLayout(new BorderLayout());

        JLabel image = new JLabel();
        JPanel holder = new JPanel(new GridBagLayout());
        holder.setBackground(new Color(86, 96, 110));
        holder.setBorder(new EmptyBorder(18, 18, 18, 18));
        holder.add(image);
        JScrollPane sp = new JScrollPane(holder);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(24);
        sp.getHorizontalScrollBar().setUnitIncrement(24);

        JLabel pageInfo = lbl(" ", ui(Font.BOLD, 13), TEXT);
        AppButton prev = new AppButton("◄  Previous", Kind.SOFT);
        AppButton next = new AppButton("Next  ►", Kind.SOFT);
        AppButton custom = new AppButton("Customize", Kind.SOFT);
        AppButton close = new AppButton("Close", Kind.SOFT);
        AppButton print = new AppButton("Print", Kind.PRIMARY);

        Runnable show = () -> {
            double s = 1.3;
            BufferedImage img = new BufferedImage((int) (pf.getWidth() * s), (int) (pf.getHeight() * s),
                    BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, img.getWidth(), img.getHeight());
            g.scale(s, s);
            try {
                printable.print(g, pf, index[0]);
            } catch (PrinterException ignored) {
                // preview only
            }
            g.dispose();
            image.setIcon(new ImageIcon(img));
            pageInfo.setText("Page " + (index[0] + 1) + " of " + pages + "     |     "
                    + (landscape ? "Landscape" : "Portrait") + "  A4     |     " + (printable.rowCount()) + " rows");
            prev.setEnabled(index[0] > 0);
            next.setEnabled(index[0] < pages - 1);
        };

        prev.addActionListener(e -> { index[0]--; show.run(); });
        next.addActionListener(e -> { index[0]++; show.run(); });
        close.addActionListener(e -> d.dispose());
        custom.addActionListener(e -> {
            d.dispose();
            SwingUtilities.invokeLater(() -> customize(true));
        });
        print.addActionListener(e -> {
            if (doPrint(printable, pf)) d.dispose();
        });

        JPanel foot = new JPanel(new BorderLayout());
        foot.setBackground(Color.WHITE);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(10, 24, 10, 24)));
        JPanel navBox = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        navBox.setOpaque(false);
        navBox.add(prev);
        navBox.add(next);
        navBox.add(pageInfo);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btns.setOpaque(false);
        btns.add(custom);
        btns.add(close);
        btns.add(print);
        foot.add(navBox, BorderLayout.WEST);
        foot.add(btns, BorderLayout.EAST);

        d.add(sp, BorderLayout.CENTER);
        d.add(foot, BorderLayout.SOUTH);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);

        show.run();
        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        d.setSize(Math.min(screen.width - 80, (int) (pf.getWidth() * 1.3) + 80),
                Math.min(screen.height - 80, (int) (pf.getHeight() * 1.3) + 150));
        d.setLocationRelativeTo(this);
        d.setVisible(true);
    }

    private boolean doPrint(ReportPrintable printable, PageFormat pf) {
        try {
            PrinterJob job = PrinterJob.getPrinterJob();
            job.setJobName("Prixo Billing - " + reportTitle);
            PageFormat fmt = job.validatePage(pf);
            job.setPrintable(printable, fmt);
            if (job.printDialog()) {
                job.print();
                message("Report sent to the printer", TEAL);
                return true;
            }
        } catch (PrinterException ex) {
            JOptionPane.showMessageDialog(this, "Unable to print report: " + ex.getMessage(),
                    "Print Error", JOptionPane.ERROR_MESSAGE);
        }
        return false;
    }

    /** Draws the report on paper (or on the preview image). */
    private static final class ReportPrintable implements Printable {

        private static final Color P_TEAL = new Color(0, 130, 124);
        private static final Color P_GRAY = new Color(110, 120, 135);
        private static final Color P_LINE = new Color(205, 212, 222);
        private static final double FOOTER = 26, NEXT_TOP = 30;

        private final String title, filters;
        private final String[] heads;
        private final boolean[] right;
        private final double[] weights;
        private final List<String[]> rows;
        private final boolean hasTotals;
        private final String[] sumLabels, sumValues;
        private final double scale;
        private final int statusIdx;
        private final String generated =
                LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"));

        ReportPrintable(String title, String filters, String[] heads, boolean[] right, double[] weights,
                        List<String[]> rows, boolean hasTotals, String[] sumLabels, String[] sumValues,
                        double scale) {
            this.title = title;
            this.filters = filters;
            this.heads = heads;
            this.right = right;
            this.weights = weights;
            this.rows = rows;
            this.hasTotals = hasTotals;
            this.sumLabels = sumLabels;
            this.sumValues = sumValues;
            this.scale = scale;
            int idx = -1;
            for (int i = 0; i < heads.length; i++) if ("STATUS".equals(heads[i])) idx = i;
            this.statusIdx = idx;
        }

        int rowCount() { return hasTotals ? rows.size() - 1 : rows.size(); }

        private double rowH() { return 19 * scale; }
        private double headH() { return 22 * scale; }

        private double firstTop() {
            double top = filters != null ? 68 : 52;
            return sumLabels != null ? top + 46 + 16 : top;
        }

        int pages(PageFormat pf) {
            double h = pf.getImageableHeight();
            int first = perFirst(h);
            int total = rows.size();
            return total <= first ? 1 : 1 + (int) Math.ceil((total - first) / (double) perNext(h));
        }

        private int perFirst(double h) {
            return Math.max(1, (int) ((h - firstTop() - headH() - FOOTER) / rowH()));
        }

        private int perNext(double h) {
            return Math.max(1, (int) ((h - NEXT_TOP - headH() - FOOTER) / rowH()));
        }

        @Override
        public int print(Graphics g, PageFormat pf, int pageIndex) throws PrinterException {
            double w = pf.getImageableWidth(), h = pf.getImageableHeight();
            int pages = pages(pf);
            if (pageIndex >= pages) return NO_SUCH_PAGE;

            int total = rows.size();
            int first = perFirst(h), next = perNext(h);
            int start = pageIndex == 0 ? 0 : first + (pageIndex - 1) * next;
            int end = Math.min(total, start + (pageIndex == 0 ? first : next));
            double rowH = rowH(), headH = headH();

            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(pf.getImageableX(), pf.getImageableY());
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

            double sumW = 0;
            for (double x : weights) sumW += x;
            double[] colX = new double[weights.length + 1];
            for (int i = 0; i < weights.length; i++) colX[i + 1] = colX[i] + w * weights[i] / sumW;

            double top;
            if (pageIndex == 0) {
                g2.setFont(new Font("SansSerif", Font.BOLD, 11));
                g2.setColor(P_TEAL);
                g2.drawString("Prixo Billing", 0, 12);

                g2.setFont(new Font("SansSerif", Font.PLAIN, 8));
                g2.setColor(P_GRAY);
                String gen = "Generated: " + generated;
                g2.drawString(gen, (float) (w - g2.getFontMetrics().stringWidth(gen)), 12);

                g2.setFont(new Font("SansSerif", Font.BOLD, 20));
                g2.setColor(new Color(25, 35, 50));
                g2.drawString(fit(title, g2.getFontMetrics(), w), 0, 38);

                double y = 52;
                if (filters != null) {
                    g2.setFont(new Font("SansSerif", Font.PLAIN, 9));
                    g2.setColor(P_GRAY);
                    g2.drawString(fit(filters, g2.getFontMetrics(), w), 0, 54);
                    y = 68;
                }

                if (sumLabels != null) {
                    double gap = 10, bw = (w - gap * 3) / 4, bh = 46;
                    for (int i = 0; i < 4; i++) {
                        double bx = i * (bw + gap);
                        g2.setColor(new Color(247, 249, 252));
                        g2.fillRoundRect((int) bx, (int) y, (int) bw, (int) bh, 10, 10);
                        g2.setColor(P_LINE);
                        g2.drawRoundRect((int) bx, (int) y, (int) bw, (int) bh, 10, 10);
                        g2.setColor(P_TEAL);
                        g2.fillRect((int) bx, (int) y + 8, 3, (int) bh - 16);
                        g2.setFont(new Font("SansSerif", Font.BOLD, 7));
                        g2.setColor(P_GRAY);
                        g2.drawString(sumLabels[i], (float) bx + 12, (float) y + 16);
                        g2.setFont(new Font("SansSerif", Font.BOLD, 14));
                        g2.setColor(new Color(25, 35, 50));
                        g2.drawString(fit(sumValues[i], g2.getFontMetrics(), bw - 18), (float) bx + 12, (float) y + 36);
                    }
                }
                top = firstTop();
            } else {
                g2.setFont(new Font("SansSerif", Font.BOLD, 10));
                g2.setColor(new Color(25, 35, 50));
                g2.drawString("Prixo Billing  -  " + title + " (continued)", 0, 14);
                g2.setColor(P_LINE);
                g2.drawLine(0, 22, (int) w, 22);
                top = NEXT_TOP;
            }

            // column header
            g2.setColor(new Color(236, 240, 245));
            g2.fillRect(0, (int) top, (int) w, (int) headH);
            g2.setColor(new Color(150, 160, 175));
            g2.drawLine(0, (int) (top + headH), (int) w, (int) (top + headH));
            g2.setFont(new Font("SansSerif", Font.BOLD, Math.max(6, Math.round((float) (7 * scale)))));
            g2.setColor(new Color(70, 82, 100));
            drawCells(g2, heads, colX, top, headH, false);

            Font plain = new Font("SansSerif", Font.PLAIN, Math.round((float) (8 * scale)));
            Font bold = new Font("SansSerif", Font.BOLD, Math.round((float) (8 * scale)));

            for (int i = start; i < end; i++) {
                double y = top + headH + (i - start) * rowH;
                boolean isTotal = hasTotals && i == total - 1;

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

                String[] cells = rows.get(i);
                g2.setColor(new Color(30, 40, 55));
                g2.setFont(isTotal ? bold : plain);
                drawCells(g2, cells, colX, y, rowH, isTotal);

                if (!isTotal && statusIdx >= 0) {
                    String st = cells[statusIdx];
                    g2.setFont(bold);
                    g2.setColor("PAID".equals(st) ? new Color(30, 120, 80)
                            : "UNPAID".equals(st) ? new Color(190, 55, 55) : new Color(190, 120, 20));
                    drawCell(g2, st, colX[statusIdx], colX[statusIdx + 1], y, rowH, false);
                }
            }

            double tableBottom = top + headH + (end - start) * rowH;
            g2.setColor(new Color(150, 160, 175));
            g2.drawLine(0, (int) tableBottom, (int) w, (int) tableBottom);

            g2.setColor(P_LINE);
            g2.drawLine(0, (int) (h - FOOTER + 8), (int) w, (int) (h - FOOTER + 8));
            g2.setFont(new Font("SansSerif", Font.PLAIN, 8));
            g2.setColor(P_GRAY);
            g2.drawString("Prixo Billing  |  " + title + "  |  Amounts in Rs.", 0, (float) (h - 6));
            String pg = "Page " + (pageIndex + 1) + " of " + pages;
            g2.drawString(pg, (float) (w - g2.getFontMetrics().stringWidth(pg)), (float) (h - 6));

            g2.dispose();
            return PAGE_EXISTS;
        }

        /** The totals label may run across the empty cells up to the first number. */
        private void drawCells(Graphics2D g2, String[] cells, double[] colX, double y, double rowH,
                               boolean spanFirst) {
            int from = 0;
            if (spanFirst) {
                int end = cells.length;
                for (int c = 1; c < cells.length; c++) {
                    if (cells[c] != null && !cells[c].isEmpty()) { end = c; break; }
                }
                drawCell(g2, cells[0], colX[0], colX[end], y, rowH, false);
                from = end;
            }
            for (int c = from; c < cells.length; c++) {
                drawCell(g2, cells[c], colX[c], colX[c + 1], y, rowH, right[c]);
            }
        }

        private void drawCell(Graphics2D g2, String s, double x1, double x2, double y, double rowH,
                              boolean alignRight) {
            FontMetrics fm = g2.getFontMetrics();
            double pad = 5;
            String text = fit(s, fm, x2 - x1 - pad * 2);
            float base = (float) (y + (rowH + fm.getAscent() - fm.getDescent()) / 2.0);
            float x = alignRight ? (float) (x2 - pad - fm.stringWidth(text)) : (float) (x1 + pad);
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

    // =====================================================================
    //  EXCEL
    // =====================================================================

    private void exportExcel() {
        UserSession session = UserSession.current();
        if (session == null || !session.can(Permission.EXPORT_EXCEL)) {
            JOptionPane.showMessageDialog(this, "You do not have permission to export to Excel.",
                    "Access denied", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (table.getRowCount() == 0) {
            JOptionPane.showMessageDialog(this, "No invoices to export for the selected filters.");
            return;
        }

        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Save Excel report");
        fc.setFileFilter(new FileNameExtensionFilter("Excel Workbook (*.xlsx)", "xlsx"));
        fc.setSelectedFile(new File("PrixoBilling_Invoice_Report_" + LocalDate.now() + ".xlsx"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File file = fc.getSelectedFile();
        if (!file.getName().toLowerCase().endsWith(".xlsx")) {
            file = new File(file.getParentFile(), file.getName() + ".xlsx");
        }
        if (file.exists()) {
            int ok = JOptionPane.showConfirmDialog(this, file.getName() + " already exists. Replace it?",
                    "Save Excel report", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok != JOptionPane.YES_OPTION) return;
        }

        List<Col> cols = visible();
        int n = cols.size();
        String[] heads = new String[n];
        for (int c = 0; c < n; c++) heads[c] = cols.get(c).label;
        BigDecimal[] sums = new BigDecimal[n];
        Arrays.fill(sums, BigDecimal.ZERO);

        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < table.getRowCount(); i++) {
            InvoiceRow r = currentRows.get(table.convertRowIndexToModel(i));
            Object[] row = new Object[n];
            for (int c = 0; c < n; c++) {
                row[c] = valueOf(cols.get(c), r);
                if (cols.get(c).numeric && row[c] instanceof Number num) sums[c] = sums[c].add(new BigDecimal(num.toString()));
            }
            rows.add(row);
        }
        Object[] totals = new Object[n];
        Arrays.fill(totals, "");
        for (int c = 0; c < n; c++) if (cols.get(c).numeric) totals[c] = sums[c];
        if (!cols.get(0).numeric) totals[0] = "TOTAL (" + rows.size() + ")";

        String subtitle = "Period: " + fromField.getText().trim() + " to " + toField.getText().trim()
                + "     |     Payment: " + statusBox.getSelectedItem()
                + "     |     Generated: " + LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"));
        try {
            DashboardFrame.XlsxWriter.write(file, "Invoice Report", "Prixo Billing - " + reportTitle,
                    subtitle, heads, rows, totals);
            int open = JOptionPane.showConfirmDialog(this,
                    "Excel file saved:\n" + file.getAbsolutePath() + "\n\nOpen it now?",
                    "Export complete", JOptionPane.YES_NO_OPTION, JOptionPane.INFORMATION_MESSAGE);
            if (open == JOptionPane.YES_OPTION && Desktop.isDesktopSupported()) {
                try {
                    Desktop.getDesktop().open(file);
                } catch (IOException ignored) {
                    // saved already; opening is only a convenience
                }
            }
        } catch (IOException | RuntimeException ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(this,
                    "Could not save the Excel file:\n" + ex.getMessage()
                            + "\n\nIf the same file is open in Excel, close it and try again.",
                    "Export failed", JOptionPane.ERROR_MESSAGE);
        }
    }
}