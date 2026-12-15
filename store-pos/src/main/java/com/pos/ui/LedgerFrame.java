
package com.pos.ui;

import com.pos.dao.LedgerDao;
import com.pos.model.Ledger;
import com.pos.model.LedgerGroup;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.border.LineBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableRowSorter;

import java.awt.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class LedgerFrame extends JFrame {

    private final LedgerDao dao = new LedgerDao();

    // THEME COLORS
    private final Color NAVY = new Color(22, 35, 62);
    private final Color TEAL = new Color(0, 160, 145);
    private final Color BG = new Color(244, 247, 251);
    private final Color WHITE = Color.WHITE;
    private final Color TEXT = new Color(40, 50, 65);
    private final Color MUTED = new Color(120, 132, 148);
    private final Color BORDER = new Color(225, 231, 239);
    private final Color RED = new Color(210, 65, 65);

    // FORM FIELDS
    private final JTextField code = new JTextField();
    private final JTextField name = new JTextField();
    private final JTextField phone = new JTextField();
    private final JTextField email = new JTextField();
    private final JTextField gstin = new JTextField();
    private final JTextField openingBalance = new JTextField("0");
    private final JTextField creditLimit = new JTextField("0");
    private final JTextField address = new JTextField();

    private final JComboBox<LedgerGroup> group =
            new JComboBox<>();

    private final JComboBox<String> balanceType =
            new JComboBox<>(new String[]{"DEBIT", "CREDIT"});

    private final JTextField search = new JTextField();

    private final JLabel message = new JLabel("Ready");
    private final JLabel countLabel = new JLabel("0 Ledgers");

    private final JButton saveButton =
            createButton("+ Save", TEAL, WHITE);

    private JTable table;

    private final DefaultTableModel model =
            new DefaultTableModel(
                    new String[]{
                            "LEDGER CODE",
                            "LEDGER NAME",
                            "GROUP",
                            "MOBILE",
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

    private TableRowSorter<DefaultTableModel> sorter;

    private List<Ledger> loadedLedgers = new ArrayList<>();

    private String editingId = null;

    public LedgerFrame() {

        super("Prixo Billing - Ledger Creation");

        if (UserSession.current() == null
                || !UserSession.current().isAdmin()) {

            JOptionPane.showMessageDialog(
                    null,
                    "Administrator access is required.",
                    "Access Denied",
                    JOptionPane.WARNING_MESSAGE
            );

            dispose();
            return;
        }

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1350, 820);
        setMinimumSize(new Dimension(1100, 700));
        setLocationRelativeTo(null);

        getContentPane().setBackground(BG);
        setLayout(new BorderLayout());

        JPanel main = new JPanel(
                new BorderLayout(0, 14)
        );

        main.setBackground(BG);
        main.setBorder(
                new EmptyBorder(15, 20, 12, 20)
        );

        main.add(createHeader(), BorderLayout.NORTH);

        JPanel content = new JPanel(
                new BorderLayout(0, 12)
        );

        content.setBackground(BG);

        content.add(createFormCard(), BorderLayout.NORTH);
        content.add(createTableCard(), BorderLayout.CENTER);

        main.add(content, BorderLayout.CENTER);
        main.add(createFooter(), BorderLayout.SOUTH);

        add(main);

        loadGroups();
        loadLedgers();
        clearForm();

        setupShortcuts();
    }

    // ==========================================
    // HEADER
    // ==========================================

    private JPanel createHeader() {

        JPanel header = new JPanel(
                new BorderLayout()
        );

        header.setBackground(NAVY);
        header.setBorder(
                new EmptyBorder(13, 20, 13, 20)
        );

        JPanel left = new JPanel();

        left.setOpaque(false);
        left.setLayout(
                new BoxLayout(left, BoxLayout.Y_AXIS)
        );

        JLabel brand = new JLabel(
                "PRIXO BILLING  /  ACCOUNTS"
        );

        brand.setFont(
                new Font("Segoe UI", Font.BOLD, 11)
        );

        brand.setForeground(
                new Color(140, 220, 210)
        );

        JLabel title = new JLabel(
                "Ledger Creation"
        );

        title.setFont(
                new Font("Segoe UI", Font.BOLD, 23)
        );

        title.setForeground(WHITE);

        JLabel subtitle = new JLabel(
                "Manage customers, suppliers and account ledgers"
        );

        subtitle.setFont(
                new Font("Segoe UI", Font.PLAIN, 12)
        );

        subtitle.setForeground(
                new Color(210, 220, 235)
        );

        left.add(brand);
        left.add(Box.createVerticalStrut(3));
        left.add(title);
        left.add(Box.createVerticalStrut(2));
        left.add(subtitle);

        JLabel admin = new JLabel(" ADMIN ");

        admin.setOpaque(true);
        admin.setBackground(
                new Color(0, 135, 125)
        );

        admin.setForeground(WHITE);

        admin.setFont(
                new Font("Segoe UI", Font.BOLD, 12)
        );

        admin.setBorder(
                new EmptyBorder(7, 12, 7, 12)
        );

        header.add(left, BorderLayout.WEST);
        header.add(admin, BorderLayout.EAST);

        return header;
    }

    // ==========================================
    // LEDGER FORM
    // ==========================================

    private JPanel createFormCard() {

        JPanel card = createCard();

        card.setBorder(
                new EmptyBorder(14, 16, 14, 16)
        );

        card.setLayout(
                new BorderLayout(0, 12)
        );

        JPanel heading = new JPanel(
                new BorderLayout()
        );

        heading.setBackground(WHITE);

        JLabel title = new JLabel(
                "+  LEDGER DETAILS"
        );

        title.setFont(
                new Font("Segoe UI", Font.BOLD, 16)
        );

        title.setForeground(NAVY);

        JLabel hint = new JLabel(
                "  Enter account information"
        );

        hint.setFont(
                new Font("Segoe UI", Font.PLAIN, 11)
        );

        hint.setForeground(MUTED);

        heading.add(title, BorderLayout.WEST);
        heading.add(hint, BorderLayout.EAST);

        // FORM GRID
        JPanel fields = new JPanel(
                new GridBagLayout()
        );

        fields.setBackground(WHITE);

        GridBagConstraints gbc =
                new GridBagConstraints();

        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(5, 6, 5, 6);
        gbc.gridy = 0;

        addFormField(fields, gbc, 0,
                "Ledger Code", code, 1.0);

        addFormField(fields, gbc, 1,
                "Ledger Name *", name, 2.0);

        addFormField(fields, gbc, 2,
                "Ledger Group *", group, 1.5);

        addFormField(fields, gbc, 3,
                "Mobile Number", phone, 1.2);

        addFormField(fields, gbc, 4,
                "Email", email, 1.5);

        gbc.gridy = 1;

        addFormField(fields, gbc, 0,
                "GSTIN", gstin, 1.2);

        addFormField(fields, gbc, 1,
                "Opening Balance", openingBalance, 1.0);

        addFormField(fields, gbc, 2,
                "Balance Type", balanceType, 1.0);

        addFormField(fields, gbc, 3,
                "Credit Limit", creditLimit, 1.0);

        addFormField(fields, gbc, 4,
                "Address", address, 2.0);

        // BUTTONS
        JPanel buttons = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 8, 0)
        );

        buttons.setBackground(WHITE);

        JButton clear = createButton(
                "Clear",
                new Color(237, 241, 246),
                TEXT
        );

        JButton deactivate = createButton(
                "Deactivate",
                new Color(255, 235, 235),
                RED
        );

        JButton edit = createButton(
                "Edit Selected",
                new Color(237, 241, 246),
                NAVY
        );

        clear.addActionListener(e -> clearForm());

        edit.addActionListener(e -> editSelected());

        deactivate.addActionListener(
                e -> deactivateSelected()
        );

        saveButton.addActionListener(
                e -> saveLedger()
        );

        buttons.add(clear);
        buttons.add(edit);
        buttons.add(deactivate);
        buttons.add(saveButton);

        JPanel bottom = new JPanel(
                new BorderLayout()
        );

        bottom.setBackground(WHITE);

        bottom.add(buttons, BorderLayout.EAST);

        card.add(heading, BorderLayout.NORTH);
        card.add(fields, BorderLayout.CENTER);
        card.add(bottom, BorderLayout.SOUTH);

        return card;
    }

    // ==========================================
    // FORM FIELD HELPER
    // ==========================================

    private void addFormField(
            JPanel panel,
            GridBagConstraints gbc,
            int column,
            String labelText,
            JComponent field,
            double weight) {

        JPanel fieldPanel = new JPanel();

        fieldPanel.setBackground(WHITE);

        fieldPanel.setLayout(
                new BoxLayout(
                        fieldPanel,
                        BoxLayout.Y_AXIS
                )
        );

        JLabel label = new JLabel(labelText);

        label.setFont(
                new Font("Segoe UI", Font.BOLD, 12)
        );

        label.setForeground(TEXT);

        if (field instanceof JTextField) {
            styleTextField((JTextField) field);
        }

        if (field instanceof JComboBox) {
            styleComboBox((JComboBox<?>) field);
        }

        fieldPanel.add(label);
        fieldPanel.add(Box.createVerticalStrut(5));
        fieldPanel.add(field);

        gbc.gridx = column;
        gbc.weightx = weight;

        panel.add(fieldPanel, gbc);
    }

    private void styleTextField(JTextField field) {

        field.setFont(
                new Font("Segoe UI", Font.PLAIN, 13)
        );

        field.setForeground(TEXT);
        field.setBackground(WHITE);

        field.setPreferredSize(
                new Dimension(100, 36)
        );

        field.setMinimumSize(
                new Dimension(65, 36)
        );

        field.setBorder(
                BorderFactory.createCompoundBorder(
                        new LineBorder(BORDER, 1, true),
                        new EmptyBorder(7, 9, 7, 9)
                )
        );
    }

    private void styleComboBox(JComboBox<?> combo) {

        combo.setFont(
                new Font("Segoe UI", Font.PLAIN, 13)
        );

        combo.setForeground(TEXT);
        combo.setBackground(WHITE);

        combo.setPreferredSize(
                new Dimension(120, 36)
        );

        combo.setBorder(
                new LineBorder(BORDER, 1, true)
        );
    }

    // ==========================================
    // TABLE CARD
    // ==========================================

    private JPanel createTableCard() {

        JPanel card = createCard();

        card.setLayout(
                new BorderLayout(0, 12)
        );

        JPanel toolbar = new JPanel(
                new BorderLayout()
        );

        toolbar.setBackground(WHITE);

        JPanel left = new JPanel();

        left.setBackground(WHITE);

        left.setLayout(
                new BoxLayout(
                        left,
                        BoxLayout.Y_AXIS
                )
        );

        JLabel title = new JLabel(
                "Ledger Accounts"
        );

        title.setFont(
                new Font("Segoe UI", Font.BOLD, 18)
        );

        title.setForeground(NAVY);

        countLabel.setFont(
                new Font("Segoe UI", Font.PLAIN, 12)
        );

        countLabel.setForeground(MUTED);

        left.add(title);
        left.add(Box.createVerticalStrut(4));
        left.add(countLabel);

        JPanel right = new JPanel(
                new FlowLayout(
                        FlowLayout.RIGHT,
                        8,
                        0
                )
        );

        right.setBackground(WHITE);

        styleTextField(search);

        search.setPreferredSize(
                new Dimension(250, 37)
        );

        search.setToolTipText(
                "Search ledger name, code, mobile or GSTIN"
        );

        JButton refresh = createButton(
                "Refresh",
                new Color(237, 241, 246),
                NAVY
        );

        refresh.addActionListener(
                e -> loadLedgers()
        );

        right.add(search);
        right.add(refresh);

        toolbar.add(left, BorderLayout.WEST);
        toolbar.add(right, BorderLayout.EAST);

        // TABLE
        table = new JTable(model);

        table.setFont(
                new Font("Segoe UI", Font.PLAIN, 13)
        );

        table.setForeground(TEXT);
        table.setBackground(WHITE);

        table.setRowHeight(38);

        table.setSelectionBackground(
                new Color(218, 241, 237)
        );

        table.setSelectionForeground(NAVY);

        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);

        table.setGridColor(
                new Color(235, 239, 245)
        );

        table.setIntercellSpacing(
                new Dimension(0, 1)
        );

        table.setFillsViewportHeight(true);

        JTableHeader header = table.getTableHeader();

        header.setPreferredSize(
                new Dimension(0, 40)
        );

        header.setFont(
                new Font("Segoe UI", Font.BOLD, 12)
        );

        header.setBackground(
                new Color(239, 243, 248)
        );

        header.setForeground(NAVY);
        header.setReorderingAllowed(false);

        sorter = new TableRowSorter<>(model);

        table.setRowSorter(sorter);

        int[] widths = {
                125, 190, 165, 125, 150, 145, 90, 125
        };

        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel()
                    .getColumn(i)
                    .setPreferredWidth(widths[i]);
        }

        table.setDefaultRenderer(
                Object.class,
                new LedgerTableRenderer()
        );

        JScrollPane scroll = new JScrollPane(table);

        scroll.setBorder(
                new LineBorder(BORDER, 1, true)
        );

        scroll.getViewport().setBackground(WHITE);

        // SEARCH
        search.getDocument().addDocumentListener(
                new DocumentListener() {

                    private void filter() {

                        String value =
                                search.getText().trim();

                        if (value.isEmpty()) {

                            sorter.setRowFilter(null);

                        } else {

                            sorter.setRowFilter(
                                    RowFilter.regexFilter(
                                            "(?i)" +
                                            java.util.regex.Pattern.quote(value)
                                    )
                            );
                        }

                        updateCount();
                    }

                    @Override
                    public void insertUpdate(DocumentEvent e) {
                        filter();
                    }

                    @Override
                    public void removeUpdate(DocumentEvent e) {
                        filter();
                    }

                    @Override
                    public void changedUpdate(DocumentEvent e) {
                        filter();
                    }
                }
        );

        // DOUBLE CLICK TO EDIT
        table.addMouseListener(
                new java.awt.event.MouseAdapter() {

                    @Override
                    public void mouseClicked(
                            java.awt.event.MouseEvent e) {

                        if (e.getClickCount() == 2) {
                            editSelected();
                        }
                    }
                }
        );

        card.add(toolbar, BorderLayout.NORTH);
        card.add(scroll, BorderLayout.CENTER);

        return card;
    }

    // ==========================================
    // TABLE RENDERER
    // ==========================================

    private class LedgerTableRenderer
            extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(
                JTable table,
                Object value,
                boolean selected,
                boolean focused,
                int row,
                int column) {

            Component component =
                    super.getTableCellRendererComponent(
                            table,
                            value,
                            selected,
                            focused,
                            row,
                            column
                    );

            if (!selected) {

                component.setBackground(
                        row % 2 == 0
                                ? WHITE
                                : new Color(248, 250, 252)
                );

                component.setForeground(TEXT);
            }

            setBorder(
                    new EmptyBorder(0, 10, 0, 10)
            );

            if (column == 5 || column == 7) {
                setHorizontalAlignment(
                        SwingConstants.RIGHT
                );
            } else {
                setHorizontalAlignment(
                        SwingConstants.LEFT
                );
            }

            return component;
        }
    }

    // ==========================================
    // CARD
    // ==========================================

    private JPanel createCard() {

        JPanel card = new JPanel();

        card.setBackground(WHITE);

        card.setBorder(
                BorderFactory.createCompoundBorder(
                        new LineBorder(BORDER, 1, true),
                        new EmptyBorder(16, 18, 16, 18)
                )
        );

        return card;
    }

    // ==========================================
    // BUTTON WITH HOVER
    // ==========================================

    private JButton createButton(
            String text,
            Color background,
            Color foreground) {

        JButton button = new JButton(text);

        button.setFont(
                new Font("Segoe UI", Font.BOLD, 13)
        );

        button.setForeground(foreground);
        button.setBackground(background);

        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setOpaque(true);
        button.setRolloverEnabled(false);

        button.setBorder(
                new EmptyBorder(9, 16, 9, 16)
        );

        button.setCursor(
                Cursor.getPredefinedCursor(
                        Cursor.HAND_CURSOR
                )
        );

        Color normalBackground = background;
        Color normalForeground = foreground;

        Color hoverBackground =
                background.equals(TEAL)
                        ? new Color(0, 120, 110)
                        : new Color(215, 224, 235);

        Color hoverForeground =
                background.equals(TEAL)
                        ? WHITE
                        : NAVY;

        button.addMouseListener(
                new java.awt.event.MouseAdapter() {

                    @Override
                    public void mouseEntered(
                            java.awt.event.MouseEvent e) {

                        if (button.isEnabled()) {
                            button.setBackground(hoverBackground);
                            button.setForeground(hoverForeground);
                        }
                    }

                    @Override
                    public void mouseExited(
                            java.awt.event.MouseEvent e) {

                        button.setBackground(normalBackground);
                        button.setForeground(normalForeground);
                    }
                }
        );

        return button;
    }

    // ==========================================
    // FOOTER
    // ==========================================

    private JPanel createFooter() {

        JPanel footer = new JPanel(
                new BorderLayout()
        );

        footer.setBackground(BG);

        footer.setBorder(
                new EmptyBorder(4, 2, 0, 2)
        );

        message.setFont(
                new Font("Segoe UI", Font.PLAIN, 12)
        );

        message.setForeground(MUTED);

        JLabel brand = new JLabel(
                "Prixo Billing  |  Accounts Management"
        );

        brand.setFont(
                new Font("Segoe UI", Font.PLAIN, 11)
        );

        brand.setForeground(MUTED);

        footer.add(message, BorderLayout.WEST);
        footer.add(brand, BorderLayout.EAST);

        return footer;
    }

    // ==========================================
    // LOAD GROUPS
    // ==========================================

    private void loadGroups() {

        try {

            group.removeAllItems();

            for (LedgerGroup item : dao.groups()) {
                group.addItem(item);
            }

        } catch (SQLException ex) {

            JOptionPane.showMessageDialog(
                    this,
                    ex.getMessage(),
                    "Ledger Group Error",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    // ==========================================
    // LOAD LEDGERS
    // ==========================================

    private void loadLedgers() {

        try {

            loadedLedgers = dao.all();

            model.setRowCount(0);

            for (Ledger ledger : loadedLedgers) {

                model.addRow(new Object[]{
                        ledger.getLedgerCode(),
                        ledger.getName(),
                        ledger.getGroupName(),
                        ledger.getPhone(),
                        ledger.getGstin(),
                        "₹ " + ledger.getOpeningBalance().toPlainString(),
                        ledger.getBalanceType(),
                        "₹ " + ledger.getCreditLimit().toPlainString()
                });
            }

            updateCount();

            showMessage(
                    "Ledgers loaded successfully",
                    TEAL
            );

        } catch (Exception ex) {

            showMessage(
                    "Unable to load ledgers",
                    RED
            );

            JOptionPane.showMessageDialog(
                    this,
                    ex.getMessage(),
                    "Database Error",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    // ==========================================
    // GENERATE LEDGER CODE
    // ==========================================

    private String generateLedgerCode() {

        return "LED-" +
                UUID.randomUUID()
                        .toString()
                        .substring(0, 8)
                        .toUpperCase();
    }

    // ==========================================
    // SAVE / UPDATE LEDGER
    // ==========================================

    private void saveLedger() {

        try {

            String ledgerName = name.getText().trim();

            if (ledgerName.isEmpty()) {

                showMessage(
                        "Ledger name is required",
                        RED
                );

                name.requestFocusInWindow();
                return;
            }

            LedgerGroup selectedGroup =
                    (LedgerGroup) group.getSelectedItem();

            if (selectedGroup == null) {

                showMessage(
                        "Please select a ledger group",
                        RED
                );

                group.requestFocusInWindow();
                return;
            }

            String phoneValue = phone.getText().trim();

            if (!phoneValue.isEmpty()
                    && !phoneValue.matches("\\d{10}")) {

                showMessage(
                        "Enter a valid 10-digit mobile number",
                        RED
                );

                phone.requestFocusInWindow();
                return;
            }

            String emailValue = email.getText().trim();

            if (!emailValue.isEmpty()
                    && !emailValue.matches(
                            "^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$")) {

                showMessage(
                        "Enter a valid email address",
                        RED
                );

                email.requestFocusInWindow();
                return;
            }

            BigDecimal opening =
                    new BigDecimal(
                            openingBalance.getText().trim()
                    );

            BigDecimal credit =
                    new BigDecimal(
                            creditLimit.getText().trim()
                    );

            if (opening.signum() < 0
                    || credit.signum() < 0) {

                showMessage(
                        "Balance and credit limit cannot be negative",
                        RED
                );

                return;
            }

            Ledger ledger = new Ledger();

            ledger.setLedgerCode(code.getText().trim());
            ledger.setName(ledgerName);
            ledger.setGroupId(selectedGroup.getId());
            ledger.setPhone(phoneValue);
            ledger.setEmail(emailValue);
            ledger.setAddress(address.getText().trim());
            ledger.setGstin(gstin.getText().trim());
            ledger.setOpeningBalance(opening);
            ledger.setBalanceType(
                    balanceType.getSelectedItem().toString()
            );
            ledger.setCreditLimit(credit);

            if (editingId == null) {

                dao.insert(ledger);

                showMessage(
                        "Ledger created successfully!",
                        TEAL
                );

            } else {

                ledger.setId(editingId);

                dao.update(ledger);

                showMessage(
                        "Ledger updated successfully!",
                        TEAL
                );
            }

            loadLedgers();
            clearForm();

        } catch (NumberFormatException ex) {

            showMessage(
                    "Enter valid balance and credit limit",
                    RED
            );

            JOptionPane.showMessageDialog(
                    this,
                    "Please enter valid numeric values.",
                    "Validation",
                    JOptionPane.WARNING_MESSAGE
            );

        } catch (SQLException ex) {

            showMessage(
                    "Unable to save ledger",
                    RED
            );

            JOptionPane.showMessageDialog(
                    this,
                    ex.getMessage(),
                    "Database Error",
                    JOptionPane.ERROR_MESSAGE
            );

        } catch (IllegalArgumentException ex) {

            showMessage(ex.getMessage(), RED);

            JOptionPane.showMessageDialog(
                    this,
                    ex.getMessage(),
                    "Validation",
                    JOptionPane.WARNING_MESSAGE
            );
        }
    }

    // ==========================================
    // EDIT SELECTED LEDGER
    // ==========================================

    private void editSelected() {

        int selectedRow = table.getSelectedRow();

        if (selectedRow < 0) {

            showMessage(
                    "Please select a ledger to edit",
                    RED
            );

            return;
        }

        int modelRow =
                table.convertRowIndexToModel(selectedRow);

        Ledger ledger = loadedLedgers.get(modelRow);

        editingId = ledger.getId();

        code.setText(ledger.getLedgerCode());
        name.setText(ledger.getName());
        phone.setText(nullToEmpty(ledger.getPhone()));
        email.setText(nullToEmpty(ledger.getEmail()));
        gstin.setText(nullToEmpty(ledger.getGstin()));
        address.setText(nullToEmpty(ledger.getAddress()));

        openingBalance.setText(
                ledger.getOpeningBalance().toPlainString()
        );

        creditLimit.setText(
                ledger.getCreditLimit().toPlainString()
        );

        balanceType.setSelectedItem(
                ledger.getBalanceType()
        );

        for (int i = 0; i < group.getItemCount(); i++) {

            LedgerGroup item = group.getItemAt(i);

            if (item.getId().equals(ledger.getGroupId())) {
                group.setSelectedIndex(i);
                break;
            }
        }

        saveButton.setText("Update Ledger");

        showMessage(
                "Editing: " + ledger.getName(),
                TEAL
        );

        name.requestFocusInWindow();
    }

    // ==========================================
    // DEACTIVATE LEDGER
    // ==========================================

    private void deactivateSelected() {

        int selectedRow = table.getSelectedRow();

        if (selectedRow < 0) {

            showMessage(
                    "Please select a ledger to deactivate",
                    RED
            );

            return;
        }

        int modelRow =
                table.convertRowIndexToModel(selectedRow);

        Ledger ledger = loadedLedgers.get(modelRow);

        int confirm = JOptionPane.showConfirmDialog(
                this,
                "Are you sure you want to deactivate:\n"
                        + ledger.getName() + "?",
                "Confirm Deactivation",
                JOptionPane.YES_NO_OPTION,
                JOptionPane.WARNING_MESSAGE
        );

        if (confirm != JOptionPane.YES_OPTION) {
            return;
        }

        try {

            dao.deactivate(ledger.getId());

            showMessage(
                    "Ledger deactivated successfully",
                    TEAL
            );

            clearForm();
            loadLedgers();

        } catch (SQLException ex) {

            JOptionPane.showMessageDialog(
                    this,
                    ex.getMessage(),
                    "Database Error",
                    JOptionPane.ERROR_MESSAGE
            );
        }
    }

    // ==========================================
    // CLEAR FORM
    // ==========================================

    private void clearForm() {

        editingId = null;

        code.setText(generateLedgerCode());
        name.setText("");
        phone.setText("");
        email.setText("");
        gstin.setText("");
        address.setText("");

        openingBalance.setText("0");
        creditLimit.setText("0");

        balanceType.setSelectedIndex(0);

        if (group.getItemCount() > 0) {
            group.setSelectedIndex(0);
        }

        saveButton.setText("+ Save");

        table.clearSelection();

        showMessage(
                "Ready to create a new ledger",
                MUTED
        );

        name.requestFocusInWindow();
    }

    // ==========================================
    // NULL HANDLING
    // ==========================================

    private String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    // ==========================================
    // TABLE COUNT
    // ==========================================

    private void updateCount() {

        int total = model.getRowCount();

        int visible = table == null
                ? total
                : table.getRowCount();

        countLabel.setText(
                visible == total
                        ? total + " Ledgers"
                        : visible + " of " + total + " Ledgers"
        );
    }

    // ==========================================
    // STATUS MESSAGE
    // ==========================================

    private void showMessage(
            String text,
            Color color) {

        message.setText(text);
        message.setForeground(color);
    }

    // ==========================================
    // KEYBOARD SHORTCUTS
    // ==========================================

    private void setupShortcuts() {

        getRootPane().registerKeyboardAction(
                e -> clearForm(),
                KeyStroke.getKeyStroke("ESCAPE"),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        getRootPane().registerKeyboardAction(
                e -> editSelected(),
                KeyStroke.getKeyStroke("F2"),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
    }
}
