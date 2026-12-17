package com.pos.ui;

import com.pos.dao.DeliveryChallanDao;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/** DC register with guarded dispatch, delivery, cancellation and invoice conversion actions. */
public class DeliveryChallanRegisterFrame extends JFrame {
    private static final DecimalFormat MONEY = new DecimalFormat("#,##0.00");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
    private final DeliveryChallanDao dao = new DeliveryChallanDao();
    private final JTextField searchField = new JTextField(22);
    private final JComboBox<String> statusFilter = new JComboBox<>(new String[]{
            "ALL", "DRAFT", "DISPATCHED", "DELIVERED", "INVOICED", "CANCELLED"});
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"DC Number", "Customer", "Mobile", "Created On", "DC Value (₹)", "Status", "Invoice No."}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(model);
    private List<DeliveryChallanDao.DcRow> rows = List.of();

    public DeliveryChallanRegisterFrame() {
        super("Prixo Billing | Delivery Challan Register");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1280, 790);
        setMinimumSize(new Dimension(1080, 680));
        setLocationRelativeTo(null);
        getContentPane().setBackground(UITheme.CANVAS);
        setLayout(new BorderLayout());
        add(buildHeader(), BorderLayout.NORTH);
        add(buildCenter(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);
        refreshRows();
    }

    private JComponent buildHeader() {
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.setOpaque(false);
        wrap.add(PageHeader.create("PRIXO BILLING / DELIVERY", "Delivery Challan Register",
                "Track drafts, dispatches, deliveries and invoice conversion", null), BorderLayout.NORTH);

        JPanel filters = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 4));
        filters.setOpaque(false);
        filters.setBorder(new EmptyBorder(12, 26, 0, 26));
        searchField.putClientProperty("JTextField.placeholderText", "Search DC / customer / mobile");
        searchField.setPreferredSize(new Dimension(260, 38));
        statusFilter.setPreferredSize(new Dimension(145, 38));
        JButton search = new JButton("Search"); UITheme.stylePrimary(search);
        JButton reset = new JButton("Reset"); UITheme.styleSecondary(reset);
        JButton create = new JButton("+ Create DC"); UITheme.stylePrimary(create);
        search.addActionListener(e -> refreshRows());
        reset.addActionListener(e -> { searchField.setText(""); statusFilter.setSelectedItem("ALL"); refreshRows(); });
        create.addActionListener(e -> new DeliveryChallanFrame().setVisible(true));
        searchField.addActionListener(e -> refreshRows());
        statusFilter.addActionListener(e -> refreshRows());
        filters.add(searchField); filters.add(statusFilter); filters.add(search); filters.add(reset); filters.add(create);
        wrap.add(filters, BorderLayout.CENTER);
        return wrap;
    }

    private JComponent buildCenter() {
        JPanel center = new JPanel(new BorderLayout(0, 12));
        center.setOpaque(false);
        center.setBorder(new EmptyBorder(18, 26, 14, 26));
        JPanel summary = new JPanel(new GridLayout(1, 4, 12, 0));
        summary.setOpaque(false);
        summary.add(metric("TOTAL DCs", "0", "Documents in current view"));
        summary.add(metric("DRAFT", "0", "Awaiting dispatch"));
        summary.add(metric("DISPATCHED", "0", "Goods sent out"));
        summary.add(metric("INVOICED", "0", "Converted to invoice"));
        center.add(summary, BorderLayout.NORTH);
        UITheme.styleTable(table);
        table.setAutoCreateRowSorter(true);
        table.getColumnModel().getColumn(0).setPreferredWidth(135);
        table.getColumnModel().getColumn(1).setPreferredWidth(210);
        table.getColumnModel().getColumn(3).setPreferredWidth(175);
        table.getColumnModel().getColumn(4).setPreferredWidth(125);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(UITheme.BORDER));
        center.add(scroll, BorderLayout.CENTER);
        return center;
    }

    private JPanel metric(String title, String value, String hint) {
        JPanel card = new JPanel();
        card.setBackground(Color.WHITE);
        card.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(UITheme.BORDER), new EmptyBorder(12, 15, 12, 15)));
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        JLabel t = new JLabel(title); t.setForeground(UITheme.MUTED); t.setFont(t.getFont().deriveFont(Font.BOLD, 10f));
        JLabel v = new JLabel(value); v.setName("metric-" + title); v.setForeground(UITheme.NAVY); v.setFont(v.getFont().deriveFont(Font.BOLD, 23f));
        JLabel h = new JLabel(hint); h.setForeground(UITheme.MUTED); h.setFont(h.getFont().deriveFont(11f));
        card.add(t); card.add(Box.createVerticalStrut(5)); card.add(v); card.add(Box.createVerticalStrut(3)); card.add(h);
        return card;
    }

    private JComponent buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Color.WHITE);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, UITheme.BORDER), new EmptyBorder(10, 26, 12, 26)));
        JLabel note = new JLabel("Dispatch reduces stock. DC-to-invoice conversion does not reduce stock again.");
        note.setForeground(UITheme.MUTED);
        note.setFont(note.getFont().deriveFont(12f));
        footer.add(note, BorderLayout.NORTH);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0)); actions.setOpaque(false);
        JButton refresh = new JButton("Refresh"); UITheme.styleSecondary(refresh); refresh.addActionListener(e -> refreshRows());
        JButton view = new JButton("View Details"); UITheme.styleSecondary(view); view.addActionListener(e -> viewSelected());
        JButton print = new JButton("Print DC"); UITheme.styleSecondary(print); print.addActionListener(e -> printSelected());
        JButton dispatch = new JButton("Dispatch"); UITheme.stylePrimary(dispatch); dispatch.addActionListener(e -> dispatchSelected());
        JButton delivered = new JButton("Mark Delivered"); UITheme.styleSecondary(delivered); delivered.addActionListener(e -> deliveredSelected());
        JButton convert = new JButton("Convert to Invoice"); UITheme.stylePrimary(convert); convert.addActionListener(e -> convertSelected());
        JButton cancel = new JButton("Cancel DC"); UITheme.styleDanger(cancel); cancel.addActionListener(e -> cancelSelected());
        actions.add(refresh); actions.add(view); actions.add(print); actions.add(dispatch); actions.add(delivered); actions.add(convert); actions.add(cancel);
        actions.setBorder(new EmptyBorder(8, 0, 0, 0));
        footer.add(actions, BorderLayout.CENTER);
        return footer;
    }

    private void refreshRows() {
        try {
            rows = dao.search(searchField.getText(), String.valueOf(statusFilter.getSelectedItem()));
            model.setRowCount(0);
            int draft=0, dispatched=0, invoiced=0;
            for (DeliveryChallanDao.DcRow row : rows) {
                if ("DRAFT".equalsIgnoreCase(row.status())) draft++;
                if ("DISPATCHED".equalsIgnoreCase(row.status())) dispatched++;
                if ("INVOICED".equalsIgnoreCase(row.status())) invoiced++;
                String invoice = row.invoiceNo() == null || row.invoiceNo().isBlank() ? "—" : row.invoiceNo();
                model.addRow(new Object[]{row.dcNo(), row.customerName(), row.customerPhone(),
                        DATE.format(Instant.ofEpochMilli(row.createdAt()).atZone(ZoneId.systemDefault())),
                        MONEY.format(row.total()), row.status(), invoice});
            }
            updateMetric("TOTAL DCs", String.valueOf(rows.size()));
            updateMetric("DRAFT", String.valueOf(draft));
            updateMetric("DISPATCHED", String.valueOf(dispatched));
            updateMetric("INVOICED", String.valueOf(invoiced));
        } catch (RuntimeException ex) { showError("Could not load DC register", ex); }
    }

    private void updateMetric(String title, String value) {
        // Locate the metric card by its title; the value label is its second child.
        // Metrics are intentionally informational and do not affect register actions.
        Container center = (Container) getContentPane().getComponent(1);
        if (center.getComponentCount() == 0) return;
        Component north = ((BorderLayout) center.getLayout()).getLayoutComponent(BorderLayout.NORTH);
        if (!(north instanceof JPanel cards)) return;
        for (Component c : cards.getComponents()) if (c instanceof JPanel card) {
            Component[] children = card.getComponents();
            if (children.length > 2 && children[0] instanceof JLabel label && title.equals(label.getText())
                    && children[2] instanceof JLabel val) val.setText(value);
        }
    }

    private DeliveryChallanDao.DcRow selected() {
        int view = table.getSelectedRow();
        if (view < 0) { JOptionPane.showMessageDialog(this, "Select a DC first.", "No DC Selected", JOptionPane.INFORMATION_MESSAGE); return null; }
        int modelIndex = table.convertRowIndexToModel(view);
        String dcNo = String.valueOf(model.getValueAt(modelIndex, 0));
        return rows.stream().filter(r -> r.dcNo().equals(dcNo)).findFirst().orElse(null);
    }

    private void viewSelected() {
        DeliveryChallanDao.DcRow row = selected(); if (row == null) return;
        DeliveryChallanDao.DcDetails details = dao.getDetails(row.id());
        StringBuilder text = new StringBuilder();
        text.append("DC: ").append(row.dcNo()).append("\nCustomer: ").append(row.customerName())
                .append("\nMobile: ").append(row.customerPhone()).append("\nStatus: ").append(row.status())
                .append("\nAddress: ").append(details.address()).append("\n\nITEMS\n");
        for (DeliveryChallanDao.DcLine item : details.items()) {
            text.append(item.productName()).append(" | Qty: ").append(item.qty().stripTrailingZeros().toPlainString())
                    .append(" | Rate: ₹").append(MONEY.format(item.rate())).append(" | Tax: ")
                    .append(item.taxPercent()).append("% | Amount: ₹").append(MONEY.format(item.qty().multiply(item.rate()))).append("\n");
        }
        text.append("\nDC Value: ₹").append(MONEY.format(row.total()));
        if (details.notes() != null && !details.notes().isBlank()) text.append("\nNotes: ").append(details.notes());
        JTextArea area = new JTextArea(text.toString(), 18, 68); area.setEditable(false); area.setFont(new Font("Monospaced", Font.PLAIN, 12)); area.setBorder(new EmptyBorder(12,12,12,12));
        JOptionPane.showMessageDialog(this, new JScrollPane(area), "Delivery Challan Details", JOptionPane.INFORMATION_MESSAGE);
    }

    private void printSelected() {
        DeliveryChallanDao.DcRow row = selected(); if (row == null) return;
        DeliveryChallanDao.DcDetails d = dao.getDetails(row.id());
        StringBuilder out = new StringBuilder("PRIXO BILLING - DELIVERY CHALLAN\n\n");
        out.append("DC No: ").append(row.dcNo()).append("\nDate: ").append(DATE.format(Instant.ofEpochMilli(row.createdAt()).atZone(ZoneId.systemDefault())))
                .append("\nCustomer: ").append(row.customerName()).append("\nPhone: ").append(row.customerPhone())
                .append("\nAddress: ").append(d.address()).append("\n\nPRODUCT                         QTY       RATE       AMOUNT\n");
        for (DeliveryChallanDao.DcLine i : d.items()) out.append(String.format("%-30s %7s %10s %12s%n", i.productName(), i.qty().stripTrailingZeros().toPlainString(), MONEY.format(i.rate()), MONEY.format(i.qty().multiply(i.rate()))));
        out.append("\nTOTAL: ₹ ").append(MONEY.format(row.total())).append("\nStatus: ").append(row.status()).append("\n\nReceiver Signature: ____________________");
        JTextArea area = new JTextArea(out.toString()); area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 11));
        try { area.print(); } catch (Exception ex) { showError("Print failed", ex); }
    }

    private void dispatchSelected() {
        DeliveryChallanDao.DcRow r=selected(); if(r==null)return;
        if(confirm("Dispatch " + r.dcNo() + "? Stock will be deducted now.")) runAction(() -> dao.dispatch(r.id()), "DC dispatched. Stock has been deducted.");
    }
    private void deliveredSelected() {
        DeliveryChallanDao.DcRow r=selected(); if(r==null)return;
        runAction(() -> dao.markDelivered(r.id()), "DC marked as delivered.");
    }
    private void cancelSelected() {
        DeliveryChallanDao.DcRow r=selected(); if(r==null)return;
        String msg = "Cancel " + r.dcNo() + "?" + ("DISPATCHED".equalsIgnoreCase(r.status()) ? " Dispatched stock will be restored." : "");
        if(confirm(msg)) runAction(() -> dao.cancel(r.id()), "DC cancelled.");
    }
    private void convertSelected() {
        DeliveryChallanDao.DcRow r=selected(); if(r==null)return;
        if(confirm("Convert " + r.dcNo() + " into an unpaid invoice? Stock will NOT be deducted again.")) {
            try {
                UserSession user=UserSession.current();
                String billNo=dao.convertToInvoice(r.id(), user==null?"DC Conversion":user.username());
                JOptionPane.showMessageDialog(this, "Invoice created successfully: " + billNo + "\nPayment status: UNPAID\nStock was not changed.", "Invoice Created", JOptionPane.INFORMATION_MESSAGE);
                refreshRows();
            } catch (RuntimeException ex) { showError("Invoice conversion failed", ex); }
        }
    }
    private boolean confirm(String message) { return JOptionPane.showConfirmDialog(this, message, "Confirm Action", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE)==JOptionPane.YES_OPTION; }
    private void runAction(Runnable action, String success) { try { action.run(); JOptionPane.showMessageDialog(this, success, "Success", JOptionPane.INFORMATION_MESSAGE); refreshRows(); } catch (RuntimeException ex) { showError("Action failed", ex); } }
    private void showError(String title, Exception ex) { String message=ex.getMessage()==null?ex.toString():ex.getMessage(); JOptionPane.showMessageDialog(this,message,title,JOptionPane.ERROR_MESSAGE); }
}
