
package com.pos.ui;

import com.pos.dao.LedgerDao;
import com.pos.model.Ledger;
import com.pos.model.LedgerGroup;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

public class SupplierFrame extends JFrame {

    private static final Color NAVY = new Color(22, 35, 62);
    private static final Color TEAL = new Color(0, 160, 145);
    private static final Color BG = new Color(244, 247, 251);
    private static final Color WHITE = Color.WHITE;
    private static final Color TEXT = new Color(40, 50, 65);
    private static final Color MUTED = new Color(120, 132, 148);
    private static final Color BORDER = new Color(225, 231, 239);
    private static final Color RED = new Color(210, 65, 65);

    private final LedgerDao dao = new LedgerDao();

    private LedgerGroup creditorGroup;
    private Ledger editingLedger;

    private final JTextField nameField = new JTextField();
    private final JTextField phoneField = new JTextField();
    private final JTextField emailField = new JTextField();
    private final JTextField gstinField = new JTextField();
    private final JTextField openingField = new JTextField("0");
    private final JTextField creditField = new JTextField("0");
    private final JTextField searchField = new JTextField();

    private final JTextArea addressField = new JTextArea(2, 20);

    private final JComboBox<String> balanceType =
            new JComboBox<>(new String[]{"CREDIT", "DEBIT"});

    private final DefaultTableModel tableModel =
            new DefaultTableModel(
                    new String[]{
                        "LEDGER CODE",
                        "SUPPLIER NAME",
                        "MOBILE",
                        "EMAIL",
                        "GSTIN",
                        "OPENING BALANCE",
                        "TYPE",
                        "CREDIT LIMIT"
                    }, 0
            ) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return false;
                }
            };

    private final JTable table = new JTable(tableModel);

    public SupplierFrame() {

        if (UserSession.current() == null
                || !UserSession.current().isAdmin()) {

            JOptionPane.showMessageDialog(
                    null,
                    "Admin access required."
            );

            dispose();
            return;
        }

        setTitle("Prixo Billing - Supplier Management");
        setSize(1400, 900);
        setMinimumSize(new Dimension(1100, 700));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        buildUI();
        loadCreditorGroup();
        loadSuppliers();
    }

    // =====================================
    // MAIN UI
    // =====================================

    private void buildUI() {

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG);

        root.add(buildHeader(), BorderLayout.NORTH);

        // Small gap between compact form and large table
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBackground(BG);
        content.setBorder(new EmptyBorder(18, 24, 20, 24));

        content.add(buildFormCard(), BorderLayout.NORTH);

        // Table gets all remaining vertical space
        content.add(buildTableCard(), BorderLayout.CENTER);

        root.add(content, BorderLayout.CENTER);

        setContentPane(root);
    }

    // =====================================
    // HEADER
    // =====================================

    private JPanel buildHeader() {

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(NAVY);
        header.setBorder(new EmptyBorder(18, 28, 18, 28));

        JLabel title = new JLabel("Supplier Management");
        title.setForeground(WHITE);
        title.setFont(new Font("Segoe UI", Font.BOLD, 25));

        JLabel subtitle = new JLabel(
                "Manage supplier details, balances and purchase contacts"
        );

        subtitle.setForeground(new Color(190, 205, 220));
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));

        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));

        heading.add(title);
        heading.add(Box.createVerticalStrut(4));
        heading.add(subtitle);

        JLabel tag = new JLabel("SUPPLIERS");
        tag.setForeground(WHITE);
        tag.setFont(new Font("Segoe UI", Font.BOLD, 12));
        tag.setOpaque(true);
        tag.setBackground(TEAL);
        tag.setBorder(new EmptyBorder(9, 16, 9, 16));

        header.add(heading, BorderLayout.WEST);
        header.add(tag, BorderLayout.EAST);

        return header;
    }

    // =====================================
    // COMPACT SUPPLIER FORM
    // =====================================

    private JPanel buildFormCard() {

        JPanel card = createCard();
        card.setLayout(new BorderLayout(0, 10));

        JLabel heading = new JLabel("Supplier Details");
        heading.setFont(new Font("Segoe UI", Font.BOLD, 17));
        heading.setForeground(NAVY);

        JLabel hint = new JLabel(
                "Add or update supplier information"
        );

        hint.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        hint.setForeground(MUTED);

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));

        top.add(heading);
        top.add(Box.createVerticalStrut(3));
        top.add(hint);

        card.add(top, BorderLayout.NORTH);

        JPanel fields = new JPanel(new GridBagLayout());
        fields.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();

        gbc.insets = new Insets(4, 6, 4, 8);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;

        addField(fields, gbc, "Supplier Name *",
                nameField, 0, 0);

        addField(fields, gbc, "Mobile Number",
                phoneField, 1, 0);

        addField(fields, gbc, "Email Address",
                emailField, 2, 0);

        addField(fields, gbc, "GSTIN",
                gstinField, 0, 1);

        addField(fields, gbc, "Opening Balance",
                openingField, 1, 1);

        addField(fields, gbc, "Balance Type",
                balanceType, 2, 1);

        addField(fields, gbc, "Credit Limit",
                creditField, 0, 2);

        // Compact address field
        gbc.gridx = 1;
        gbc.gridy = 2;
        gbc.weightx = 0;

        JPanel addressLabel = new JPanel(new BorderLayout());
        addressLabel.setOpaque(false);
        addressLabel.add(fieldLabel("Address"), BorderLayout.NORTH);

        fields.add(addressLabel, gbc);

        addressField.setFont(
                new Font("Segoe UI", Font.PLAIN, 14)
        );

        addressField.setLineWrap(true);
        addressField.setWrapStyleWord(true);

        addressField.setBorder(
                new EmptyBorder(5, 8, 5, 8)
        );

        JScrollPane addressScroll = new JScrollPane(addressField);

        addressScroll.setPreferredSize(
                new Dimension(220, 52)
        );

        gbc.gridx = 2;
        gbc.weightx = 1;

        fields.add(addressScroll, gbc);

        card.add(fields, BorderLayout.CENTER);

        JButton clear = createButton(
                "Clear",
                new Color(235, 239, 245),
                TEXT
        );

        JButton save = createButton(
                "+ Save Supplier",
                TEAL,
                WHITE
        );

        clear.addActionListener(e -> clearForm());
        save.addActionListener(e -> saveSupplier());

        JPanel buttons = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 8, 0)
        );

        buttons.setOpaque(false);
        buttons.add(clear);
        buttons.add(save);

        card.add(buttons, BorderLayout.SOUTH);

        return card;
    }

    // =====================================
    // LARGE SUPPLIER TABLE
    // =====================================

    private JPanel buildTableCard() {

        JPanel card = createCard();
        card.setLayout(new BorderLayout(0, 14));

        JPanel top = new JPanel(new BorderLayout(15, 0));
        top.setOpaque(false);

        JLabel heading = new JLabel("Supplier List");
        heading.setFont(new Font("Segoe UI", Font.BOLD, 19));
        heading.setForeground(NAVY);

        searchField.setFont(
                new Font("Segoe UI", Font.PLAIN, 14)
        );

        searchField.setPreferredSize(
                new Dimension(300, 38)
        );

        searchField.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BORDER),
                        new EmptyBorder(6, 10, 6, 10)
                )
        );

        searchField.setToolTipText(
                "Search supplier name, mobile or GSTIN"
        );

        searchField.getDocument().addDocumentListener(
                new DocumentListener() {

                    public void insertUpdate(DocumentEvent e) {
                        loadSuppliers();
                    }

                    public void removeUpdate(DocumentEvent e) {
                        loadSuppliers();
                    }

                    public void changedUpdate(DocumentEvent e) {
                        loadSuppliers();
                    }
                }
        );

        top.add(heading, BorderLayout.WEST);
        top.add(searchField, BorderLayout.EAST);

        card.add(top, BorderLayout.NORTH);

        // Larger and more readable table
        table.setFont(
                new Font("Segoe UI", Font.PLAIN, 15)
        );

        table.setRowHeight(46);

        table.setSelectionBackground(
                new Color(220, 244, 240)
        );

        table.setSelectionForeground(TEXT);
        table.setGridColor(BORDER);
        table.setShowVerticalLines(false);
        table.setFillsViewportHeight(true);

        table.setAutoResizeMode(
                JTable.AUTO_RESIZE_SUBSEQUENT_COLUMNS
        );

        table.getTableHeader().setFont(
                new Font("Segoe UI", Font.BOLD, 13)
        );

        table.getTableHeader().setBackground(
                new Color(239, 243, 248)
        );

        table.getTableHeader().setForeground(NAVY);

        table.getTableHeader().setPreferredSize(
                new Dimension(0, 44)
        );

        table.getColumnModel().getColumn(0).setPreferredWidth(125);
        table.getColumnModel().getColumn(1).setPreferredWidth(190);
        table.getColumnModel().getColumn(2).setPreferredWidth(125);
        table.getColumnModel().getColumn(3).setPreferredWidth(200);
        table.getColumnModel().getColumn(4).setPreferredWidth(160);
        table.getColumnModel().getColumn(5).setPreferredWidth(145);
        table.getColumnModel().getColumn(6).setPreferredWidth(100);
        table.getColumnModel().getColumn(7).setPreferredWidth(130);

        JScrollPane scroll = new JScrollPane(table);

        scroll.setBorder(
                BorderFactory.createLineBorder(BORDER)
        );

        card.add(scroll, BorderLayout.CENTER);

        JButton edit = createButton(
                "Edit Selected",
                NAVY,
                WHITE
        );

        JButton deactivate = createButton(
                "Deactivate",
                RED,
                WHITE
        );

        edit.addActionListener(e -> editSupplier());
        deactivate.addActionListener(e -> deactivateSupplier());

        JPanel actions = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 10, 0)
        );

        actions.setOpaque(false);
        actions.add(edit);
        actions.add(deactivate);

        card.add(actions, BorderLayout.SOUTH);

        table.addMouseListener(
                new java.awt.event.MouseAdapter() {

                    @Override
                    public void mouseClicked(
                            java.awt.event.MouseEvent e
                    ) {

                        if (e.getClickCount() == 2) {
                            editSupplier();
                        }
                    }
                }
        );

        return card;
    }

    // =====================================
    // COMMON UI HELPERS
    // =====================================

    private JPanel createCard() {

        JPanel panel = new JPanel();

        panel.setBackground(WHITE);

        panel.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BORDER),
                        new EmptyBorder(12, 18, 12, 18)
                )
        );

        return panel;
    }

    private JLabel fieldLabel(String text) {

        JLabel label = new JLabel(text);

        label.setFont(
                new Font("Segoe UI", Font.BOLD, 12)
        );

        label.setForeground(MUTED);

        return label;
    }

    private void addField(
            JPanel panel,
            GridBagConstraints gbc,
            String label,
            JComponent component,
            int x,
            int y
    ) {

        gbc.gridx = x;
        gbc.gridy = y;
        gbc.weightx = 1;

        JPanel wrapper = new JPanel(
                new BorderLayout(0, 4)
        );

        wrapper.setOpaque(false);

        wrapper.add(
                fieldLabel(label),
                BorderLayout.NORTH
        );

        component.setFont(
                new Font("Segoe UI", Font.PLAIN, 14)
        );

        component.setPreferredSize(
                new Dimension(200, 34)
        );

        component.setMinimumSize(
                new Dimension(160, 34)
        );

        if (component instanceof JTextField) {

            component.setBorder(
                    BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(BORDER),
                            new EmptyBorder(5, 9, 5, 9)
                    )
            );
        }

        if (component instanceof JComboBox<?>) {
            ((JComboBox<?>) component).setBackground(WHITE);
        }

        wrapper.add(component, BorderLayout.CENTER);

        panel.add(wrapper, gbc);
    }

    private JButton createButton(
            String text,
            Color background,
            Color foreground
    ) {

        JButton button = new JButton(text);

        button.setFont(
                new Font("Segoe UI", Font.BOLD, 13)
        );

        button.setForeground(foreground);
        button.setBackground(background);
        button.setFocusPainted(false);

        button.setBorder(
                new EmptyBorder(9, 16, 9, 16)
        );

        button.setCursor(
                Cursor.getPredefinedCursor(
                        Cursor.HAND_CURSOR
                )
        );

        button.setOpaque(true);
        button.setBorderPainted(false);

        return button;
    }

    // =====================================
    // LOAD CREDITOR GROUP
    // =====================================

    private void loadCreditorGroup() {

        try {

            List<LedgerGroup> groups = dao.groups();

            for (LedgerGroup group : groups) {

                if ("CREDITORS".equalsIgnoreCase(
                        group.getCode()
                )) {

                    creditorGroup = group;
                    break;
                }
            }

            if (creditorGroup == null) {

                JOptionPane.showMessageDialog(
                        this,
                        "Sundry Creditors group not found."
                );
            }

        } catch (SQLException e) {
            showError(e);
        }
    }

    // =====================================
    // LOAD SUPPLIERS
    // =====================================

    private void loadSuppliers() {

        if (creditorGroup == null) {
            return;
        }

        try {

            List<Ledger> suppliers =
                    dao.searchByGroupCode(
                            "CREDITORS",
                            searchField.getText()
                    );

            tableModel.setRowCount(0);

            for (Ledger ledger : suppliers) {

                tableModel.addRow(new Object[]{
                    ledger.getLedgerCode(),
                    ledger.getName(),
                    ledger.getPhone(),
                    ledger.getEmail(),
                    ledger.getGstin(),
                    ledger.getOpeningBalance(),
                    ledger.getBalanceType(),
                    ledger.getCreditLimit()
                });
            }

        } catch (SQLException e) {
            showError(e);
        }
    }

    // =====================================
    // SAVE SUPPLIER
    // =====================================

    private void saveSupplier() {

        if (creditorGroup == null) {

            JOptionPane.showMessageDialog(
                    this,
                    "Supplier group is not available."
            );

            return;
        }

        String name = nameField.getText().trim();
        String phone = phoneField.getText().trim();
        String email = emailField.getText().trim();
        String gstin = gstinField.getText().trim();

        if (name.isEmpty()) {

            JOptionPane.showMessageDialog(
                    this,
                    "Please enter supplier name."
            );

            nameField.requestFocus();
            return;
        }

        if (!phone.isEmpty()
                && !phone.matches("\\d{10}")) {

            JOptionPane.showMessageDialog(
                    this,
                    "Enter a valid 10-digit mobile number."
            );

            phoneField.requestFocus();
            return;
        }

        if (!email.isEmpty()
                && !email.matches(
                        "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$"
                )) {

            JOptionPane.showMessageDialog(
                    this,
                    "Enter a valid email address."
            );

            emailField.requestFocus();
            return;
        }

        try {

            BigDecimal opening = new BigDecimal(
                    openingField.getText().trim()
            );

            BigDecimal credit = new BigDecimal(
                    creditField.getText().trim()
            );

            if (opening.compareTo(BigDecimal.ZERO) < 0
                    || credit.compareTo(BigDecimal.ZERO) < 0) {

                JOptionPane.showMessageDialog(
                        this,
                        "Opening balance and credit limit cannot be negative."
                );

                return;
            }

            Ledger ledger = editingLedger == null
                    ? new Ledger()
                    : editingLedger;

            if (editingLedger == null) {

                ledger.setLedgerCode(
                        "SUP-" + UUID.randomUUID()
                                .toString()
                                .substring(0, 8)
                                .toUpperCase()
                );
            }

            ledger.setName(name);
            ledger.setGroupId(creditorGroup.getId());
            ledger.setGroupName(creditorGroup.getName());
            ledger.setPhone(phone);
            ledger.setEmail(email);
            ledger.setGstin(gstin);
            ledger.setAddress(addressField.getText().trim());

            ledger.setOpeningBalance(opening);

            ledger.setBalanceType(
                    balanceType.getSelectedItem().toString()
            );

            ledger.setCreditLimit(credit);

            if (editingLedger == null) {
                dao.insert(ledger);
            } else {
                dao.update(ledger);
            }

            JOptionPane.showMessageDialog(
                    this,
                    editingLedger == null
                            ? "Supplier added successfully."
                            : "Supplier updated successfully."
            );

            clearForm();
            loadSuppliers();

        } catch (NumberFormatException e) {

            JOptionPane.showMessageDialog(
                    this,
                    "Enter valid numeric values for balances."
            );

        } catch (SQLException e) {
            showError(e);
        }
    }

    // =====================================
    // EDIT SUPPLIER
    // =====================================

    private void editSupplier() {

        int row = table.getSelectedRow();

        if (row < 0) {

            JOptionPane.showMessageDialog(
                    this,
                    "Please select a supplier to edit."
            );

            return;
        }

        row = table.convertRowIndexToModel(row);

        String code = tableModel.getValueAt(
                row, 0
        ).toString();

        try {

            List<Ledger> suppliers =
                    dao.searchByGroupCode("CREDITORS", "");

            editingLedger = null;

            for (Ledger ledger : suppliers) {

                if (ledger.getLedgerCode().equals(code)) {
                    editingLedger = ledger;
                    break;
                }
            }

            if (editingLedger == null) {
                return;
            }

            nameField.setText(editingLedger.getName());
            phoneField.setText(editingLedger.getPhone());
            emailField.setText(editingLedger.getEmail());
            gstinField.setText(editingLedger.getGstin());

            openingField.setText(
                    editingLedger.getOpeningBalance().toPlainString()
            );

            creditField.setText(
                    editingLedger.getCreditLimit().toPlainString()
            );

            addressField.setText(editingLedger.getAddress());

            balanceType.setSelectedItem(
                    editingLedger.getBalanceType()
            );

            nameField.requestFocus();

        } catch (SQLException e) {
            showError(e);
        }
    }

    // =====================================
    // DEACTIVATE SUPPLIER
    // =====================================

    private void deactivateSupplier() {

        int row = table.getSelectedRow();

        if (row < 0) {

            JOptionPane.showMessageDialog(
                    this,
                    "Please select a supplier."
            );

            return;
        }

        row = table.convertRowIndexToModel(row);

        String code = tableModel.getValueAt(
                row, 0
        ).toString();

        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Are you sure you want to deactivate this supplier?",
                "Confirm Deactivation",
                JOptionPane.YES_NO_OPTION
        );

        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        try {

            List<Ledger> suppliers =
                    dao.searchByGroupCode("CREDITORS", "");

            for (Ledger ledger : suppliers) {

                if (ledger.getLedgerCode().equals(code)) {

                    dao.deactivate(ledger.getId());
                    break;
                }
            }

            clearForm();
            loadSuppliers();

            JOptionPane.showMessageDialog(
                    this,
                    "Supplier deactivated successfully."
            );

        } catch (SQLException e) {
            showError(e);
        }
    }

    // =====================================
    // CLEAR FORM
    // =====================================

    private void clearForm() {

        editingLedger = null;

        nameField.setText("");
        phoneField.setText("");
        emailField.setText("");
        gstinField.setText("");

        openingField.setText("0");
        creditField.setText("0");

        addressField.setText("");

        balanceType.setSelectedItem("CREDIT");

        nameField.requestFocus();
    }

    // =====================================
    // ERROR HANDLING
    // =====================================

    private void showError(Exception e) {

        e.printStackTrace();

        JOptionPane.showMessageDialog(
                this,
                "Operation failed:\n" + e.getMessage(),
                "Prixo Billing Error",
                JOptionPane.ERROR_MESSAGE
        );
    }
}
