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
import java.util.EnumMap;
import java.util.Map;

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

    private static class ReportView {
        final DefaultTableModel model;
        final JTable table;
        ReportData data;
        ReportView(String[] columns) {
            model = new DefaultTableModel(columns, 0) {
                @Override public boolean isCellEditable(int row, int column) { return false; }
            };
            table = new JTable(model);
            UITheme.styleTable(table);
            table.setAutoCreateRowSorter(true);
        }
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

        add(buildHeader(), BorderLayout.NORTH);
        add(buildTabs(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);

        LocalDate today = LocalDate.now();
        fromField.setText(today.withDayOfMonth(1).toString());
        toField.setText(today.toString());
        refreshAll();
    }

    private JPanel buildHeader() {
        JPanel root = new JPanel();
        root.setBackground(UITheme.CANVAS);
        root.setLayout(new BoxLayout(root, BoxLayout.Y_AXIS));
        root.setBorder(new EmptyBorder(22, 24, 12, 24));

        root.add(UITheme.pageHeader("Reports & Analytics",
                "Sales, collection, GST, purchases, stock movement and delivery challan insights"));
        root.add(Box.createVerticalStrut(16));

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 8));
        filters.setBackground(Color.WHITE);
        filters.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UITheme.BORDER), new EmptyBorder(4, 8, 4, 8)));
        filters.add(label("From"));
        filters.add(fromField);
        filters.add(label("To"));
        filters.add(toField);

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
        filters.add(today);
        filters.add(thisMonth);
        filters.add(refresh);
        root.add(filters);
        root.add(Box.createVerticalStrut(8));

        fillFilter(groupBox, com.pos.dao.MasterDataDao.Type.ITEM_GROUP);
        fillFilter(brandBox, com.pos.dao.MasterDataDao.Type.BRAND);
        JPanel itemFilters = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 4));
        itemFilters.setBackground(Color.WHITE);
        itemFilters.setBorder(BorderFactory.createLineBorder(UITheme.BORDER));
        itemFilters.add(label("Group"));
        itemFilters.add(groupBox);
        itemFilters.add(label("Brand"));
        itemFilters.add(brandBox);
        itemFilters.add(label("(for the Group / Brand tabs)"));
        root.add(itemFilters);
        root.add(Box.createVerticalStrut(12));

        JPanel summary = new JPanel(new GridLayout(1, 3, 12, 0));
        summary.setOpaque(false);
        summary.add(metric("REPORT ROWS", recordsValue, "Records in selected report", UITheme.TEAL));
        summary.add(metric("PRIMARY TOTAL", amountValue, "Amount / value for selected report", new Color(59, 111, 190)));
        summary.add(metric("SECONDARY TOTAL", secondaryValue, "Supporting quantity / total", UITheme.SUCCESS));
        root.add(summary);
        return root;
    }

    private JComponent buildTabs() {
        tabs.setBorder(new EmptyBorder(0, 24, 8, 24));
        tabs.setBackground(UITheme.CANVAS);
        for (ReportType type : ReportType.values()) {
            ReportView view = new ReportView(columnsFor(type));
            views.put(type, view);
            JScrollPane scroll = new JScrollPane(view.table);
            scroll.setBorder(BorderFactory.createLineBorder(UITheme.BORDER));
            scroll.getVerticalScrollBar().setUnitIncrement(16);
            tabs.addTab(type.title(), scroll);
        }
        tabs.addChangeListener(e -> updateSummaryForSelected());
        return tabs;
    }

    private String[] columnsFor(ReportType type) {
        return switch (type) {
            case DAILY_SALES -> new String[]{"Date", "Bills", "Subtotal", "Discount", "GST", "Net Sales", "Collected"};
            case ITEM_SALES -> new String[]{"Product", "Qty Sold", "Sales Value", "Bills"};
            case PAYMENT_MODES -> new String[]{"Payment Mode", "Entries", "Bills", "Collected"};
            case GST_SUMMARY -> new String[]{"Date", "Bills", "Taxable Subtotal", "GST Collected", "Invoice Total"};
            case PURCHASES -> new String[]{"GRN No", "Supplier", "Supplier Invoice", "Invoice Date", "Received By", "GRN Value", "Received At"};
            case STOCK_MOVEMENT -> new String[]{"Product", "Movement", "Entries", "Net Qty", "Last Movement"};
            case DC_SUMMARY -> new String[]{"DC Status", "Challans", "DC Value", "Converted to Invoice"};
            case GROUP_BRAND_SALES -> new String[]{"Group", "Brand", "Product", "Qty Sold (Nos)", "Sales Value", "Bills"};
            case GROUP_BRAND_STOCK -> new String[]{"Group", "Brand", "Product", "Stock (Nos)", "Stock Value (Sale Price)"};
        };
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(UITheme.CANVAS);
        footer.setBorder(new EmptyBorder(4, 24, 16, 24));
        rangeLabel.setForeground(UITheme.MUTED);
        footer.add(rangeLabel, BorderLayout.WEST);

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        JButton export = new JButton("Export CSV");
        UITheme.styleSecondary(export);
        export.addActionListener(e -> exportSelected());
        JButton print = new JButton("Print Report");
        UITheme.stylePrimary(print);
        print.addActionListener(e -> printSelected());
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
        JPanel card = new JPanel(new BorderLayout());
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(0, 3, 0, 0, accent),
                new EmptyBorder(12, 15, 12, 15)));
        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        JLabel heading = label(title);
        value.setForeground(UITheme.TEXT);
        value.setFont(value.getFont().deriveFont(Font.BOLD, 23f));
        JLabel sub = new JLabel(note);
        sub.setForeground(UITheme.MUTED);
        sub.setFont(sub.getFont().deriveFont(11f));
        text.add(heading);
        text.add(Box.createVerticalStrut(7));
        text.add(value);
        text.add(Box.createVerticalStrut(3));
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
            if (type.name().startsWith("GROUP_BRAND")) writeCsvLine(writer, "FILTER", filterText());
            writer.newLine();
            for (int c = 0; c < view.model.getColumnCount(); c++) {
                if (c > 0) writer.write(',');
                writer.write(csv(view.model.getColumnName(c)));
            }
            writer.newLine();
            for (int r = 0; r < view.model.getRowCount(); r++) {
                for (int c = 0; c < view.model.getColumnCount(); c++) {
                    if (c > 0) writer.write(',');
                    writer.write(csv(String.valueOf(view.model.getValueAt(r, c))));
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
