package com.pos.ui;

import com.pos.dao.BillDao;
import com.pos.dao.BillDao.SavedBill;
import com.pos.dao.HeldBillDao;
import com.pos.dao.HeldBillDao.HeldBill;
import com.pos.dao.HeldBillDao.HeldSummary;
import com.pos.dao.ProductDao;
import com.pos.model.BillItem;
import com.pos.model.Product;
import com.pos.service.BillCalculator;
import com.pos.service.BillCalculator.Totals;
import com.pos.service.ReceiptFormatter;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Main billing screen.
 * Shortcuts: F2 search | F4 change qty | F5 new bill | F6 hold | F7 resume | F8 bill discount | F12 pay | Del remove item
 * Tip: type  3*1001  to add quantity 3 of barcode 1001.
 */
public class BillingFrame extends JFrame {
    private static final boolean TAX_INCLUSIVE = false;   // later: make this a Settings option

    private final ProductDao productDao = new ProductDao();
    private final BillDao billDao = new BillDao();
    private final HeldBillDao heldDao = new HeldBillDao();
    private final JButton resumeBtn = new JButton();
    private final ItemTableModel model = new ItemTableModel();
    private final JTable table = new JTable(model);
    private final JTextField scanField = new JTextField();
    private final JLabel subLbl = value("0.00"), taxLbl = value("0.00"), discLbl = value("0.00");
    private final JLabel totalLbl = new JLabel("0.00", SwingConstants.RIGHT);
    private final JLabel statusLbl = new JLabel(" ");
    private BigDecimal billDiscount = BigDecimal.ZERO;

    public BillingFrame() {
        super("Store POS - Billing");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1150, 720);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(10, 10));
        ((JComponent) getContentPane()).setBorder(BorderFactory.createEmptyBorder(10, 12, 8, 12));

        setJMenuBar(buildMenu());
        add(buildTop(), BorderLayout.NORTH);
        add(buildTable(), BorderLayout.CENTER);
        add(buildRight(), BorderLayout.EAST);
        add(buildBottom(), BorderLayout.SOUTH);
        bindKeys();
        refresh();
        updateResumeButton();
        SwingUtilities.invokeLater(scanField::requestFocusInWindow);
    }

    // ---------- UI building ----------
    private JMenuBar buildMenu() {
        JMenuBar bar = new JMenuBar();
        JMenu m = new JMenu("Manage");
        if (UserSession.current() != null && UserSession.current().isAdmin()) {
            JMenuItem products = new JMenuItem("Products");
            products.addActionListener(e -> new ProductFrame().setVisible(true));
            m.add(products);
            bar.add(m);
        }
        return bar;
    }

    private JPanel buildTop() {
        JPanel p = new JPanel(new BorderLayout(8, 0));
        JLabel l = new JLabel("Scan barcode / type item name  (F2)");
        l.setFont(l.getFont().deriveFont(Font.BOLD));
        scanField.setFont(scanField.getFont().deriveFont(22f));
        scanField.putClientProperty("JTextField.placeholderText", "Barcode or name, press Enter  |  3*1001 = qty 3");
        scanField.addActionListener(e -> onScan());
        p.add(l, BorderLayout.NORTH);
        p.add(scanField, BorderLayout.CENTER);
        return p;
    }

    private JScrollPane buildTable() {
        table.setRowHeight(34);
        table.setFont(table.getFont().deriveFont(16f));
        table.getTableHeader().setFont(table.getFont().deriveFont(Font.BOLD));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        DefaultTableCellRenderer right = new DefaultTableCellRenderer();
        right.setHorizontalAlignment(SwingConstants.RIGHT);
        for (int c = 2; c < 6; c++) table.getColumnModel().getColumn(c).setCellRenderer(right);
        table.getColumnModel().getColumn(0).setMaxWidth(50);
        table.getColumnModel().getColumn(1).setPreferredWidth(360);
        return new JScrollPane(table);
    }

    private JPanel buildRight() {
        JPanel p = new JPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setPreferredSize(new Dimension(330, 0));
        p.setBorder(BorderFactory.createTitledBorder("Bill Summary"));

        p.add(row("Subtotal", subLbl));
        p.add(row("Tax", taxLbl));
        p.add(row("Discount", discLbl));
        p.add(Box.createVerticalStrut(12));

        JLabel tl = new JLabel("TOTAL (Rs.)");
        tl.setAlignmentX(Component.LEFT_ALIGNMENT);
        p.add(tl);
        totalLbl.setFont(totalLbl.getFont().deriveFont(Font.BOLD, 44f));
        totalLbl.setForeground(new Color(0x1B8A8F));
        totalLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        totalLbl.setMaximumSize(new Dimension(Integer.MAX_VALUE, 70));
        p.add(totalLbl);
        p.add(Box.createVerticalStrut(18));

        p.add(button("Pay & Print  (F12)", new Color(0x1B8A8F), e -> pay()));
        p.add(Box.createVerticalStrut(8));
        p.add(button("Hold Bill  (F6)", new Color(0xE67E22), e -> holdBill()));
        p.add(Box.createVerticalStrut(8));
        styleButton(resumeBtn, null, e -> resumeBill());
        p.add(resumeBtn);
        p.add(Box.createVerticalStrut(8));
        p.add(button("Change Qty  (F4)", null, e -> changeQty()));
        p.add(Box.createVerticalStrut(8));
        p.add(button("Bill Discount  (F8)", null, e -> billDiscount()));
        p.add(Box.createVerticalStrut(8));
        p.add(button("Remove Item  (Del)", null, e -> removeSelected()));
        p.add(Box.createVerticalStrut(8));
        p.add(button("New Bill  (F5)", new Color(0xC0392B), e -> newBillConfirm()));
        p.add(Box.createVerticalGlue());
        return p;
    }

    private JPanel buildBottom() {
        JPanel p = new JPanel(new BorderLayout());
        statusLbl.setForeground(new Color(0x555555));
        p.add(statusLbl, BorderLayout.WEST);
        JLabel keys = new JLabel("F2 Search | F4 Qty | F5 New | F6 Hold | F7 Resume | F8 Discount | F12 Pay | Del Remove");
        keys.setForeground(Color.GRAY);
        p.add(keys, BorderLayout.EAST);
        return p;
    }

    private static JLabel value(String s) {
        JLabel l = new JLabel(s, SwingConstants.RIGHT);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 17f));
        return l;
    }

    private static JPanel row(String name, JLabel val) {
        JPanel r = new JPanel(new BorderLayout());
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, 32));
        r.setAlignmentX(Component.LEFT_ALIGNMENT);
        r.add(new JLabel(name), BorderLayout.WEST);
        r.add(val, BorderLayout.EAST);
        return r;
    }

    private static JButton button(String text, Color bg, java.awt.event.ActionListener al) {
        JButton b = new JButton(text);
        styleButton(b, bg, al);
        return b;
    }

    private static void styleButton(JButton b, Color bg, java.awt.event.ActionListener al) {
        b.setFont(b.getFont().deriveFont(Font.BOLD, 15f));
        b.setMaximumSize(new Dimension(Integer.MAX_VALUE, 46));
        b.setAlignmentX(Component.LEFT_ALIGNMENT);
        b.setFocusable(false);               // keeps focus in the scan field
        if (bg != null) { b.setBackground(bg); b.setForeground(Color.WHITE); }
        b.addActionListener(al);
    }

    private void bindKeys() {
        JRootPane rp = getRootPane();
        bind(rp, "F2", () -> { scanField.requestFocusInWindow(); scanField.selectAll(); });
        bind(rp, "F4", this::changeQty);
        bind(rp, "F5", this::newBillConfirm);
        bind(rp, "F6", this::holdBill);
        bind(rp, "F7", this::resumeBill);
        bind(rp, "F8", this::billDiscount);
        bind(rp, "F12", this::pay);
        bind(rp, "DELETE", this::removeSelected);
    }

    private static void bind(JRootPane rp, String key, Runnable r) {
        rp.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key), key);
        rp.getActionMap().put(key, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) { r.run(); }
        });
    }

    // ---------- Actions ----------
    private void onScan() {
        String text = scanField.getText().trim();
        scanField.setText("");
        if (text.isEmpty()) return;

        BigDecimal qty = BigDecimal.ONE;
        int star = text.indexOf('*');
        if (star > 0) {
            try {
                qty = new BigDecimal(text.substring(0, star).trim());
                text = text.substring(star + 1).trim();
            } catch (NumberFormatException ignored) { /* treat as normal text */ }
        }
        if (qty.signum() <= 0) { status("Quantity must be more than 0"); return; }

        Optional<Product> byCode = productDao.findByBarcode(text);
        if (byCode.isPresent()) { addProduct(byCode.get(), qty); return; }

        List<Product> found = productDao.search(text);
        if (found.isEmpty()) {
            status("Item not found: " + text);
            Toolkit.getDefaultToolkit().beep();
        } else if (found.size() == 1) {
            addProduct(found.get(0), qty);
        } else {
            Object pick = JOptionPane.showInputDialog(this, "Select item", "Search results",
                    JOptionPane.PLAIN_MESSAGE, null, found.toArray(), found.get(0));
            if (pick instanceof Product p) addProduct(p, qty);
        }
        scanField.requestFocusInWindow();
    }

    private void addProduct(Product p, BigDecimal qty) {
        BillItem existing = null;
        for (BillItem it : model.items) {
            if (it.getProduct().id().equals(p.id())) { existing = it; break; }
        }
        BigDecimal newQty = qty;
        if (existing != null) { existing.setQty(existing.getQty().add(qty)); newQty = existing.getQty(); }
        else model.items.add(new BillItem(p, qty));

        if (p.stock().compareTo(newQty) < 0) status("Warning: only " + p.stock().stripTrailingZeros().toPlainString() + " in stock for " + p.name());
        else status("Added: " + p.name());
        refresh();
        int last = model.items.indexOf(existing != null ? existing : model.items.get(model.items.size() - 1));
        table.getSelectionModel().setSelectionInterval(last, last);
    }

    private void changeQty() {
        int row = table.getSelectedRow();
        if (row < 0) { status("Select an item first"); return; }
        BillItem it = model.items.get(row);
        String s = JOptionPane.showInputDialog(this, "New quantity for " + it.getProduct().name(),
                it.getQty().stripTrailingZeros().toPlainString());
        if (s == null) return;
        try {
            BigDecimal q = new BigDecimal(s.trim());
            if (q.signum() <= 0) { status("Quantity must be more than 0"); return; }
            it.setQty(q);
            refresh();
        } catch (NumberFormatException ex) { status("Invalid number"); }
        scanField.requestFocusInWindow();
    }

    private void removeSelected() {
        int row = table.getSelectedRow();
        if (row < 0) return;
        model.items.remove(row);
        refresh();
        scanField.requestFocusInWindow();
    }

    private void billDiscount() {
        if (model.items.isEmpty()) { status("Add items first"); return; }
        String s = JOptionPane.showInputDialog(this, "Bill discount amount (Rs.)", billDiscount.toPlainString());
        if (s == null) return;
        try {
            BigDecimal d = new BigDecimal(s.trim());
            Totals noDisc = BillCalculator.calculate(model.items, BigDecimal.ZERO, TAX_INCLUSIVE);
            if (d.signum() < 0 || d.compareTo(noDisc.subtotal().add(noDisc.tax())) > 0) {
                status("Discount must be between 0 and the bill amount");
                return;
            }
            billDiscount = d;
            refresh();
        } catch (NumberFormatException ex) { status("Invalid number"); }
        scanField.requestFocusInWindow();
    }

    private void newBillConfirm() {
        if (!model.items.isEmpty()) {
            int ok = JOptionPane.showConfirmDialog(this, "Clear the current bill?", "New Bill", JOptionPane.YES_NO_OPTION);
            if (ok != JOptionPane.YES_OPTION) return;
        }
        newBill();
    }

    private void newBill() {
        model.items.clear();
        billDiscount = BigDecimal.ZERO;
        refresh();
        scanField.requestFocusInWindow();
    }

    private void holdBill() {
        if (model.items.isEmpty()) { status("Nothing to hold - bill is empty"); return; }
        String def = "Hold #" + (heldDao.count() + 1);
        String label = JOptionPane.showInputDialog(this, "Name / token for this bill (customer name, token no.)", def);
        if (label == null) return;
        if (label.isBlank()) label = def;
        try {
            heldDao.hold(label.trim(), new ArrayList<>(model.items), billDiscount);
            newBill();
            updateResumeButton();
            status("Bill held: " + label.trim());
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(this, "Could not hold bill:\n" + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void resumeBill() {
        List<HeldSummary> held = heldDao.list();
        if (held.isEmpty()) { status("No held bills"); return; }

        JList<HeldSummary> list = new JList<>(held.toArray(new HeldSummary[0]));
        list.setSelectedIndex(0);
        list.setFont(list.getFont().deriveFont(16f));
        list.setVisibleRowCount(Math.min(8, held.size()));
        JScrollPane sp = new JScrollPane(list);
        sp.setPreferredSize(new Dimension(520, 220));

        String[] opts = {"Resume", "Delete", "Cancel"};
        int ch = JOptionPane.showOptionDialog(this, sp, "Held bills", JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE, null, opts, opts[0]);
        HeldSummary sel = list.getSelectedValue();
        if (sel == null || ch < 0 || ch == 2) return;

        if (ch == 1) {   // delete a held bill
            int ok = JOptionPane.showConfirmDialog(this, "Delete held bill \"" + sel.label() + "\"? This cannot be undone.",
                    "Delete", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok == JOptionPane.YES_OPTION) {
                heldDao.delete(sel.id());
                updateResumeButton();
                status("Deleted held bill: " + sel.label());
            }
            return;
        }

        // If the counter already has a bill open, park it first so nothing is lost.
        if (!model.items.isEmpty()) {
            int ok = JOptionPane.showConfirmDialog(this,
                    "The current bill is not empty.\nHold it first and resume \"" + sel.label() + "\"?",
                    "Resume", JOptionPane.YES_NO_OPTION);
            if (ok != JOptionPane.YES_OPTION) return;
            heldDao.hold("Hold #" + (heldDao.count() + 1), new ArrayList<>(model.items), billDiscount);
        }

        Optional<HeldBill> hb = heldDao.resume(sel.id(), productDao);
        if (hb.isEmpty()) { status("That held bill is no longer available"); updateResumeButton(); return; }
        model.items.clear();
        model.items.addAll(hb.get().items());
        billDiscount = hb.get().discount();
        refresh();
        updateResumeButton();
        if (!hb.get().missing().isEmpty())
            status("Resumed: " + sel.label() + " (" + hb.get().missing().size() + " deleted item(s) skipped)");
        else status("Resumed: " + sel.label());
        scanField.requestFocusInWindow();
    }

    private void updateResumeButton() {
        int n = heldDao.count();
        resumeBtn.setText(n > 0 ? "Resume Bill  (F7)  [" + n + " held]" : "Resume Bill  (F7)");
    }

    private void pay() {
        if (model.items.isEmpty()) { status("Bill is empty"); return; }
        Totals t = calc();
        String[] opts = {"Cash", "UPI", "Card", "Cancel"};
        int ch = JOptionPane.showOptionDialog(this, "Total: Rs. " + t.grandTotal() + "\nSelect payment mode",
                "Payment", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
        if (ch < 0 || ch == 3) return;
        String mode = opts[ch];

        if (ch == 0) {
            String s = JOptionPane.showInputDialog(this, "Cash received (Rs.)", t.grandTotal().toPlainString());
            if (s == null) return;
            try {
                BigDecimal received = new BigDecimal(s.trim());
                if (received.compareTo(t.grandTotal()) < 0) { status("Cash received is less than total"); return; }
                BigDecimal change = received.subtract(t.grandTotal());
                if (change.signum() > 0)
                    JOptionPane.showMessageDialog(this, "Return change: Rs. " + change.toPlainString(), "Change", JOptionPane.INFORMATION_MESSAGE);
            } catch (NumberFormatException ex) { status("Invalid amount"); return; }
        }

        try {
            List<BillItem> snapshot = new ArrayList<>(model.items);
            SavedBill saved = billDao.save(snapshot, t, mode, "admin", TAX_INCLUSIVE);
            showReceipt(ReceiptFormatter.format(saved, snapshot, t, mode, TAX_INCLUSIVE));
            newBill();
            status("Saved " + saved.billNo());
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(this, "Could not save bill:\n" + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void showReceipt(String text) {
        JTextArea area = new JTextArea(text);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 13));
        area.setEditable(false);
        JOptionPane.showMessageDialog(this, new JScrollPane(area), "Receipt (printing comes next)", JOptionPane.PLAIN_MESSAGE);
    }

    // ---------- helpers ----------
    private Totals calc() { return BillCalculator.calculate(model.items, billDiscount, TAX_INCLUSIVE); }

    private void refresh() {
        model.fireTableDataChanged();
        Totals t = calc();
        subLbl.setText(t.subtotal().toPlainString());
        taxLbl.setText(t.tax().toPlainString());
        discLbl.setText(t.discount().toPlainString());
        totalLbl.setText(t.grandTotal().toPlainString());
    }

    private void status(String msg) { statusLbl.setText(msg); }

    // ---------- table model ----------
    private static class ItemTableModel extends AbstractTableModel {
        final List<BillItem> items = new ArrayList<>();
        private final String[] cols = {"#", "Item", "Qty", "Rate", "Tax %", "Total"};

        @Override public int getRowCount() { return items.size(); }
        @Override public int getColumnCount() { return cols.length; }
        @Override public String getColumnName(int c) { return cols[c]; }
        @Override public Object getValueAt(int r, int c) {
            BillItem it = items.get(r);
            return switch (c) {
                case 0 -> r + 1;
                case 1 -> it.getProduct().name();
                case 2 -> it.getQty().stripTrailingZeros().toPlainString();
                case 3 -> it.getRate().toPlainString();
                case 4 -> it.getTaxPercent().stripTrailingZeros().toPlainString();
                default -> BillCalculator.lineTotal(it, TAX_INCLUSIVE).toPlainString();
            };
        }
    }
}
