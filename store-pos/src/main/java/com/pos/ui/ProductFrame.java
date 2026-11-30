package com.pos.ui;

import com.pos.dao.ProductDao;
import com.pos.model.Product;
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
import java.awt.event.KeyEvent;
import java.math.BigDecimal;
import java.sql.SQLException;

public class ProductFrame extends JFrame {

    private final ProductDao dao = new ProductDao();

    private final Color NAVY = new Color(22, 35, 62);
    private final Color TEAL = new Color(0, 160, 145);
    private final Color BG = new Color(244, 247, 251);
    private final Color WHITE = Color.WHITE;
    private final Color TEXT = new Color(40, 50, 65);
    private final Color MUTED = new Color(120, 132, 148);
    private final Color BORDER = new Color(225, 231, 239);

    private final DefaultTableModel model =
            new DefaultTableModel(
                    new String[]{
                            "PRODUCT NAME",
                            "BARCODE",
                            "SALE PRICE",
                            "TAX %",
                            "STOCK"
                    }, 0
            ) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return false;
                }
            };

    private final JTextField name = new JTextField();
    private final JTextField barcode = new JTextField();
    private final JTextField price = new JTextField();
    private final JTextField tax = new JTextField("0");
    private final JTextField stock = new JTextField("0");
    private final JTextField search = new JTextField();

    private final JLabel message = new JLabel("Ready");
    private final JLabel countLabel = new JLabel("0 Products");

    private JTable table;
    private TableRowSorter<DefaultTableModel> sorter;

    public ProductFrame() {

        super("SmartPOS - Product Master");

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
        setSize(1250, 780);
        setMinimumSize(new Dimension(1000, 650));
        setLocationRelativeTo(null);

        getContentPane().setBackground(BG);
        setLayout(new BorderLayout());

        JPanel main = new JPanel(new BorderLayout(0, 14));
        main.setBackground(BG);
        main.setBorder(new EmptyBorder(15, 20, 12, 20));

        // Compact header
        main.add(createHeader(), BorderLayout.NORTH);

        // Content area
        JPanel content = new JPanel(new BorderLayout(0, 12));
        content.setBackground(BG);

        // Add product stays at the top
        content.add(createFormCard(), BorderLayout.NORTH);

        // Table occupies remaining height
        content.add(createTableCard(), BorderLayout.CENTER);

        main.add(content, BorderLayout.CENTER);
        main.add(createFooter(), BorderLayout.SOUTH);

        add(main, BorderLayout.CENTER);

        loadProducts();
        setupShortcuts();
    }

    // ==========================================
    // HEADER
    // ==========================================

    private JPanel createHeader() {

        JPanel header = new JPanel(new BorderLayout());
        header.setBackground(NAVY);
        header.setBorder(new EmptyBorder(13, 20, 13, 20));

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));

        JLabel brand = new JLabel("SMARTPOS  /  INVENTORY");
        brand.setFont(new Font("Segoe UI", Font.BOLD, 11));
        brand.setForeground(new Color(140, 220, 210));

        JLabel title = new JLabel("Product Master");
        title.setFont(new Font("Segoe UI", Font.BOLD, 23));
        title.setForeground(WHITE);

        JLabel subtitle = new JLabel(
                "Manage products, pricing and stock"
        );
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        subtitle.setForeground(new Color(210, 220, 235));

        left.add(brand);
        left.add(Box.createVerticalStrut(3));
        left.add(title);
        left.add(Box.createVerticalStrut(2));
        left.add(subtitle);

        JLabel admin = new JLabel(" ADMIN ");
        admin.setOpaque(true);
        admin.setBackground(new Color(0, 135, 125));
        admin.setForeground(WHITE);
        admin.setFont(new Font("Segoe UI", Font.BOLD, 12));
        admin.setBorder(new EmptyBorder(7, 12, 7, 12));

        header.add(left, BorderLayout.WEST);
        header.add(admin, BorderLayout.EAST);

        return header;
    }

    // ==========================================
    // ADD PRODUCT - SINGLE ROW
    // ==========================================

    private JPanel createFormCard() {

        JPanel card = createCard();
        card.setBorder(new EmptyBorder(13, 16, 13, 16));
        card.setLayout(new BorderLayout(0, 11));

        // Heading
        JPanel heading = new JPanel(new BorderLayout());
        heading.setBackground(WHITE);

        JLabel title = new JLabel("+  ADD NEW PRODUCT");
        title.setFont(new Font("Segoe UI", Font.BOLD, 16));
        title.setForeground(NAVY);

        JLabel hint = new JLabel("  Required fields marked with *");
        hint.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        hint.setForeground(MUTED);

        heading.add(title, BorderLayout.WEST);
        heading.add(hint, BorderLayout.EAST);

        // Single horizontal row
        JPanel row = new JPanel(new GridBagLayout());
        row.setBackground(WHITE);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.insets = new Insets(0, 5, 0, 5);

        addFieldToRow(row, gbc, 0, "Product Name *", name, 2.0);
        addFieldToRow(row, gbc, 1, "Barcode", barcode, 1.5);
        addFieldToRow(row, gbc, 2, "Sale Price (₹) *", price, 1.0);
        addFieldToRow(row, gbc, 3, "Tax (%)", tax, 0.7);
        addFieldToRow(row, gbc, 4, "Opening Stock", stock, 0.8);

        // Buttons in same row
        JPanel buttons = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 7, 0)
        );
        buttons.setBackground(WHITE);

        JButton clear = createButton(
                "Clear",
                new Color(237, 241, 246),
                TEXT
        );

       JButton save = createButton(
        "+ Save",
        TEAL,
        WHITE
);

// Save button hover effect
save.setForeground(WHITE);
save.setOpaque(true);
save.setBorderPainted(false);
save.setFocusPainted(false);

save.addMouseListener(new java.awt.event.MouseAdapter() {
    @Override
    public void mouseEntered(java.awt.event.MouseEvent e) {
        save.setBackground(new Color(0, 120, 110));
        save.setForeground(Color.WHITE);
    }

    @Override
    public void mouseExited(java.awt.event.MouseEvent e) {
        save.setBackground(TEAL);
        save.setForeground(Color.WHITE);
    }
});

clear.addActionListener(e -> clearForm());
save.addActionListener(e -> addProduct());

buttons.add(clear);
buttons.add(save);

gbc.gridx = 5;
gbc.weightx = 0;
gbc.insets = new Insets(15, 8, 0, 0);
row.add(buttons, gbc);

card.add(heading, BorderLayout.NORTH);
card.add(row, BorderLayout.CENTER);

return card;
    }

    private void addFieldToRow(
            JPanel panel,
            GridBagConstraints gbc,
            int column,
            String labelText,
            JTextField field,
            double weight) {

        JPanel fieldPanel = new JPanel();
        fieldPanel.setBackground(WHITE);
        fieldPanel.setLayout(new BoxLayout(
                fieldPanel,
                BoxLayout.Y_AXIS
        ));

        JLabel label = new JLabel(labelText);
        label.setFont(new Font("Segoe UI", Font.BOLD, 12));
        label.setForeground(TEXT);

        styleTextField(field);

        fieldPanel.add(label);
        fieldPanel.add(Box.createVerticalStrut(6));
        fieldPanel.add(field);

        gbc.gridx = column;
        gbc.weightx = weight;
        gbc.insets = new Insets(0, 5, 0, 5);

        panel.add(fieldPanel, gbc);
    }

    private void styleTextField(JTextField field) {

        field.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        field.setForeground(TEXT);
        field.setBackground(WHITE);

        field.setPreferredSize(new Dimension(100, 37));
        field.setMinimumSize(new Dimension(65, 37));

        field.setBorder(
                BorderFactory.createCompoundBorder(
                        new LineBorder(BORDER, 1, true),
                        new EmptyBorder(7, 9, 7, 9)
                )
        );
    }

    // ==========================================
    // PRODUCT TABLE
    // ==========================================

    private JPanel createTableCard() {

        JPanel card = createCard();
        card.setLayout(new BorderLayout(0, 12));

        // Toolbar
        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setBackground(WHITE);

        JPanel left = new JPanel();
        left.setBackground(WHITE);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));

        JLabel title = new JLabel("Product Inventory");
        title.setFont(new Font("Segoe UI", Font.BOLD, 18));
        title.setForeground(NAVY);

        countLabel.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        countLabel.setForeground(MUTED);

        left.add(title);
        left.add(Box.createVerticalStrut(4));
        left.add(countLabel);

        JPanel right = new JPanel(
                new FlowLayout(FlowLayout.RIGHT, 8, 0)
        );
        right.setBackground(WHITE);

        search.setPreferredSize(new Dimension(240, 37));
        styleTextField(search);
        search.setToolTipText("Search product name or barcode");

        JButton refresh = createButton(
                "Refresh",
                new Color(237, 241, 246),
                NAVY
        );

        refresh.addActionListener(e -> loadProducts());

        right.add(search);
        right.add(refresh);

        toolbar.add(left, BorderLayout.WEST);
        toolbar.add(right, BorderLayout.EAST);

        // Table
        table = new JTable(model);

        table.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        table.setForeground(TEXT);
        table.setBackground(WHITE);

        table.setRowHeight(38);

        table.setSelectionBackground(
                new Color(218, 241, 237)
        );
        table.setSelectionForeground(NAVY);

        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(new Color(235, 239, 245));

        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFillsViewportHeight(true);
        table.setAutoCreateRowSorter(false);

        JTableHeader header = table.getTableHeader();

        header.setPreferredSize(new Dimension(0, 40));
        header.setFont(new Font("Segoe UI", Font.BOLD, 12));
        header.setBackground(new Color(239, 243, 248));
        header.setForeground(NAVY);
        header.setReorderingAllowed(false);

        header.setBorder(
                BorderFactory.createMatteBorder(
                        0, 0, 1, 0, BORDER
                )
        );

        sorter = new TableRowSorter<>(model);
        table.setRowSorter(sorter);

        // Column widths
        table.getColumnModel().getColumn(0).setPreferredWidth(260);
        table.getColumnModel().getColumn(1).setPreferredWidth(180);
        table.getColumnModel().getColumn(2).setPreferredWidth(150);
        table.getColumnModel().getColumn(3).setPreferredWidth(100);
        table.getColumnModel().getColumn(4).setPreferredWidth(120);

        // Table cell renderer
        table.setDefaultRenderer(
                Object.class,
                new ProductTableRenderer()
        );

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(
                new LineBorder(BORDER, 1, true)
        );
        scroll.getViewport().setBackground(WHITE);

        // Search
        search.getDocument().addDocumentListener(
                new DocumentListener() {

                    private void filter() {

                        String value = search.getText().trim();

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

        card.add(toolbar, BorderLayout.NORTH);
        card.add(scroll, BorderLayout.CENTER);

        return card;
    }

    // ==========================================
    // TABLE RENDERER
    // ==========================================

    private class ProductTableRenderer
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
                    new EmptyBorder(0, 12, 0, 12)
            );

            if (column >= 2) {
                setHorizontalAlignment(SwingConstants.RIGHT);
            } else {
                setHorizontalAlignment(SwingConstants.LEFT);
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
    // BUTTON
    // ==========================================

    private JButton createButton(
            String text,
            Color background,
            Color foreground) {

        JButton button = new JButton(text);

        button.setFont(new Font("Segoe UI", Font.BOLD, 13));
        button.setForeground(foreground);
        button.setBackground(background);

        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setOpaque(true);

        button.setBorder(
                new EmptyBorder(9, 16, 9, 16)
        );

        button.setCursor(
                Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        );

        return button;
    }

    // ==========================================
    // FOOTER
    // ==========================================

    private JPanel createFooter() {

        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(BG);
        footer.setBorder(new EmptyBorder(4, 2, 0, 2));

        message.setFont(new Font("Segoe UI", Font.PLAIN, 12));
        message.setForeground(MUTED);

        JLabel brand = new JLabel(
                "SmartPOS  |  Inventory Management"
        );

        brand.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        brand.setForeground(MUTED);

        footer.add(message, BorderLayout.WEST);
        footer.add(brand, BorderLayout.EAST);

        return footer;
    }

    // ==========================================
    // LOAD PRODUCTS
    // ==========================================

    private void loadProducts() {

        model.setRowCount(0);

        try {

            for (Product p : dao.all()) {

                model.addRow(new Object[]{
                        p.name(),
                        p.barcode(),
                        "₹ " + p.salePrice().toPlainString(),
                        p.taxPercent()
                                .stripTrailingZeros()
                                .toPlainString() + "%",
                        p.stock()
                                .stripTrailingZeros()
                                .toPlainString()
                });
            }

            updateCount();
            showMessage(
                    "Products loaded successfully",
                    TEAL
            );

        } catch (Exception ex) {

            showMessage(
                    "Unable to load products",
                    Color.RED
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
    // ADD PRODUCT
    // ==========================================

    private void addProduct() {

        try {

            String productName = name.getText().trim();
            String productBarcode = barcode.getText().trim();

            if (productName.isEmpty()) {

                showMessage(
                        "Product name is required",
                        Color.RED
                );

                name.requestFocus();
                return;
            }

            if (price.getText().trim().isEmpty()) {

                showMessage(
                        "Sale price is required",
                        Color.RED
                );

                price.requestFocus();
                return;
            }

            BigDecimal salePrice =
                    new BigDecimal(price.getText().trim());

            BigDecimal taxValue =
                    new BigDecimal(tax.getText().trim());

            BigDecimal stockValue =
                    new BigDecimal(stock.getText().trim());

            if (salePrice.signum() < 0
                    || taxValue.signum() < 0
                    || stockValue.signum() < 0) {

                showMessage(
                        "Price, tax and stock cannot be negative",
                        Color.RED
                );

                return;
            }

            dao.insert(
                    productName,
                    productBarcode,
                    salePrice,
                    taxValue,
                    stockValue
            );

            showMessage(
                    "Product saved successfully!",
                    TEAL
            );

            clearForm();
            loadProducts();

        } catch (NumberFormatException ex) {

            showMessage(
                    "Enter valid numeric values",
                    Color.RED
            );

        } catch (SQLException ex) {

            showMessage(
                    "Unable to save. Check barcode uniqueness.",
                    Color.RED
            );
        }
    }

    // ==========================================
    // CLEAR FORM
    // ==========================================

    private void clearForm() {

        name.setText("");
        barcode.setText("");
        price.setText("");
        tax.setText("0");
        stock.setText("0");

        name.requestFocusInWindow();

        showMessage(
                "Form cleared",
                MUTED
        );
    }

    // ==========================================
    // PRODUCT COUNT
    // ==========================================

    private void updateCount() {

        int total = model.getRowCount();

        int visible = table == null
                ? total
                : table.getRowCount();

        countLabel.setText(
                visible == total
                        ? total + " Products"
                        : visible + " of " + total + " Products"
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
                e -> addProduct(),
                KeyStroke.getKeyStroke(
                        KeyEvent.VK_ENTER, 0
                ),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );

        getRootPane().registerKeyboardAction(
                e -> clearForm(),
                KeyStroke.getKeyStroke(
                        KeyEvent.VK_ESCAPE, 0
                ),
                JComponent.WHEN_IN_FOCUSED_WINDOW
        );
    }
}