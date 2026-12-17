package com.pos.ui;

import com.pos.dao.ReturnDao;
import com.pos.security.Permission;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Customer sales return screen.
 * A return is always linked to its original bill; ReturnDao validates remaining quantities
 * and updates stock + stock movement + refund/adjustment in one MySQL transaction.
 */
public class SalesReturnFrame extends JFrame {
    private static final Color NAVY = new Color(15, 29, 49);
    private static final Color TEAL = new Color(0, 150, 143);
    private static final Color BG = new Color(244, 247, 251);
    private static final Color TEXT = new Color(35, 48, 65);

    private final ReturnDao dao = new ReturnDao();
    private final JTextField billNo = new JTextField(18);
    private final JTextField customer = new JTextField();
    private final JTextField billDate = new JTextField();
    private final JTextField note = new JTextField();
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Product", "Purchased (unit)", "Already Returned", "Balance", "Return Qty (unit)"}, 0) {
        @Override public boolean isCellEditable(int row, int col) { return col == 4; }
        @Override public Class<?> getColumnClass(int col) {
            return col == 0 ? String.class : String.class;
        }
    };
    private final JTable table = new JTable(model);
    private ReturnDao.BillHeader selectedBill;
    private List<ReturnDao.BilledItem> loadedItems = List.of();

    public SalesReturnFrame() {
        setTitle("Prixo Billing | Sales Return");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(900, 600));
        setSize(1050, 680);
        getContentPane().setBackground(BG);
        setLayout(new BorderLayout(0, 0));

        add(header(), BorderLayout.NORTH);
        add(content(), BorderLayout.CENTER);
        add(footer(), BorderLayout.SOUTH);

        configureFields();
        setLocationRelativeTo(null);
    }

    private JComponent header() {
        return PageHeader.create("PRIXO BILLING / SALES", "Sales Return",
                "Return customer-purchased products against the original invoice", null);
    }

    private JComponent content() {
        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setOpaque(false);
        root.setBorder(new EmptyBorder(18, 22, 14, 22));

        JPanel search = card();
        search.setLayout(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 8, 6, 8);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.gridx = 0; g.gridy = 0; g.weightx = 0;
        search.add(label("Invoice No. / Last 3 Digits"), g);
        g.gridx = 1; g.weightx = 1;
        search.add(billNo, g);
        g.gridx = 2; g.weightx = 0;
        JButton load = button("Load Bill", TEAL, Color.WHITE);
        load.addActionListener(e -> loadBill());
        search.add(load, g);

        g.gridx = 0; g.gridy = 1; g.weightx = 0;
        search.add(label("Customer"), g);
        g.gridx = 1; g.gridwidth = 2; g.weightx = 1;
        search.add(customer, g);
        g.gridx = 3; g.gridwidth = 1; g.weightx = 0;
        search.add(label("Bill Date"), g);
        g.gridx = 4; g.weightx = 1;
        search.add(billDate, g);

        JPanel center = card();
        center.setLayout(new BorderLayout(0, 10));
        JLabel heading = label("Products in selected bill", 15, Font.BOLD);
        center.add(heading, BorderLayout.NORTH);
        table.setRowHeight(36);
        table.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.setGridColor(new Color(232, 237, 243));
        table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        table.getTableHeader().setPreferredSize(new Dimension(0, 36));
        table.getColumnModel().getColumn(0).setPreferredWidth(300);
        table.getColumnModel().getColumn(4).setPreferredWidth(110);
        center.add(new JScrollPane(table), BorderLayout.CENTER);

        JPanel notePanel = new JPanel(new BorderLayout(10, 0));
        notePanel.setOpaque(false);
        notePanel.add(label("Return reason / Note"), BorderLayout.WEST);
        notePanel.add(note, BorderLayout.CENTER);
        center.add(notePanel, BorderLayout.SOUTH);

        root.add(search, BorderLayout.NORTH);
        root.add(center, BorderLayout.CENTER);
        return root;
    }

    private JComponent footer() {
        JPanel p = new JPanel(new BorderLayout());
        p.setOpaque(false);
        p.setBorder(new EmptyBorder(0, 22, 18, 22));
        JLabel hint = new JLabel("Only the unreturned quantity from this bill can be returned.");
        hint.setForeground(new Color(105, 119, 136));
        hint.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        JButton clear = button("Clear", new Color(232, 238, 245), TEXT);
        clear.addActionListener(e -> clearScreen());
        JButton save = button("Confirm Return & Increase Stock", TEAL, Color.WHITE);
        save.addActionListener(e -> saveReturn());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);
        actions.add(clear);
        actions.add(save);
        p.add(hint, BorderLayout.WEST);
        p.add(actions, BorderLayout.EAST);
        return p;
    }

    private void configureFields() {
        styleField(billNo);
        styleField(customer);
        styleField(billDate);
        styleField(note);
        customer.setEditable(false);
        billDate.setEditable(false);
        customer.setBackground(new Color(248, 250, 252));
        billDate.setBackground(new Color(248, 250, 252));
    }

    private void loadBill() {
        String no = billNo.getText().trim();
        if (no.isEmpty()) {
            message("Enter the original bill number.", JOptionPane.WARNING_MESSAGE);
            billNo.requestFocus();
            return;
        }
        try {
            if (no.matches("\\d+") && no.length() != 3) {
                message("Enter only the last 3 digits (example: 123) or the full invoice number.",
                        JOptionPane.WARNING_MESSAGE);
                billNo.requestFocus();
                return;
            }
            List<ReturnDao.BillHeader> matches = dao.findBills(no);
            if (matches.isEmpty()) {
                clearLoadedBill();
                message("Invoice not found. Check the invoice number.", JOptionPane.WARNING_MESSAGE);
                return;
            }
            ReturnDao.BillHeader bill;
            if (matches.size() == 1) {
                bill = matches.get(0);
            } else {
                Object selected = JOptionPane.showInputDialog(this,
                        "More than one invoice has these last 3 digits. Select the correct invoice:",
                        "Select Invoice", JOptionPane.QUESTION_MESSAGE, null,
                        matches.stream().map(ReturnDao.BillHeader::billNo).toArray(),
                        matches.get(0).billNo());
                if (selected == null) return;
                bill = matches.stream().filter(b -> b.billNo().equals(selected.toString()))
                        .findFirst().orElse(null);
                if (bill == null) return;
            }
            selectedBill = bill;
            loadedItems = dao.billedItems(selectedBill.id());
            customer.setText(selectedBill.customerName() == null ? "Walk-in Customer" : selectedBill.customerName());
            billDate.setText(new java.text.SimpleDateFormat("dd-MM-yyyy HH:mm")
                    .format(new java.util.Date(selectedBill.createdAt())));
            model.setRowCount(0);
            for (ReturnDao.BilledItem item : loadedItems) {
                model.addRow(new Object[]{
                        item.name() + " (" + item.unit() + ")",
                        qty(item.billedQty()),
                        qty(item.returnedQty()),
                        qty(item.remaining()),
                        "0"
                });
            }
            if (loadedItems.isEmpty()) message("No products found in this bill.", JOptionPane.INFORMATION_MESSAGE);
        } catch (RuntimeException ex) {
            message("Could not load bill: " + safeMessage(ex), JOptionPane.ERROR_MESSAGE);
        }
    }

    private void clearLoadedBill() {
        selectedBill = null;
        loadedItems = List.of();
        model.setRowCount(0);
        customer.setText("");
        billDate.setText("");
    }

    private void saveReturn() {
        if (selectedBill == null) {
            message("Load an original bill first.", JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (table.isEditing()) table.getCellEditor().stopCellEditing();

        Map<String, BigDecimal> quantities = new LinkedHashMap<>();
        for (int i = 0; i < loadedItems.size(); i++) {
            String raw = String.valueOf(model.getValueAt(i, 4)).trim();
            if (raw.isEmpty()) raw = "0";
            try {
                BigDecimal q = new BigDecimal(raw);
                if (q.signum() < 0) throw new NumberFormatException();
                if (q.signum() > 0) quantities.put(loadedItems.get(i).productId(), q);
            } catch (NumberFormatException ex) {
                message("Invalid return quantity for " + loadedItems.get(i).name(), JOptionPane.WARNING_MESSAGE);
                table.setRowSelectionInterval(i, i);
                return;
            }
        }
        if (quantities.isEmpty()) {
            message("Enter return quantity for at least one product.", JOptionPane.WARNING_MESSAGE);
            return;
        }
        String reason = note.getText().trim();
        int confirm = JOptionPane.showConfirmDialog(this,
                "Confirm return for bill " + selectedBill.billNo() + "?\n"
                        + "Accepted quantities will be added back to stock.",
                "Confirm Sales Return", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
        if (confirm != JOptionPane.YES_OPTION) return;

        try {
            ReturnDao.SalesReturnResult result = dao.salesReturn(selectedBill.id(), quantities, reason);
            JOptionPane.showMessageDialog(this,
                    "Sales return saved successfully.\n\n"
                            + "Return No: " + result.returnNo() + "\n"
                            + "Return Value: ₹ " + result.total().toPlainString() + "\n"
                            + "Adjusted against customer due: ₹ " + result.adjusted().toPlainString() + "\n"
                            + "Refund payable: ₹ " + result.refunded().toPlainString() + "\n\n"
                            + "Product stock has been increased and stock movement recorded.",
                    "Return Completed", JOptionPane.INFORMATION_MESSAGE);
            loadBill();
            note.setText("");
        } catch (RuntimeException ex) {
            message("Return not saved: " + safeMessage(ex), JOptionPane.ERROR_MESSAGE);
        }
    }

    private void clearScreen() {
        selectedBill = null;
        loadedItems = List.of();
        billNo.setText("");
        customer.setText("");
        billDate.setText("");
        note.setText("");
        model.setRowCount(0);
    }

    private JPanel card() {
        JPanel p = new JPanel();
        p.setBackground(Color.WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(226, 232, 240)),
                new EmptyBorder(14, 16, 14, 16)));
        return p;
    }

    private JLabel label(String text) { return label(text, 12, Font.BOLD); }
    private JLabel label(String text, int size, int style) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", style, size));
        l.setForeground(TEXT);
        return l;
    }

    private JButton button(String text, Color bg, Color fg) {
        JButton b = new JButton(text);
        b.setFont(new Font("Segoe UI", Font.BOLD, 12));
        b.setForeground(fg);
        b.setBackground(bg);
        b.setFocusPainted(false);
        b.setBorder(new EmptyBorder(11, 17, 11, 17));
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private void styleField(JTextField f) {
        f.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        f.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(new Color(213, 222, 232)),
                new EmptyBorder(8, 10, 8, 10)));
    }

    private String qty(BigDecimal v) {
        return v.stripTrailingZeros().toPlainString();
    }

    private String safeMessage(Throwable t) {
        return t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage();
    }

    private void message(String text, int type) {
        JOptionPane.showMessageDialog(this, text, "Sales Return", type);
    }
}
