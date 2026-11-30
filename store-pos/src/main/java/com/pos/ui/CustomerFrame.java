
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

public class CustomerFrame extends JFrame {

    private static final Color NAVY = new Color(22, 35, 62);
    private static final Color TEAL = new Color(0, 160, 145);
    private static final Color BG = new Color(244, 247, 251);
    private static final Color WHITE = Color.WHITE;
    private static final Color TEXT = new Color(40, 50, 65);
    private static final Color MUTED = new Color(120, 132, 148);
    private static final Color BORDER = new Color(225, 231, 239);
    private static final Color RED = new Color(210, 65, 65);

    private final LedgerDao dao = new LedgerDao();

    private LedgerGroup debtorGroup;
    private Ledger editingLedger;

    private final JTextField nameField = new JTextField();
    private final JTextField phoneField = new JTextField();
    private final JTextField emailField = new JTextField();
    private final JTextField gstinField = new JTextField();
    private final JTextField openingField = new JTextField("0");
    private final JTextField creditField = new JTextField("0");
    private final JTextArea addressField = new JTextArea(3, 20);
    private final JTextField searchField = new JTextField();

    private final JComboBox<String> balanceType =
            new JComboBox<>(new String[]{"DEBIT", "CREDIT"});

    private final DefaultTableModel tableModel =
            new DefaultTableModel(
                    new String[]{
                        "LEDGER CODE",
                        "CUSTOMER NAME",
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

    public CustomerFrame() {

        if (UserSession.current() == null
                || !UserSession.current().isAdmin()) {

            JOptionPane.showMessageDialog(
                    null,
                    "Admin access required."
            );

            dispose();
            return;
        }

        setTitle("SmartPOS - Customer Management");
        setSize(1250, 780);
        setMinimumSize(new Dimension(1050, 680));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        buildUI();
        loadDebtorGroup();
        loadCustomers();
    }

    private void buildUI() {

        JPanel root = new JPanel(new BorderLayout(0, 0));
        root.setBackground(BG);

        // HEADER
        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(NAVY);
        header.setBorder(new EmptyBorder(22, 28, 22, 28));

        JLabel title = new JLabel("Customer Management");
        title.setForeground(WHITE);
        title.setFont(new Font("Segoe UI", Font.BOLD, 24));

        JLabel subtitle = new JLabel(
                "Manage customer details, balances and credit limits"
        );
        subtitle.setForeground(new Color(190, 205, 220));
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 13));

        JPanel heading = new JPanel();
        heading.setOpaque(false);
        heading.setLayout(new BoxLayout(heading, BoxLayout.Y_AXIS));
        heading.add(title);
        heading.add(Box.createVerticalStrut(5));
        heading.add(subtitle);

        header.add(heading, BorderLayout.WEST);

        JLabel tag = new JLabel("CUSTOMERS");
        tag.setForeground(WHITE);
        tag.setFont(new Font("Segoe UI", Font.BOLD, 12));
        tag.setBorder(new EmptyBorder(8, 15, 8, 15));
        tag.setOpaque(true);
        tag.setBackground(TEAL);

        header.add(tag, BorderLayout.EAST);

        root.add(header, BorderLayout.NORTH);

        // CONTENT
        JPanel content = new JPanel(new BorderLayout(0, 18));
        content.setBackground(BG);
        content.setBorder(new EmptyBorder(22, 25, 22, 25));

        content.add(buildFormCard(), BorderLayout.NORTH);
        content.add(buildTableCard(), BorderLayout.CENTER);

        root.add(content, BorderLayout.CENTER);

        setContentPane(root);
    }

    private JPanel buildFormCard() {

        JPanel card = createCard();
        card.setLayout(new BorderLayout(0, 16));

        JLabel heading = new JLabel("Customer Details");
        heading.setFont(new Font("Segoe UI", Font.BOLD, 18));
        heading.setForeground(NAVY);

        JLabel hint = new JLabel(
                "Add a new customer or update existing customer information"
        );
        hint.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        hint.setForeground(MUTED);

        JPanel top = new JPanel();
        top.setOpaque(false);
        top.setLayout(new BoxLayout(top, BoxLayout.Y_AXIS));
        top.add(heading);
        top.add(Box.createVerticalStrut(4));
        top.add(hint);

        card.add(top, BorderLayout.NORTH);

        JPanel fields = new JPanel(new GridBagLayout());
        fields.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.insets = new Insets(7, 7, 7, 12);
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;

        addField(fields, gbc, "Customer Name *", nameField, 0, 0);
        addField(fields, gbc, "Mobile Number", phoneField, 1, 0);
        addField(fields, gbc, "Email Address", emailField, 2, 0);

        addField(fields, gbc, "GSTIN", gstinField, 0, 1);
        addField(fields, gbc, "Opening Balance", openingField, 1, 1);
        addField(fields, gbc, "Balance Type",
                balanceType, 2, 1);

        addField(fields, gbc, "Credit Limit", creditField, 0, 2);

        JLabel addressLabel = fieldLabel("Address");
        gbc.gridx = 1;
        gbc.gridy = 2;
        gbc.weightx = 0;
        fields.add(addressLabel, gbc);

        addressField.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        addressField.setLineWrap(true);
        addressField.setWrapStyleWord(true);
        addressField.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BORDER),
                        new EmptyBorder(7, 9, 7, 9)
                )
        );

        JScrollPane addressScroll = new JScrollPane(addressField);
        addressScroll.setPreferredSize(new Dimension(200, 65));

        gbc.gridx = 2;
        gbc.weightx = 1;
        fields.add(addressScroll, gbc);

        card.add(fields, BorderLayout.CENTER);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);

        JButton clear = createButton("Clear", new Color(235, 239, 245), TEXT);
        JButton save = createButton("+ Save Customer", TEAL, WHITE);

        clear.addActionListener(e -> clearForm());
        save.addActionListener(e -> saveCustomer());

        buttons.add(clear);
        buttons.add(save);

        card.add(buttons, BorderLayout.SOUTH);

        return card;
    }

    private JPanel buildTableCard() {

        JPanel card = createCard();
        card.setLayout(new BorderLayout(0, 14));

        JPanel top = new JPanel(new BorderLayout(12, 0));
        top.setOpaque(false);

        JLabel heading = new JLabel("Customer List");
        heading.setFont(new Font("Segoe UI", Font.BOLD, 18));
        heading.setForeground(NAVY);

        searchField.setFont(new Font("Segoe UI", Font.PLAIN, 14));
        searchField.setPreferredSize(new Dimension(280, 38));
        searchField.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BORDER),
                        new EmptyBorder(7, 10, 7, 10)
                )
        );
        searchField.setToolTipText("Search customer name, mobile or GSTIN");

        searchField.getDocument().addDocumentListener(
                new DocumentListener() {

                    public void insertUpdate(DocumentEvent e) {
                        loadCustomers();
                    }

                    public void removeUpdate(DocumentEvent e) {
                        loadCustomers();
                    }

                    public void changedUpdate(DocumentEvent e) {
                        loadCustomers();
                    }
                }
        );

        top.add(heading, BorderLayout.WEST);
        top.add(searchField, BorderLayout.EAST);

        card.add(top, BorderLayout.NORTH);

        table.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        table.setRowHeight(34);
        table.setSelectionBackground(new Color(220, 244, 240));
        table.setSelectionForeground(TEXT);
        table.setGridColor(BORDER);
        table.setShowVerticalLines(false);
        table.setFillsViewportHeight(true);
        table.getTableHeader().setFont(
                new Font("Segoe UI", Font.BOLD, 12)
        );
        table.getTableHeader().setBackground(
                new Color(239, 243, 248)
        );
        table.getTableHeader().setForeground(NAVY);
        table.getTableHeader().setPreferredSize(new Dimension(0, 38));

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(BORDER));

        card.add(scroll, BorderLayout.CENTER);

        JButton edit = createButton("Edit Selected", NAVY, WHITE);
        JButton deactivate = createButton("Deactivate", RED, WHITE);

        edit.addActionListener(e -> editCustomer());
        deactivate.addActionListener(e -> deactivateCustomer());

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        actions.setOpaque(false);
        actions.add(edit);
        actions.add(deactivate);

        card.add(actions, BorderLayout.SOUTH);

        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2) {
                    editCustomer();
                }
            }
        });

        return card;
    }

    private JPanel createCard() {

        JPanel panel = new JPanel();
        panel.setBackground(WHITE);
        panel.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(BORDER),
                        new EmptyBorder(18, 20, 18, 20)
                )
        );

        return panel;
    }

    private JLabel fieldLabel(String text) {

        JLabel label = new JLabel(text);
        label.setFont(new Font("Segoe UI", Font.BOLD, 12));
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

        JPanel wrapper = new JPanel(new BorderLayout(0, 5));
        wrapper.setOpaque(false);
        wrapper.add(fieldLabel(label), BorderLayout.NORTH);

        component.setFont(new Font("Segoe UI", Font.PLAIN, 14));

        if (component instanceof JTextField) {
            component.setPreferredSize(new Dimension(180, 36));
            component.setBorder(
                    BorderFactory.createCompoundBorder(
                            BorderFactory.createLineBorder(BORDER),
                            new EmptyBorder(5, 9, 5, 9)
                    )
            );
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
        button.setFont(new Font("Segoe UI", Font.BOLD, 13));
        button.setForeground(foreground);
        button.setBackground(background);
        button.setFocusPainted(false);
        button.setBorder(new EmptyBorder(10, 17, 10, 17));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        button.setOpaque(true);
        button.setBorderPainted(false);

        return button;
    }

    private void loadDebtorGroup() {

        try {

            List<LedgerGroup> groups = dao.groups();

            for (LedgerGroup group : groups) {

                if ("DEBTORS".equalsIgnoreCase(group.getCode())) {
                    debtorGroup = group;
                    break;
                }
            }

            if (debtorGroup == null) {
                JOptionPane.showMessageDialog(
                        this,
                        "Sundry Debtors group not found."
                );
            }

        } catch (SQLException e) {
            showError(e);
        }
    }

    private void loadCustomers() {

        if (debtorGroup == null) {
            return;
        }

        try {

            List<Ledger> customers = dao.searchByGroupCode(
                    "DEBTORS",
                    searchField.getText()
            );

            tableModel.setRowCount(0);

            for (Ledger ledger : customers) {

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

    private void saveCustomer() {

        if (debtorGroup == null) {
            JOptionPane.showMessageDialog(
                    this,
                    "Customer group is not available."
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
                    "Please enter customer name."
            );
            nameField.requestFocus();
            return;
        }

        if (!phone.isEmpty() && !phone.matches("\\d{10}")) {
            JOptionPane.showMessageDialog(
                    this,
                    "Enter a valid 10-digit mobile number."
            );
            phoneField.requestFocus();
            return;
        }

        if (!email.isEmpty()
                && !email.matches("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$")) {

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
                        "CUS-" + UUID.randomUUID()
                                .toString()
                                .substring(0, 8)
                                .toUpperCase()
                );
            }

            ledger.setName(name);
            ledger.setGroupId(debtorGroup.getId());
            ledger.setGroupName(debtorGroup.getName());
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
                            ? "Customer added successfully."
                            : "Customer updated successfully."
            );

            clearForm();
            loadCustomers();

        } catch (NumberFormatException e) {

            JOptionPane.showMessageDialog(
                    this,
                    "Enter valid numeric values for balances."
            );

        } catch (SQLException e) {
            showError(e);
        }
    }

    private void editCustomer() {

        int row = table.getSelectedRow();

        if (row < 0) {
            JOptionPane.showMessageDialog(
                    this,
                    "Please select a customer to edit."
            );
            return;
        }

        String code = tableModel.getValueAt(row, 0).toString();

        try {

            List<Ledger> customers = dao.searchByGroupCode(
                    "DEBTORS",
                    ""
            );

            editingLedger = null;

            for (Ledger ledger : customers) {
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

    private void deactivateCustomer() {

        int row = table.getSelectedRow();

        if (row < 0) {
            JOptionPane.showMessageDialog(
                    this,
                    "Please select a customer."
            );
            return;
        }

        String code = tableModel.getValueAt(row, 0).toString();

        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Are you sure you want to deactivate this customer?",
                "Confirm Deactivation",
                JOptionPane.YES_NO_OPTION
        );

        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        try {

            List<Ledger> customers = dao.searchByGroupCode(
                    "DEBTORS",
                    ""
            );

            for (Ledger ledger : customers) {

                if (ledger.getLedgerCode().equals(code)) {
                    dao.deactivate(ledger.getId());
                    break;
                }
            }

            clearForm();
            loadCustomers();

            JOptionPane.showMessageDialog(
                    this,
                    "Customer deactivated successfully."
            );

        } catch (SQLException e) {
            showError(e);
        }
    }

    private void clearForm() {

        editingLedger = null;

        nameField.setText("");
        phoneField.setText("");
        emailField.setText("");
        gstinField.setText("");
        openingField.setText("0");
        creditField.setText("0");
        addressField.setText("");
        balanceType.setSelectedItem("DEBIT");

        nameField.requestFocus();
    }

    private void showError(Exception e) {

        e.printStackTrace();

        JOptionPane.showMessageDialog(
                this,
                "Operation failed:\n" + e.getMessage(),
                "SmartPOS Error",
                JOptionPane.ERROR_MESSAGE
        );
    }
}
