package com.pos.ui;

import com.pos.dao.ReportsDao;
import com.pos.dao.ReportsDao.ReportData;
import com.pos.dao.ReportsDao.ReportType;
import com.pos.dao.ShopProfileDao;
import com.pos.model.ShopProfile;
import com.pos.service.ShopTablePrinter;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.BufferedWriter;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;
import javax.swing.table.TableColumn;

/** Reports and analytics screen. All reports are read-only and date filtered. */
public class ReportsDashboardFrame extends JFrame {

    private final ReportsDao dao = new ReportsDao();
    private final JTextField fromField = new JTextField(10);
    private final JTextField toField = new JTextField(10);
    private final JTabbedPane tabs = new JTabbedPane();
    private final Map<ReportType, ReportView> views = new EnumMap<>(ReportType.class);

    private final JLabel recordsValue = new JLabel("0");
    private final JLabel amountValue = new JLabel("₹ 0.00");
    private final JLabel secondaryValue = new JLabel("0");
    private final JLabel rangeLabel = new JLabel(" ");

    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");

    private static boolean isMoney(String header) {
        String h = header.toUpperCase();
        return h.contains("VALUE") || h.contains("AMOUNT") || h.contains("SUBTOTAL") || h.contains("DISCOUNT")
                || h.contains("GST") || h.contains("NET ") || h.contains("COLLECTED") || h.contains("TOTAL")
                || h.contains("PAID") || h.contains("BALANCE") || h.contains("OUTSTANDING") || h.contains("REFUND AMOUNT")
                || h.contains("AVG") || h.contains("ROUND") || h.contains("RATE");
    }

    /** Right-aligns numbers, shows money with 2 decimals and thousands separators, quantities without extra zeros. */
    private static final class ValueRenderer extends javax.swing.table.DefaultTableCellRenderer {
        private final boolean numeric, money;

        ValueRenderer(boolean numeric, boolean money) { this.numeric = numeric; this.money = money; }

        @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean sel,
                boolean focus, int row, int column) {
            Object shown = value;
            if (numeric && value != null) {
                try {
                    BigDecimal n = new BigDecimal(String.valueOf(value).trim());
                    shown = money ? String.format("%,.2f", n.setScale(2, RoundingMode.HALF_UP))
                                  : n.stripTrailingZeros().toPlainString();
                } catch (NumberFormatException ignored) { }
            }
            super.getTableCellRendererComponent(t, shown, sel, false, row, column);
            setHorizontalAlignment(numeric ? SwingConstants.RIGHT : SwingConstants.LEFT);
            setBorder(new EmptyBorder(0, 12, 0, 12));
            return this;
        }
    }

    private static class ReportView {
        final DefaultTableModel model;
        final JTable table;
        final JLabel totals = new JLabel(" ");
        List<TableColumn> allColumns;
        ReportData data;

        /** Current layout: every column in view order first (shown), then the hidden ones. */
        List<ColumnState> layout() {
            List<ColumnState> out = new ArrayList<>();
            List<String> shown = new ArrayList<>();
            for (int i = 0; i < table.getColumnCount(); i++) {
                String name = String.valueOf(table.getColumnModel().getColumn(i).getHeaderValue());
                shown.add(name);
                out.add(new ColumnState(name, true));
            }
            for (TableColumn c : allColumns) {
                String name = String.valueOf(c.getHeaderValue());
                if (!shown.contains(name)) out.add(new ColumnState(name, false));
            }
            return out;
        }

        void applyLayout(List<ColumnState> states) {
            boolean any = false;
            for (ColumnState s : states) any |= s.visible;
            if (!any) return;                                       // never hide everything
            javax.swing.table.TableColumnModel cm = table.getColumnModel();
            while (cm.getColumnCount() > 0) cm.removeColumn(cm.getColumn(0));
            for (ColumnState s : states) {
                if (!s.visible) continue;
                for (TableColumn c : allColumns) {
                    if (String.valueOf(c.getHeaderValue()).equals(s.name)) { cm.addColumn(c); break; }
                }
            }
            table.getTableHeader().repaint();
        }

        ReportView(String[] columns) {
            model = new DefaultTableModel(columns, 0) {
                @Override public boolean isCellEditable(int row, int column) { return false; }
            };
            table = new JTable(model) {
                @Override protected void paintComponent(Graphics g) {
                    super.paintComponent(g);
                    if (getRowCount() == 0) {
                        Graphics2D g2 = (Graphics2D) g.create();
                        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                        g2.setColor(UITheme.MUTED);
                        g2.setFont(getFont().deriveFont(Font.BOLD, 15f));
                        String msg = "No records for this period";
                        FontMetrics fm = g2.getFontMetrics();
                        g2.drawString(msg, (getWidth() - fm.stringWidth(msg)) / 2, 80);
                        g2.dispose();
                    }
                }
            };
            UITheme.styleTable(table);
            table.setAutoCreateRowSorter(true);
            table.setAutoResizeMode(JTable.AUTO_RESIZE_OFF);
            for (int i = 0; i < columns.length; i++) {
                boolean numeric = TablePolish.isNumericHeader(columns[i]);
                table.getColumnModel().getColumn(i).setCellRenderer(new ValueRenderer(numeric, isMoney(columns[i])));
            }
            TablePolish.apply(table);
            allColumns = Collections.list(table.getColumnModel().getColumns());
            totals.setFont(totals.getFont().deriveFont(Font.BOLD, 12f));
            totals.setForeground(UITheme.NAVY);
        }
    }

    private static final class ColumnState {
        final String name;
        boolean visible;
        ColumnState(String name, boolean visible) { this.name = name; this.visible = visible; }
    }

    private final JComboBox<Object> groupBox = new JComboBox<>(new Object[]{"All Groups"});
    private final JComboBox<Object> brandBox = new JComboBox<>(new Object[]{"All Brands"});

    private void fillFilter(JComboBox<Object> box, com.pos.dao.MasterDataDao.Type type) {
        try {
            for (var entry : new com.pos.dao.MasterDataDao().list(type)) box.addItem(entry);
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Reports", JOptionPane.WARNING_MESSAGE);
        }
        box.setRenderer(new DefaultListCellRenderer() {
            @Override public Component getListCellRendererComponent(JList<?> list, Object value,
                    int index, boolean selected, boolean focus) {
                return super.getListCellRendererComponent(list,
                        value instanceof com.pos.dao.MasterDataDao.Entry e ? e.name() : value,
                        index, selected, focus);
            }
        });
        box.setPreferredSize(new Dimension(200, 30));
        box.addActionListener(e -> refreshAll());
    }

    private static String selectedId(JComboBox<Object> box) {
        return box.getSelectedItem() instanceof com.pos.dao.MasterDataDao.Entry e ? e.id() : null;
    }

    private String filterText() {
        String g = groupBox.getSelectedItem() instanceof com.pos.dao.MasterDataDao.Entry e ? e.name() : "All";
        String b = brandBox.getSelectedItem() instanceof com.pos.dao.MasterDataDao.Entry e ? e.name() : "All";
        return "Group: " + g + ", Brand: " + b;
    }

    public ReportsDashboardFrame() {
        super("Prixo Billing | Reports & Analytics");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1280, 820);
        setMinimumSize(new Dimension(1050, 680));
        setLocationRelativeTo(null);
        getContentPane().setBackground(UITheme.CANVAS);
        setLayout(new BorderLayout());

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(PageHeader.create("PRIXO BILLING / REPORTS", "Reports & Analytics",
                "Sales, collection, GST, purchases, stock movement and delivery challan insights",
                PageHeader.chip("ADMIN")), BorderLayout.NORTH);
        top.add(buildHeader(), BorderLayout.CENTER);
        add(top, BorderLayout.NORTH);
        add(buildTabs(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);

        addComponentListener(new java.awt.event.ComponentAdapter() {
            @Override public void componentResized(java.awt.event.ComponentEvent e) {
                for (ReportView v : views.values()) fitColumns(v);
            }
        });

        LocalDate today = LocalDate.now();
        fromField.setText(today.withDayOfMonth(1).toString());
        toField.setText(today.toString());
        refreshAll();
    }

    private JPanel buildHeader() {
        JPanel root = new JPanel();
        root.setBackground(UITheme.CANVAS);
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBorder(new EmptyBorder(18, 24, 10, 24));

        for (JTextField f : new JTextField[]{fromField, toField}) {
            f.setPreferredSize(new Dimension(130, 38));
            f.putClientProperty("JTextField.placeholderText", "yyyy-mm-dd");
        }

        JButton today = new JButton("Today");
        UITheme.styleSecondary(today);
        today.addActionListener(e -> {
            String date = LocalDate.now().toString();
            fromField.setText(date);
            toField.setText(date);
            refreshAll();
        });

        JButton thisMonth = new JButton("This Month");
        UITheme.styleSecondary(thisMonth);
        thisMonth.addActionListener(e -> {
            LocalDate now = LocalDate.now();
            fromField.setText(now.withDayOfMonth(1).toString());
            toField.setText(now.toString());
            refreshAll();
        });

        JButton refresh = new JButton("Generate Reports");
        UITheme.stylePrimary(refresh);
        refresh.addActionListener(e -> refreshAll());

        fillFilter(groupBox, com.pos.dao.MasterDataDao.Type.ITEM_GROUP);
        fillFilter(brandBox, com.pos.dao.MasterDataDao.Type.BRAND);
        groupBox.setPreferredSize(new Dimension(170, 38));
        brandBox.setPreferredSize(new Dimension(170, 38));
        groupBox.setToolTipText("Applies to Item-wise Sales and the Group / Brand tabs");
        brandBox.setToolTipText("Applies to Item-wise Sales and the Group / Brand tabs");

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 12)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                g2.setColor(UITheme.BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                g2.dispose();
            }
        };
        filters.setOpaque(false);
        filters.setBorder(new EmptyBorder(0, 10, 0, 10));
        filters.add(label("From"));
        filters.add(fromField);
        filters.add(label("To"));
        filters.add(toField);
        filters.add(today);
        filters.add(thisMonth);
        filters.add(refresh);
        filters.add(Box.createHorizontalStrut(14));
        filters.add(label("Group"));
        filters.add(groupBox);
        filters.add(label("Brand"));
        filters.add(brandBox);
        filters.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(filters);
        root.add(Box.createVerticalStrut(12));

        JPanel summary = new JPanel(new GridLayout(1, 3, 14, 0));
        summary.setOpaque(false);
        summary.add(metric("REPORT ROWS", recordsValue, "Records in selected report", UITheme.TEAL));
        summary.add(metric("PRIMARY TOTAL", amountValue, "Amount / value for selected report", new Color(59, 111, 190)));
        summary.add(metric("SECONDARY TOTAL", secondaryValue, "Supporting quantity / total", UITheme.SUCCESS));
        summary.setAlignmentX(Component.LEFT_ALIGNMENT);
        root.add(summary);
        return root;
    }

    private JComponent buildTabs() {
        tabs.setBorder(new EmptyBorder(0, 24, 8, 24));
        tabs.putClientProperty("JTabbedPane.tabType", "underlined");
        tabs.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);
        tabs.setBackground(UITheme.CANVAS);
        for (ReportType type : ReportType.values()) {
            ReportView view = new ReportView(columnsFor(type));
            views.put(type, view);
            JScrollPane scroll = new JScrollPane(view.table);
            scroll.setBorder(BorderFactory.createLineBorder(UITheme.BORDER));
            scroll.getVerticalScrollBar().setUnitIncrement(16);
            view.totals.setBorder(new EmptyBorder(9, 12, 9, 12));
            view.totals.setOpaque(true);
            view.totals.setBackground(new Color(237, 242, 247));
            JPanel holder = new JPanel(new BorderLayout());
            holder.setOpaque(false);
            holder.add(scroll, BorderLayout.CENTER);
            holder.add(view.totals, BorderLayout.SOUTH);
            tabs.addTab(type.title(), holder);
            loadSavedLayout(type, view);
            if (type == ReportType.BILL_WISE) {
                view.table.setToolTipText("Double-click a bill to see its items");
                view.table.addMouseListener(new java.awt.event.MouseAdapter() {
                    @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                        if (e.getClickCount() != 2) return;
                        int row = view.table.rowAtPoint(e.getPoint());
                        if (row < 0) return;
                        int modelRow = view.table.convertRowIndexToModel(row);
                        showBillItems(String.valueOf(view.model.getValueAt(modelRow, 0)));
                    }
                });
            }
        }
        tabs.addChangeListener(e -> updateSummaryForSelected());
        return tabs;
    }

    private String[] columnsFor(ReportType type) {
        return ReportsDao.columns(type);
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(UITheme.CANVAS);
        footer.setBorder(new EmptyBorder(4, 24, 16, 24));
        rangeLabel.setForeground(UITheme.MUTED);
        rangeLabel.setFont(rangeLabel.getFont().deriveFont(12f));
        footer.add(rangeLabel, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton columns = new JButton("Columns");
        UITheme.styleSecondary(columns);
        columns.setToolTipText("Choose which columns to show and in what order");
        columns.addActionListener(e -> customizeColumns());
        JButton export = new JButton("Export CSV");
        UITheme.styleSecondary(export);
        export.addActionListener(e -> exportSelected());
        JButton print = new JButton("Print Report");
        UITheme.stylePrimary(print);
        print.addActionListener(e -> printSelected());
        actions.add(columns);
        actions.add(export);
        actions.add(print);
        footer.add(actions, BorderLayout.EAST);
        return footer;
    }

    private JLabel label(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(UITheme.MUTED);
        label.setFont(label.getFont().deriveFont(Font.BOLD, 12f));
        return label;
    }

    private JPanel metric(String title, JLabel value, String note, Color accent) {
        JPanel card = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                g2.setColor(UITheme.BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                g2.setColor(accent);
                g2.fillRoundRect(14, 0, 44, 4, 4, 4);
                g2.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(16, 18, 14, 18));
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel heading = label(title);
        value.setForeground(UITheme.NAVY);
        value.setFont(value.getFont().deriveFont(Font.BOLD, 26f));
        JLabel sub = new JLabel(note);
        sub.setForeground(UITheme.MUTED);
        sub.setFont(sub.getFont().deriveFont(12f));
        text.add(heading);
        text.add(Box.createVerticalStrut(6));
        text.add(value);
        text.add(Box.createVerticalStrut(2));
        text.add(sub);
        card.add(text, BorderLayout.CENTER);
        return card;
    }

    private void refreshAll() {
        try {
            LocalDate from = LocalDate.parse(fromField.getText().trim());
            LocalDate to = LocalDate.parse(toField.getText().trim());
            if (to.isBefore(from)) throw new IllegalArgumentException("To date must be on or after From date.");

            dao.setFilter(selectedId(groupBox), selectedId(brandBox));
            for (ReportType type : ReportType.values()) {
                ReportView view = views.get(type);
                view.data = dao.load(type, from, to);
                view.model.setRowCount(0);
                for (Object[] row : view.data.rows()) {
                    Object[] display = row.clone();
                    for (int i = 0; i < display.length; i++) display[i] = displayValue(display[i], view.model.getColumnName(i));
                    view.model.addRow(display);
                }
            }
            for (ReportView v : views.values()) { v.totals.setText(totalsText(v)); fitColumns(v); }
            rangeLabel.setText("Period: " + from + " to " + to);
            updateSummaryForSelected();
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Could not generate reports.\n" + ex.getMessage(),
                    "Reports", JOptionPane.WARNING_MESSAGE);
        }
    }

    private Object displayValue(Object value, String column) {
        if (value == null) return "";
        if (value instanceof Number && (column.equals("Received At") || column.equals("Last Movement"))) {
            long millis = ((Number) value).longValue();
            if (millis <= 0) return "";
            return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DATE_TIME);
        }
        if (value instanceof BigDecimal decimal) return decimal.stripTrailingZeros().toPlainString();
        return value;
    }

    private void updateSummaryForSelected() {
        ReportType type = ReportType.values()[tabs.getSelectedIndex()];
        ReportView view = views.get(type);
        if (view == null || view.data == null) return;
        recordsValue.setText(String.valueOf(view.data.count()));
        amountValue.setText(type == ReportType.STOCK_MOVEMENT
                ? view.data.amount().stripTrailingZeros().toPlainString()
                : money(view.data.amount()));
        secondaryValue.setText(view.data.secondary().stripTrailingZeros().toPlainString());
    }

    private String money(BigDecimal amount) {
        return "₹ " + amount.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    /** Sizes every column to its content; leftover width is shared out so the table always fills the screen. */
    private void fitColumns(ReportView view) {
        JTable t = view.table;
        int n = t.getColumnCount();
        if (n == 0) return;
        Container parent = t.getParent();
        int available = parent instanceof JViewport vp ? vp.getWidth() : 0;
        if (available <= 0) available = Math.max(600, getWidth() - 60);
        FontMetrics body = t.getFontMetrics(t.getFont());
        FontMetrics head = t.getFontMetrics(t.getFont().deriveFont(Font.BOLD, 11f));
        int[] w = new int[n];
        int sum = 0;
        for (int i = 0; i < n; i++) {
            TableColumn col = t.getColumnModel().getColumn(i);
            int max = head.stringWidth(String.valueOf(col.getHeaderValue()).toUpperCase()) + 44;
            int rows = Math.min(view.model.getRowCount(), 200);
            for (int r = 0; r < rows; r++) {
                Object v = view.model.getValueAt(r, col.getModelIndex());
                if (v != null) max = Math.max(max, body.stringWidth(String.valueOf(v)) + 40);
            }
            w[i] = Math.min(Math.max(max, 80), 360);
            sum += w[i];
        }
        if (sum < available) {
            int extra = available - sum;
            for (int i = 0; i < n; i++) w[i] += (int) ((long) extra * w[i] / sum);
        }
        for (int i = 0; i < n; i++) {
            TableColumn col = t.getColumnModel().getColumn(i);
            col.setPreferredWidth(w[i]);
            col.setWidth(w[i]);
        }
    }

    // ---------------------------------------------------------------- totals

    private String totalsText(ReportView view) {
        StringBuilder sb = new StringBuilder("<html><b>TOTAL</b> &nbsp;(" + view.model.getRowCount() + " rows)");
        boolean any = false;
        for (int i = 0; i < view.table.getColumnCount(); i++) {
            int m = view.table.getColumnModel().getColumn(i).getModelIndex();
            String name = view.model.getColumnName(m);
            String up = name.toUpperCase();
            if (!TablePolish.isNumericHeader(name) || up.contains("AVG") || up.contains("RATE")
                    || up.contains("BILLS") || up.contains("ITEMS") || up.contains("ENTRIES")
                    || up.contains("CHALLANS") || up.contains("CONVERTED") || up.contains("TAX %")) continue;
            BigDecimal sum = BigDecimal.ZERO;
            boolean numbers = false;
            for (int r = 0; r < view.model.getRowCount(); r++) {
                try {
                    sum = sum.add(new BigDecimal(String.valueOf(view.model.getValueAt(r, m)).trim()));
                    numbers = true;
                } catch (NumberFormatException ignored) { }
            }
            if (!numbers) continue;
            String shown = isMoney(name) ? "\u20B9 " + String.format("%,.2f", sum.setScale(2, RoundingMode.HALF_UP))
                                         : sum.stripTrailingZeros().toPlainString();
            sb.append(" &nbsp;&nbsp;|&nbsp;&nbsp; ").append(name).append(": <b>").append(shown).append("</b>");
            any = true;
        }
        if (!any && view.model.getRowCount() == 0) return " ";
        return sb.append("</html>").toString();
    }

    // ---------------------------------------------------------------- column customization

    private static final Preferences PREFS = Preferences.userRoot().node("com/prixo/billing/report-columns");

    private void loadSavedLayout(ReportType type, ReportView view) {
        String saved = PREFS.get(type.name(), "");
        if (saved.isBlank()) return;
        try {
            List<ColumnState> states = new ArrayList<>();
            for (String part : saved.split(";")) {
                int cut = part.lastIndexOf(':');
                states.add(new ColumnState(part.substring(0, cut), part.charAt(cut + 1) == '1'));
            }
            // columns added by a later version are appended, columns that vanished are dropped
            List<ColumnState> merged = new ArrayList<>();
            for (ColumnState s : states) {
                for (TableColumn c : view.allColumns) {
                    if (String.valueOf(c.getHeaderValue()).equals(s.name)) { merged.add(s); break; }
                }
            }
            for (TableColumn c : view.allColumns) {
                String name = String.valueOf(c.getHeaderValue());
                if (merged.stream().noneMatch(s -> s.name.equals(name))) merged.add(new ColumnState(name, true));
            }
            view.applyLayout(merged);
        } catch (RuntimeException ignored) { PREFS.remove(type.name()); }
    }

    private void saveLayout(ReportType type, List<ColumnState> states) {
        StringBuilder sb = new StringBuilder();
        for (ColumnState s : states) {
            if (sb.length() > 0) sb.append(';');
            sb.append(s.name).append(':').append(s.visible ? '1' : '0');
        }
        PREFS.put(type.name(), sb.toString());
    }

    private void customizeColumns() {
        ReportType type = ReportType.values()[tabs.getSelectedIndex()];
        ReportView view = views.get(type);
        List<ColumnState> states = new ArrayList<>();
        for (ColumnState s : view.layout()) states.add(new ColumnState(s.name, s.visible));

        JDialog dialog = new JDialog(this, "Columns  -  " + type.title(), true);
        JPanel list = new JPanel();
        list.setLayout(new BoxLayout(list, BoxLayout.Y_AXIS));
        list.setBorder(new EmptyBorder(6, 8, 6, 8));
        Runnable[] rebuild = new Runnable[1];
        rebuild[0] = () -> {
            list.removeAll();
            for (int i = 0; i < states.size(); i++) {
                final int index = i;
                ColumnState s = states.get(i);
                JPanel row = new JPanel(new BorderLayout(8, 0));
                row.setOpaque(false);
                row.setBorder(new EmptyBorder(3, 4, 3, 4));
                row.setMaximumSize(new Dimension(Integer.MAX_VALUE, 36));
                JCheckBox box = new JCheckBox(s.name, s.visible);
                box.addActionListener(e -> s.visible = box.isSelected());
                JButton up = new JButton("\u25B2");
                JButton down = new JButton("\u25BC");
                up.setPreferredSize(new Dimension(38, 28));
                down.setPreferredSize(new Dimension(38, 28));
                up.setEnabled(i > 0);
                down.setEnabled(i < states.size() - 1);
                up.addActionListener(e -> { Collections.swap(states, index, index - 1); rebuild[0].run(); });
                down.addActionListener(e -> { Collections.swap(states, index, index + 1); rebuild[0].run(); });
                JPanel arrows = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
                arrows.setOpaque(false);
                arrows.add(up);
                arrows.add(down);
                row.add(box, BorderLayout.CENTER);
                row.add(arrows, BorderLayout.EAST);
                list.add(row);
            }
            list.revalidate();
            list.repaint();
        };
        rebuild[0].run();

        JScrollPane scroll = new JScrollPane(list);
        scroll.setPreferredSize(new Dimension(380, 340));
        JLabel hint = new JLabel("Tick the columns to show. Use the arrows to change their order.");
        hint.setForeground(UITheme.MUTED);
        hint.setBorder(new EmptyBorder(12, 14, 6, 14));

        JButton reset = new JButton("Reset to default");
        UITheme.styleSecondary(reset);
        reset.addActionListener(e -> {
            states.clear();
            for (String name : ReportsDao.columns(type)) states.add(new ColumnState(name, true));
            rebuild[0].run();
        });
        JButton cancel = new JButton("Cancel");
        UITheme.styleSecondary(cancel);
        cancel.addActionListener(e -> dialog.dispose());
        JButton apply = new JButton("Apply");
        UITheme.stylePrimary(apply);
        apply.addActionListener(e -> {
            if (states.stream().noneMatch(s -> s.visible)) {
                JOptionPane.showMessageDialog(dialog, "Keep at least one column visible.", "Columns", JOptionPane.WARNING_MESSAGE);
                return;
            }
            view.applyLayout(states);
            saveLayout(type, states);
            view.totals.setText(totalsText(view));
            fitColumns(view);
            dialog.dispose();
        });
        JPanel buttons = new JPanel(new BorderLayout());
        buttons.setBorder(new EmptyBorder(10, 14, 12, 14));
        buttons.add(reset, BorderLayout.WEST);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        right.add(cancel);
        right.add(apply);
        buttons.add(right, BorderLayout.EAST);

        dialog.setLayout(new BorderLayout());
        dialog.add(hint, BorderLayout.NORTH);
        dialog.add(scroll, BorderLayout.CENTER);
        dialog.add(buttons, BorderLayout.SOUTH);
        dialog.pack();
        dialog.setLocationRelativeTo(this);
        dialog.setVisible(true);
    }

    // ---------------------------------------------------------------- bill drill-down

    private void showBillItems(String billNo) {
        try {
            ReportData items = dao.billItems(billNo);
            String[] cols = items.columns();
            DefaultTableModel model = new DefaultTableModel(cols, 0) {
                @Override public boolean isCellEditable(int r, int c) { return false; }
            };
            for (Object[] row : items.rows()) {
                Object[] shown = row.clone();
                for (int i = 0; i < shown.length; i++) shown[i] = displayValue(shown[i], cols[i]);
                model.addRow(shown);
            }
            JTable table = new JTable(model);
            UITheme.styleTable(table);
            for (int i = 0; i < cols.length; i++) {
                table.getColumnModel().getColumn(i).setCellRenderer(
                        new ValueRenderer(TablePolish.isNumericHeader(cols[i]), isMoney(cols[i]) && !cols[i].contains("Tax")));
            }
            TablePolish.apply(table);
            JScrollPane scroll = new JScrollPane(table);
            scroll.setPreferredSize(new Dimension(640, 280));
            JLabel total = new JLabel("Bill total of items: \u20B9 " + String.format("%,.2f",
                    items.amount().setScale(2, RoundingMode.HALF_UP)));
            total.setFont(total.getFont().deriveFont(Font.BOLD, 13f));
            total.setBorder(new EmptyBorder(8, 4, 0, 4));
            JPanel body = new JPanel(new BorderLayout());
            body.add(scroll, BorderLayout.CENTER);
            body.add(total, BorderLayout.SOUTH);
            JOptionPane.showMessageDialog(this, body, "Bill " + billNo, JOptionPane.PLAIN_MESSAGE);
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Reports", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void exportSelected() {
        ReportType type = ReportType.values()[tabs.getSelectedIndex()];
        ReportView view = views.get(type);
        if (view.data == null) return;
        JFileChooser chooser = new JFileChooser();
        chooser.setDialogTitle("Export " + type.title());
        chooser.setSelectedFile(new java.io.File("PrixoBilling-" + type.name().toLowerCase().replace('_', '-') + ".csv"));
        if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        java.io.File file = chooser.getSelectedFile();
        if (!file.getName().toLowerCase().endsWith(".csv")) file = new java.io.File(file.getParentFile(), file.getName() + ".csv");
        try (BufferedWriter writer = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            writer.write('\ufeff');
            ShopProfile shop = new ShopProfileDao().get();
            writeCsvLine(writer, "SHOP", shop.shopName());
            writeCsvLine(writer, "ADDRESS", shop.fullAddress());
            writeCsvLine(writer, "CONTACT", shop.contactLine());
            writeCsvLine(writer, "GST DETAILS", shop.gstLine());
            writeCsvLine(writer, "REPORT", type.title());
            writeCsvLine(writer, "PERIOD", fromField.getText().trim() + " to " + toField.getText().trim());
            if (type.name().startsWith("GROUP_BRAND") || type == ReportType.ITEM_SALES) writeCsvLine(writer, "FILTER", filterText());
            writer.newLine();
            for (int c = 0; c < view.table.getColumnCount(); c++) {
                if (c > 0) writer.write(',');
                writer.write(csv(String.valueOf(view.table.getColumnModel().getColumn(c).getHeaderValue())));
            }
            writer.newLine();
            for (int r = 0; r < view.table.getRowCount(); r++) {
                int modelRow = view.table.convertRowIndexToModel(r);
                for (int c = 0; c < view.table.getColumnCount(); c++) {
                    if (c > 0) writer.write(',');
                    int modelCol = view.table.getColumnModel().getColumn(c).getModelIndex();
                    writer.write(csv(String.valueOf(view.model.getValueAt(modelRow, modelCol))));
                }
                writer.newLine();
            }
            JOptionPane.showMessageDialog(this, "Report exported successfully:\n" + file.getAbsolutePath(),
                    "Export Complete", JOptionPane.INFORMATION_MESSAGE);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Export failed: " + ex.getMessage(), "Export", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void writeCsvLine(BufferedWriter writer, String key, String value) throws java.io.IOException {
        writer.write(csv(key));
        writer.write(',');
        writer.write(csv(value == null ? "" : value));
        writer.newLine();
    }

    private String csv(String value) {
        String safe = value == null ? "" : value;
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    private void printSelected() {
        ReportType type = ReportType.values()[tabs.getSelectedIndex()];
        ReportView view = views.get(type);
        try {
            boolean printed = ShopTablePrinter.print(this, view.table, type.title(),
                    fromField.getText().trim() + " to " + toField.getText().trim());
            if (printed) JOptionPane.showMessageDialog(this, "Report sent to print dialog.");
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Print failed: " + ex.getMessage(), "Print", JOptionPane.ERROR_MESSAGE);
        }
    }
}
