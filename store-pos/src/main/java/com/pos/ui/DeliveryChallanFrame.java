package com.pos.ui;

import com.pos.dao.DeliveryChallanDao;
import com.pos.model.Product;
import com.pos.security.UserSession;
import com.pos.dao.ProductDao;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.util.ArrayList;
import java.util.List;

/** First-stage DC creation screen. Saving a draft does not deduct stock. */
public class DeliveryChallanFrame extends JFrame {

    private static final DecimalFormat MONEY = new DecimalFormat("#,##0.00");

    private final ProductDao productDao = new ProductDao();
    private final DeliveryChallanDao dcDao = new DeliveryChallanDao();
    private final List<DeliveryChallanDao.DcLine> lines = new ArrayList<>();

    private final JTextField customerName = new JTextField();
    private final JTextField customerPhone = new JTextField();
    private final JTextArea deliveryAddress = new JTextArea(2, 20);
    private final JTextArea notes = new JTextArea(2, 20);
    private final JComboBox<Product> productCombo = new JComboBox<>();
    private final JTextField qtyField = new JTextField("1", 8);
    private final JTextField rateField = new JTextField(10);
    private final JLabel totalLabel = new JLabel("₹ 0.00");
    private final JLabel itemCountLabel = new JLabel("0 items");
    private final DefaultTableModel tableModel = new DefaultTableModel(
            new Object[]{"Product", "Quantity", "Rate (₹)", "Amount (₹)"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable itemTable = new JTable(tableModel);

    public DeliveryChallanFrame() {
        super("Prixo Billing | Create Delivery Challan");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1180, 790);
        setMinimumSize(new Dimension(1020, 700));
        setLocationRelativeTo(null);
        getContentPane().setBackground(UITheme.CANVAS);
        setLayout(new BorderLayout(0, 0));
        add(buildHeader(), BorderLayout.NORTH);
        add(buildBody(), BorderLayout.CENTER);
        add(buildFooter(), BorderLayout.SOUTH);
        loadProducts();
    }

    private JComponent buildHeader() {
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(Color.WHITE);
        header.setBorder(new EmptyBorder(22, 28, 20, 28));
        header.add(UITheme.pageHeader("Create Delivery Challan",
                "Prepare goods for delivery. Stock is adjusted only when the DC is dispatched."), BorderLayout.WEST);

        JPanel status = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 5));
        status.setOpaque(false);
        JLabel draft = new JLabel("  DRAFT  ");
        draft.setOpaque(true);
        draft.setBackground(new Color(255, 244, 220));
        draft.setForeground(new Color(150, 98, 18));
        draft.setFont(draft.getFont().deriveFont(Font.BOLD, 11f));
        draft.setBorder(new EmptyBorder(7, 8, 7, 8));
        status.add(draft);
        header.add(status, BorderLayout.EAST);
        return header;
    }

    private JComponent buildBody() {
        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(18, 26, 18, 26));
        body.add(buildCustomerCard(), BorderLayout.NORTH);
        body.add(buildItemsCard(), BorderLayout.CENTER);
        return body;
    }

    private JPanel buildCustomerCard() {
        JPanel card = cardPanel();
        card.setLayout(new BorderLayout(0, 14));
        card.add(sectionTitle("Customer & Delivery Details", "Enter the recipient and delivery location"), BorderLayout.NORTH);

        JPanel fields = new JPanel(new GridBagLayout());
        fields.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(4, 6, 8, 12);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1;

        addField(fields, g, 0, 0, "Customer Name *", customerName, 1);
        addField(fields, g, 1, 0, "Mobile Number", customerPhone, 1);
        addField(fields, g, 0, 1, "Delivery Address", scroll(deliveryAddress), 1);
        addField(fields, g, 1, 1, "Notes / Instructions", scroll(notes), 1);
        card.add(fields, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildItemsCard() {
        JPanel card = cardPanel();
        card.setLayout(new BorderLayout(0, 14));
        card.add(sectionTitle("DC Items", "Add the products and quantities to be delivered"), BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setOpaque(false);
        JPanel entry = new JPanel(new GridBagLayout());
        entry.setOpaque(false);
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(3, 4, 3, 8);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.gridy = 0;
        g.gridx = 0; g.weightx = 1.0;
        entry.add(fieldBlock("Select Product", productCombo), g);
        g.gridx = 1; g.weightx = 0;
        entry.add(fieldBlock("Quantity", qtyField), g);
        g.gridx = 2;
        entry.add(fieldBlock("Rate (₹)", rateField), g);
        g.gridx = 3;
        JButton addButton = new JButton("+ Add Item");
        UITheme.stylePrimary(addButton);
        addButton.addActionListener(e -> addItem());
        JPanel addWrap = new JPanel(new BorderLayout());
        addWrap.setOpaque(false);
        addWrap.add(addButton, BorderLayout.SOUTH);
        entry.add(addWrap, g);
        content.add(entry, BorderLayout.NORTH);

        UITheme.styleTable(itemTable);
        itemTable.setRowHeight(38);
        itemTable.getColumnModel().getColumn(0).setPreferredWidth(430);
        itemTable.getColumnModel().getColumn(1).setPreferredWidth(110);
        itemTable.getColumnModel().getColumn(2).setPreferredWidth(130);
        itemTable.getColumnModel().getColumn(3).setPreferredWidth(150);
        JScrollPane tableScroll = new JScrollPane(itemTable);
        tableScroll.setBorder(BorderFactory.createLineBorder(UITheme.BORDER));
        content.add(tableScroll, BorderLayout.CENTER);

        JPanel lower = new JPanel(new BorderLayout());
        lower.setOpaque(false);
        JButton remove = new JButton("Remove Selected");
        UITheme.styleSecondary(remove);
        remove.addActionListener(e -> removeSelected());
        lower.add(remove, BorderLayout.WEST);
        JPanel total = new JPanel();
        total.setOpaque(false);
        total.setLayout(new BoxLayout(total, BoxLayout.Y_AXIS));
        itemCountLabel.setForeground(UITheme.MUTED);
        itemCountLabel.setAlignmentX(Component.RIGHT_ALIGNMENT);
        totalLabel.setForeground(UITheme.NAVY);
        totalLabel.setFont(totalLabel.getFont().deriveFont(Font.BOLD, 23f));
        totalLabel.setAlignmentX(Component.RIGHT_ALIGNMENT);
        total.add(itemCountLabel);
        total.add(Box.createVerticalStrut(3));
        total.add(totalLabel);
        lower.add(total, BorderLayout.EAST);
        content.add(lower, BorderLayout.SOUTH);

        card.add(content, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Color.WHITE);
        footer.setBorder(new EmptyBorder(15, 28, 16, 28));
        JLabel hint = new JLabel("Draft DC will not change stock. Dispatch it later to deduct stock.");
        hint.setForeground(UITheme.MUTED);
        footer.add(hint, BorderLayout.WEST);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        JButton clear = new JButton("Clear Form");
        UITheme.styleSecondary(clear);
        clear.addActionListener(e -> clearForm());
        JButton save = new JButton("Save DC as Draft");
        UITheme.stylePrimary(save);
        save.addActionListener(e -> saveDraft());
        buttons.add(clear);
        buttons.add(save);
        footer.add(buttons, BorderLayout.EAST);
        return footer;
    }

    private JPanel cardPanel() {
        JPanel panel = new JPanel();
        panel.setBackground(Color.WHITE);
        panel.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UITheme.BORDER), new EmptyBorder(17, 18, 17, 18)));
        return panel;
    }

    private JPanel sectionTitle(String title, String subtitle) {
        JPanel panel = new JPanel();
        panel.setOpaque(false);
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        JLabel heading = new JLabel(title);
        heading.setForeground(UITheme.NAVY);
        heading.setFont(heading.getFont().deriveFont(Font.BOLD, 16f));
        JLabel sub = new JLabel(subtitle);
        sub.setForeground(UITheme.MUTED);
        sub.setFont(sub.getFont().deriveFont(12f));
        sub.setBorder(new EmptyBorder(3, 0, 0, 0));
        panel.add(heading);
        panel.add(sub);
        return panel;
    }

    private JPanel fieldBlock(String label, JComponent field) {
        JPanel panel = new JPanel(new BorderLayout(0, 6));
        panel.setOpaque(false);
        JLabel title = new JLabel(label);
        title.setForeground(UITheme.MUTED);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 11f));
        panel.add(title, BorderLayout.NORTH);
        panel.add(field, BorderLayout.CENTER);
        return panel;
    }

    private void addField(JPanel parent, GridBagConstraints g, int x, int y,
                          String label, JComponent field, int span) {
        g.gridx = x;
        g.gridy = y;
        g.gridwidth = span;
        g.weightx = 1;
        parent.add(fieldBlock(label, field), g);
        g.gridwidth = 1;
    }

    private JScrollPane scroll(JTextArea area) {
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        area.setBorder(new EmptyBorder(7, 8, 7, 8));
        JScrollPane pane = new JScrollPane(area);
        pane.setPreferredSize(new Dimension(300, 58));
        return pane;
    }

    private void loadProducts() {
        try {
            productCombo.removeAllItems();
            for (Product product : productDao.all()) productCombo.addItem(product);
            if (productCombo.getItemCount() == 0) {
                JOptionPane.showMessageDialog(this, "No active products found. Add products before creating a DC.",
                        "Products Required", JOptionPane.INFORMATION_MESSAGE);
            }
            updateRateFromProduct();
            productCombo.addActionListener(e -> updateRateFromProduct());
        } catch (RuntimeException ex) {
            showError("Could not load products", ex);
        }
    }

    private void updateRateFromProduct() {
        Product selected = (Product) productCombo.getSelectedItem();
        if (selected != null) rateField.setText(selected.salePrice().toPlainString());
    }

    private void addItem() {
        Product selected = (Product) productCombo.getSelectedItem();
        if (selected == null) {
            JOptionPane.showMessageDialog(this, "Select a product first.");
            return;
        }
        try {
            BigDecimal qty = new BigDecimal(qtyField.getText().trim());
            BigDecimal rate = new BigDecimal(rateField.getText().trim());
            if (qty.compareTo(BigDecimal.ZERO) <= 0) throw new IllegalArgumentException("Quantity must be greater than zero.");
            if (rate.compareTo(BigDecimal.ZERO) < 0) throw new IllegalArgumentException("Rate cannot be negative.");

            for (int i = 0; i < lines.size(); i++) {
                DeliveryChallanDao.DcLine old = lines.get(i);
                if (old.productId().equals(selected.id()) && old.rate().compareTo(rate) == 0) {
                    lines.set(i, new DeliveryChallanDao.DcLine(old.productId(), old.productName(), old.qty().add(qty), old.rate(), old.taxPercent()));
                    refreshTable();
                    qtyField.setText("1");
                    return;
                }
            }
            lines.add(new DeliveryChallanDao.DcLine(selected.id(), selected.name(), qty, rate, selected.taxPercent()));
            refreshTable();
            qtyField.setText("1");
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Enter valid quantity and rate.", "Invalid Input", JOptionPane.WARNING_MESSAGE);
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Invalid Input", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void removeSelected() {
        int row = itemTable.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select an item to remove.");
            return;
        }
        lines.remove(itemTable.convertRowIndexToModel(row));
        refreshTable();
    }

    private void refreshTable() {
        tableModel.setRowCount(0);
        BigDecimal total = BigDecimal.ZERO;
        for (DeliveryChallanDao.DcLine line : lines) {
            BigDecimal amount = line.qty().multiply(line.rate());
            total = total.add(amount);
            tableModel.addRow(new Object[]{line.productName(), line.qty().stripTrailingZeros().toPlainString(),
                    MONEY.format(line.rate()), MONEY.format(amount)});
        }
        itemCountLabel.setText(lines.size() + (lines.size() == 1 ? " product" : " products"));
        totalLabel.setText("₹ " + MONEY.format(total));
    }

    private void saveDraft() {
        try {
            UserSession user = UserSession.current();
            String createdBy = user == null ? "SYSTEM" : user.username();
            DeliveryChallanDao.SavedDc saved = dcDao.saveDraft(
                    customerName.getText(), customerPhone.getText(), deliveryAddress.getText(),
                    notes.getText(), createdBy, lines);
            JOptionPane.showMessageDialog(this,
                    "Delivery Challan saved successfully.\nDC Number: " + saved.dcNo()
                            + "\nStatus: DRAFT\n\nStock has not been changed.",
                    "DC Saved", JOptionPane.INFORMATION_MESSAGE);
            clearForm();
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Check DC Details", JOptionPane.WARNING_MESSAGE);
        } catch (RuntimeException ex) {
            showError("Could not save Delivery Challan", ex);
        }
    }

    private void clearForm() {
        customerName.setText("");
        customerPhone.setText("");
        deliveryAddress.setText("");
        notes.setText("");
        qtyField.setText("1");
        lines.clear();
        refreshTable();
        updateRateFromProduct();
        customerName.requestFocusInWindow();
    }

    private void showError(String title, Exception ex) {
        String message = ex.getMessage() == null ? ex.toString() : ex.getMessage();
        JOptionPane.showMessageDialog(this, message, title, JOptionPane.ERROR_MESSAGE);
    }
}
