
package com.pos.ui;

import com.pos.dao.*;
import com.pos.dao.SupplierDao.Supplier;
import com.pos.dao.PurchaseDao.*;
import com.pos.model.Product;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;

import java.awt.*;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.List;

public class PurchaseManagementFrame extends JFrame {

    // =========================================================
    // THEME - SAME AS PRODUCT MASTER
    // =========================================================

    private static final Color NAVY  = new Color(15, 29, 49);
    private static final Color NAVY2 = new Color(24, 43, 68);
    private static final Color TEAL  = new Color(0, 150, 143);
    private static final Color BG    = new Color(244, 247, 251);
    private static final Color TEXT  = new Color(34, 48, 68);
    private static final Color MUTED = new Color(113, 129, 149);
    private static final Color LINE  = new Color(229, 235, 242);
    private static final Color GREEN = new Color(45, 135, 105);
    private static final Color RED   = new Color(200, 60, 60);

    private final SupplierDao supplierDao = new SupplierDao();
    private final PurchaseDao purchaseDao = new PurchaseDao();

    private final DefaultTableModel model =
            new DefaultTableModel(
                    new Object[]{"PO NUMBER", "SUPPLIER", "STATUS", "AMOUNT (₹)", "CREATED"}, 0) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return false;
                }
            };

    private final JTable table = new JTable(model);

    private final JLabel status = new JLabel("Ready");
    private final JLabel countLabel = new JLabel("0 Purchase Orders");

    private final StatChip totalChip = new StatChip("TOTAL ORDERS");
    private final StatChip pendingChip = new StatChip("PENDING ORDERS");

    private boolean denied;

    // =========================================================
    // CONSTRUCTOR
    // =========================================================

    public PurchaseManagementFrame() {

        super("Prixo Billing | Purchase Management");

        if (UserSession.current() == null ||
                !UserSession.current().isAdmin()) {

            JOptionPane.showMessageDialog(
                    null,
                    "Only Admin can access Purchase Management.",
                    "Access Denied",
                    JOptionPane.WARNING_MESSAGE
            );

            denied = true;
            dispose();
            return;
        }

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1250, 780);
        setMinimumSize(new Dimension(1050, 650));
        setLocationRelativeTo(null);

        getContentPane().setBackground(BG);
        setLayout(new BorderLayout());

        add(createHeader(), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(18, 24, 12, 24));

        body.add(createActionCard(), BorderLayout.NORTH);
        body.add(createTableCard(), BorderLayout.CENTER);

        add(body, BorderLayout.CENTER);
        add(createFooter(), BorderLayout.SOUTH);

        load();
    }

    @Override
    public void setVisible(boolean visible) {
        if (denied) return;
        super.setVisible(visible);
    }

    // =========================================================
    // COMMON COMPONENTS
    // =========================================================

    private static Font ui(int style, int size) {
        return new Font("Segoe UI", style, size);
    }

    private static JLabel lbl(String text, int style, int size, Color color) {
        JLabel label = new JLabel(text);
        label.setFont(ui(style, size));
        label.setForeground(color);
        return label;
    }

    private static class RoundedPanel extends JPanel {

        private final int radius;
        private final Color fill;

        RoundedPanel(int radius, Color fill, LayoutManager layout) {
            super(layout);
            this.radius = radius;
            this.fill = fill;
            setOpaque(false);
        }

        @Override
        protected void paintComponent(Graphics g) {

            Graphics2D g2 = (Graphics2D) g.create();

            g2.setRenderingHint(
                    RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON
            );

            int w = getWidth() - 3;
            int h = getHeight() - 4;

            g2.setColor(new Color(15, 29, 49, 10));
            g2.fillRoundRect(1, 3, w, h, radius, radius);

            g2.setColor(fill);
            g2.fillRoundRect(0, 0, w, h, radius, radius);

            g2.setColor(LINE);
            g2.drawRoundRect(0, 0, w, h, radius, radius);

            g2.dispose();

            super.paintComponent(g);
        }
    }

    private enum ButtonType {
        PRIMARY, SOFT, GREEN
    }

    private static class AppButton extends JButton {

        private final ButtonType type;
        private boolean hover;

        AppButton(String text, ButtonType type) {

            super(text);

            this.type = type;

            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);

            setFont(ui(Font.BOLD, 13));

            setBorder(new EmptyBorder(11, 17, 11, 17));

            setForeground(type == ButtonType.SOFT ? TEXT : Color.WHITE);

            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            addMouseListener(new java.awt.event.MouseAdapter() {

                @Override
                public void mouseEntered(java.awt.event.MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(java.awt.event.MouseEvent e) {
                    hover = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics g) {

            Graphics2D g2 = (Graphics2D) g.create();

            g2.setRenderingHint(
                    RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON
            );

            Color fill;

            switch (type) {

                case PRIMARY ->
                        fill = hover ? new Color(0, 128, 122) : TEAL;

                case GREEN ->
                        fill = hover ? new Color(35, 105, 75) : GREEN;

                default ->
                        fill = hover
                                ? new Color(225, 243, 241)
                                : new Color(240, 244, 249);
            }

            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);

            if (type == ButtonType.SOFT) {
                g2.setColor(LINE);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            }

            g2.dispose();

            super.paintComponent(g);
        }
    }

    private static class StatChip extends JPanel {

        private final JLabel value =
                lbl("0", Font.BOLD, 20, Color.WHITE);

        StatChip(String caption) {

            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(new EmptyBorder(8, 16, 9, 16));

            add(lbl(caption, Font.BOLD, 9, new Color(140, 175, 200)));
            add(Box.createVerticalStrut(2));
            add(value);
        }

        void setValue(int number) {
            value.setText(String.valueOf(number));
        }

        @Override
        protected void paintComponent(Graphics g) {

            Graphics2D g2 = (Graphics2D) g.create();

            g2.setRenderingHint(
                    RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON
            );

            g2.setColor(NAVY2);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);

            g2.dispose();

            super.paintComponent(g);
        }
    }

    // =========================================================
    // HEADER
    // =========================================================

    private JPanel createHeader() {

        JPanel header = new JPanel(new BorderLayout(16, 0));

        header.setBackground(NAVY);
        header.setBorder(new EmptyBorder(14, 24, 14, 24));

        JLabel mark = new JLabel("P", SwingConstants.CENTER) {

            @Override
            protected void paintComponent(Graphics g) {

                Graphics2D g2 = (Graphics2D) g.create();

                g2.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON
                );

                g2.setColor(TEAL);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);

                g2.dispose();

                super.paintComponent(g);
            }
        };

        mark.setForeground(Color.WHITE);
        mark.setFont(ui(Font.BOLD, 22));
        mark.setPreferredSize(new Dimension(46, 46));

        JPanel markWrap = new JPanel(new GridBagLayout());
        markWrap.setOpaque(false);
        markWrap.add(mark);

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));

        titles.add(lbl("PRIXO BILLING  /  INVENTORY", Font.BOLD, 10,
                new Color(119, 200, 190)));

        titles.add(Box.createVerticalStrut(3));

        titles.add(lbl("Purchase Management", Font.BOLD, 23, Color.WHITE));

        titles.add(Box.createVerticalStrut(2));

        titles.add(lbl(
                "Manage suppliers, purchase orders and stock receiving",
                Font.PLAIN, 12, new Color(190, 210, 228)
        ));

        JPanel left = new JPanel(new BorderLayout(14, 0));
        left.setOpaque(false);
        left.add(markWrap, BorderLayout.WEST);
        left.add(titles, BorderLayout.CENTER);

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        right.setOpaque(false);

        right.add(totalChip);
        right.add(pendingChip);

        header.add(left, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);

        return header;
    }

    // =========================================================
    // ACTION CARD
    // =========================================================

    private JPanel createActionCard() {

        RoundedPanel card =
                new RoundedPanel(16, Color.WHITE, new BorderLayout(0, 14));

        card.setBorder(new EmptyBorder(16, 20, 18, 20));

        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);

        heading.add(
                lbl("PURCHASE OPERATIONS", Font.BOLD, 11, MUTED),
                BorderLayout.WEST
        );

        heading.add(
                lbl("Create and manage your purchases",
                        Font.PLAIN, 11, MUTED),
                BorderLayout.EAST
        );

        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        actions.setOpaque(false);

        AppButton addSupplier =
                new AppButton("+ Manage Supplier", ButtonType.SOFT);

        AppButton newPo =
                new AppButton("+ New Purchase Order", ButtonType.PRIMARY);

        AppButton receive =
                new AppButton("Receive Stock / GRN", ButtonType.GREEN);

        AppButton history =
                new AppButton("GRN History", ButtonType.SOFT);

        AppButton refresh =
                new AppButton("Refresh", ButtonType.SOFT);

        addSupplier.addActionListener(e -> {
            new SupplierFrame().setVisible(true);
        });

        newPo.addActionListener(e -> newPurchaseOrder());

        receive.addActionListener(e -> receiveSelected());

        history.addActionListener(e -> showGrnHistory());

        refresh.addActionListener(e -> load());

        actions.add(addSupplier);
        actions.add(newPo);
        actions.add(receive);
        actions.add(history);
        actions.add(refresh);

        card.add(heading, BorderLayout.NORTH);
        card.add(actions, BorderLayout.CENTER);

        return card;
    }

    // =========================================================
    // PURCHASE ORDER TABLE
    // =========================================================

    private JPanel createTableCard() {

        RoundedPanel card =
                new RoundedPanel(16, Color.WHITE, new BorderLayout(0, 14));

        card.setBorder(new EmptyBorder(16, 20, 20, 20));

        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setOpaque(false);

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));

        left.add(lbl("Purchase Orders", Font.BOLD, 18, TEXT));

        left.add(Box.createVerticalStrut(3));

        countLabel.setFont(ui(Font.PLAIN, 12));
        countLabel.setForeground(MUTED);

        left.add(countLabel);

        toolbar.add(left, BorderLayout.WEST);

        table.setFont(ui(Font.PLAIN, 14));
        table.setForeground(TEXT);
        table.setBackground(Color.WHITE);
        table.setRowHeight(43);

        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);

        table.setSelectionBackground(new Color(225, 243, 241));
        table.setSelectionForeground(TEXT);

        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setFocusable(false);

        JTableHeader header = table.getTableHeader();

        header.setPreferredSize(new Dimension(0, 40));
        header.setReorderingAllowed(false);
        header.setDefaultRenderer(new PurchaseHeaderRenderer());

        table.setDefaultRenderer(Object.class, new PurchaseTableRenderer());

        table.getColumnModel().getColumn(0).setPreferredWidth(170);
        table.getColumnModel().getColumn(1).setPreferredWidth(280);
        table.getColumnModel().getColumn(2).setPreferredWidth(170);
        table.getColumnModel().getColumn(3).setPreferredWidth(170);
        table.getColumnModel().getColumn(4).setPreferredWidth(190);

        JScrollPane scroll = new JScrollPane(table);

        scroll.setBorder(BorderFactory.createLineBorder(LINE));
        scroll.getViewport().setBackground(Color.WHITE);

        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(9, 0));

        card.add(toolbar, BorderLayout.NORTH);
        card.add(scroll, BorderLayout.CENTER);

        return card;
    }

    private static class PurchaseHeaderRenderer
            extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean selected,
                boolean focused, int row, int column) {

            super.getTableCellRendererComponent(
                    table, value, false, false, row, column
            );

            setHorizontalAlignment(
                    column >= 3 ? SwingConstants.RIGHT : SwingConstants.LEFT
            );

            setBackground(new Color(247, 249, 252));
            setForeground(MUTED);
            setFont(ui(Font.BOLD, 10));

            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, LINE),
                    new EmptyBorder(0, 14, 0, 14)
            ));

            return this;
        }
    }

    private static class PurchaseTableRenderer
            extends DefaultTableCellRenderer {

        @Override
        public Component getTableCellRendererComponent(
                JTable table, Object value, boolean selected,
                boolean focused, int row, int column) {

            super.getTableCellRendererComponent(
                    table, value, false, false, row, column
            );

            setHorizontalAlignment(
                    column >= 3 ? SwingConstants.RIGHT : SwingConstants.LEFT
            );

            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(
                            0, 0, 1, 0, new Color(238, 242, 247)
                    ),
                    new EmptyBorder(0, 14, 0, 14)
            ));

            setBackground(selected
                    ? new Color(225, 243, 241)
                    : row % 2 == 0
                    ? Color.WHITE
                    : new Color(250, 251, 253));

            setForeground(TEXT);
            setFont(ui(Font.PLAIN, 14));

            if (column == 0) {
                setFont(ui(Font.BOLD, 13));
            }

            if (column == 2) {

                String state = String.valueOf(value);

                if ("DRAFT".equals(state)) {
                    setForeground(new Color(190, 125, 35));
                } else if ("RECEIVED".equals(state)) {
                    setForeground(GREEN);
                } else if ("PARTIALLY_RECEIVED".equals(state)) {
                    setForeground(TEAL);
                } else {
                    setForeground(MUTED);
                }

                setFont(ui(Font.BOLD, 12));
            }

            if (column == 3) {
                setFont(ui(Font.BOLD, 14));
            }

            if (column == 4) {
                setForeground(MUTED);
                setFont(ui(Font.PLAIN, 12));
            }

            return this;
        }
    }

    // =========================================================
    // FOOTER
    // =========================================================

    private JPanel createFooter() {

        JPanel footer = new JPanel(new BorderLayout());

        footer.setBackground(Color.WHITE);

        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE),
                new EmptyBorder(9, 24, 9, 24)
        ));

        status.setFont(ui(Font.BOLD, 12));
        status.setForeground(MUTED);

        footer.add(status, BorderLayout.WEST);

        footer.add(
                lbl("Prixo Billing  |  Purchase Management",
                        Font.PLAIN, 11, new Color(148, 160, 176)),
                BorderLayout.EAST
        );

        return footer;
    }

    // =========================================================
    // LOAD PURCHASE ORDERS
    // =========================================================

    private void load() {

        model.setRowCount(0);

        try {

            List<OrderRow> orders = purchaseDao.all();

            int pending = 0;

            for (OrderRow o : orders) {

                if ("DRAFT".equals(o.status())
                        || "PARTIALLY_RECEIVED".equals(o.status())) {
                    pending++;
                }

                model.addRow(new Object[]{
                        o.poNo(),
                        o.supplier(),
                        o.status(),
                        new BigDecimal(o.total()).setScale(
                                2, java.math.RoundingMode.HALF_UP
                        ),
                        new SimpleDateFormat("dd-MMM-yyyy HH:mm")
                                .format(new Date(o.createdAt()))
                });
            }

            totalChip.setValue(model.getRowCount());
            pendingChip.setValue(pending);

            countLabel.setText(model.getRowCount() + " Purchase Orders");

            message("Purchase orders loaded successfully", false);

        } catch (Exception ex) {

            message("Unable to load purchase orders: " + ex.getMessage(), true);
        }
    }

    // =========================================================
    // SUPPLIER / PURCHASE ORDER LOGIC
    // =========================================================

    private void addSupplier() {

        JTextField name = new JTextField();
        JTextField phone = new JTextField();
        JTextField email = new JTextField();
        JTextField gstin = new JTextField();

        JTextArea address = new JTextArea(3, 20);

        JPanel panel = new JPanel(new GridLayout(0, 2, 8, 8));

        panel.add(new JLabel("Supplier name *"));
        panel.add(name);

        panel.add(new JLabel("Phone"));
        panel.add(phone);

        panel.add(new JLabel("Email"));
        panel.add(email);

        panel.add(new JLabel("GSTIN"));
        panel.add(gstin);

        panel.add(new JLabel("Address"));
        panel.add(new JScrollPane(address));

        if (JOptionPane.showConfirmDialog(
                this, panel, "Add Supplier",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        ) != JOptionPane.OK_OPTION) return;

        if (name.getText().isBlank()) {
            message("Supplier name is required", true);
            return;
        }

        try {

            supplierDao.insert(
                    name.getText(),
                    phone.getText(),
                    email.getText(),
                    address.getText(),
                    gstin.getText()
            );

            message("Supplier created successfully", false);

        } catch (SQLException ex) {

            message("Could not save supplier: " + ex.getMessage(), true);
        }
    }

    private void newPurchaseOrder() {

        List<Supplier> suppliers = supplierDao.all();

        if (suppliers.isEmpty()) {
            message("Create a supplier first", true);
            return;
        }

        List<Product> products = new ProductDao().all();

        if (products.isEmpty()) {
            message("Create products first", true);
            return;
        }

        JComboBox<Supplier> supplier =
                new JComboBox<>(suppliers.toArray(Supplier[]::new));

        JComboBox<Product> product =
                new JComboBox<>(products.toArray(Product[]::new));

        JTextField qty = new JTextField("1");
        JTextField cost = new JTextField("0.00");

        JTextArea notes = new JTextArea(2, 25);

        DefaultTableModel lines = new DefaultTableModel(
                new Object[]{"Product", "Qty", "Unit Cost", "Line Total"}, 0
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        JTable lineTable = new JTable(lines);

        List<Line> data = new ArrayList<>();

        JButton add = new JButton("Add Item");
        add.addActionListener(e -> {

            try {

                Product pr = (Product) product.getSelectedItem();

                BigDecimal q = new BigDecimal(qty.getText().trim());
                BigDecimal c = new BigDecimal(cost.getText().trim());

                if (pr == null || q.signum() <= 0 || c.signum() < 0) {
                    throw new IllegalArgumentException();
                }

                data.add(new Line(pr.id(), pr.name(), q, c));

                lines.addRow(new Object[]{
                        pr.name(), q, c, q.multiply(c)
                });

                qty.setText("1");

            } catch (Exception ex) {

                JOptionPane.showMessageDialog(
                        this,
                        "Enter a valid positive quantity and non-negative cost."
                );
            }
        });

        JPanel entry = new JPanel(new GridLayout(0, 2, 7, 7));

        entry.add(new JLabel("Supplier"));
        entry.add(supplier);

        entry.add(new JLabel("Product"));
        entry.add(product);

        entry.add(new JLabel("Quantity"));
        entry.add(qty);

        entry.add(new JLabel("Purchase rate"));
        entry.add(cost);

        entry.add(new JLabel(""));
        entry.add(add);

        entry.add(new JLabel("Notes"));
        entry.add(new JScrollPane(notes));

        JPanel body = new JPanel(new BorderLayout(8, 8));

        body.add(entry, BorderLayout.NORTH);
        body.add(new JScrollPane(lineTable), BorderLayout.CENTER);

        body.setPreferredSize(new Dimension(650, 430));

        if (JOptionPane.showConfirmDialog(
                this, body, "Create Purchase Order",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        ) != JOptionPane.OK_OPTION) return;

        try {

            if (data.isEmpty()) {
                throw new IllegalArgumentException("Add at least one item");
            }

            String po = purchaseDao.createDraft(
                    ((Supplier) supplier.getSelectedItem()).id(),
                    data,
                    notes.getText(),
                    UserSession.current().username()
            );

            load();

            message(
                    "Purchase order created: " + po
                            + " (DRAFT). Receive it after goods arrive.",
                    false
            );

        } catch (Exception ex) {

            message("Could not create purchase order: " + ex.getMessage(), true);
        }
    }

    // =========================================================
    // SELECTED ORDER
    // =========================================================

    private String selectedOrderId() {

        int row = table.getSelectedRow();

        if (row < 0) return null;

        String poNo = String.valueOf(
                table.getValueAt(row, 0)
        );

        for (OrderRow order : purchaseDao.all()) {
            if (order.poNo().equals(poNo)) return order.id();
        }

        return null;
    }

    // =========================================================
    // RECEIVE STOCK / GRN
    // =========================================================

    private void receiveSelected() {

        int row = table.getSelectedRow();

        if (row < 0) {
            message("Select a purchase order first", true);
            return;
        }

        String state = String.valueOf(table.getValueAt(row, 2));

        if (!"DRAFT".equals(state)
                && !"PARTIALLY_RECEIVED".equals(state)) {

            message("This purchase order has no pending quantity", true);
            return;
        }

        String orderId = selectedOrderId();

        if (orderId == null) {
            message("Purchase order not found; refresh and retry", true);
            return;
        }

        try {

            List<ReceiptLine> receiptLines =
                    purchaseDao.linesForReceipt(orderId);

            if (receiptLines.isEmpty()) {
                message("Purchase order has no items", true);
                return;
            }

            JTextField invoiceNo = new JTextField();

            JTextField invoiceDate =
                    new JTextField(java.time.LocalDate.now().toString());

            JTextArea notes = new JTextArea(2, 25);

            DefaultTableModel receiveModel = new DefaultTableModel(
                    new Object[]{
                            "Product", "Ordered", "Received",
                            "Pending", "Receive Now"
                    }, 0
            ) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return column == 4;
                }
            };

            for (ReceiptLine line : receiptLines) {

                receiveModel.addRow(new Object[]{
                        line.productName(),
                        line.orderedQty(),
                        line.receivedQty(),
                        line.remainingQty(),
                        line.remainingQty()
                });
            }

            JTable receiveTable = new JTable(receiveModel);
            receiveTable.setRowHeight(32);

            JPanel details = new JPanel(new GridLayout(0, 2, 8, 7));

            details.add(new JLabel("Supplier invoice no."));
            details.add(invoiceNo);

            details.add(new JLabel("Invoice date (yyyy-MM-dd)"));
            details.add(invoiceDate);

            details.add(new JLabel("GRN notes"));
            details.add(new JScrollPane(notes));

            JPanel body = new JPanel(new BorderLayout(8, 10));

            body.add(details, BorderLayout.NORTH);
            body.add(new JScrollPane(receiveTable), BorderLayout.CENTER);

            body.setPreferredSize(new Dimension(760, 430));
            body.setBorder(new EmptyBorder(8, 8, 8, 8));

            if (JOptionPane.showConfirmDialog(
                    this, body,
                    "Goods Receipt Note – Enter received quantities",
                    JOptionPane.OK_CANCEL_OPTION,
                    JOptionPane.PLAIN_MESSAGE
            ) != JOptionPane.OK_OPTION) return;

            if (receiveTable.isEditing()
                    && !receiveTable.getCellEditor().stopCellEditing()) {

                message("Please finish editing the received quantity", true);
                return;
            }

            Map<String, BigDecimal> quantities = new LinkedHashMap<>();

            for (int i = 0; i < receiptLines.size(); i++) {

                Object value = receiveModel.getValueAt(i, 4);

                BigDecimal qty =
                        new BigDecimal(String.valueOf(value).trim());

                quantities.put(receiptLines.get(i).poItemId(), qty);
            }

            String grnNo = purchaseDao.createReceipt(
                    orderId,
                    invoiceNo.getText(),
                    invoiceDate.getText().trim(),
                    notes.getText(),
                    UserSession.current().username(),
                    quantities
            );

            load();

            message(
                    "GRN " + grnNo + " saved. Received quantities added to stock.",
                    false
            );

        } catch (NumberFormatException ex) {

            message("Receive Now quantities must be valid numbers", true);

        } catch (Exception ex) {

            message("GRN could not be saved: " + ex.getMessage(), true);
        }
    }

    // =========================================================
    // GRN HISTORY
    // =========================================================

    private void showGrnHistory() {

        String orderId = selectedOrderId();

        if (orderId == null) {
            message("Select a purchase order first", true);
            return;
        }

        List<GrnSummary> receipts =
                purchaseDao.receiptsForOrder(orderId);

        if (receipts.isEmpty()) {
            message(
                    "No GRN has been created for this purchase order yet",
                    false
            );
            return;
        }

        DefaultTableModel historyModel = new DefaultTableModel(
                new Object[]{
                        "GRN No", "Supplier Invoice",
                        "Invoice Date", "Received By", "GRN Total (₹)"
                }, 0
        ) {
            @Override
            public boolean isCellEditable(int row, int column) {
                return false;
            }
        };

        for (GrnSummary grn : receipts) {

            historyModel.addRow(new Object[]{
                    grn.grnNo(),
                    grn.supplierInvoiceNo() == null
                            ? "-" : grn.supplierInvoiceNo(),
                    grn.supplierInvoiceDate(),
                    grn.receivedBy(),
                    new BigDecimal(grn.total()).setScale(
                            2, java.math.RoundingMode.HALF_UP
                    )
            });
        }

        JTable historyTable = new JTable(historyModel);

        historyTable.setRowHeight(32);
        historyTable.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        historyTable.setPreferredScrollableViewportSize(
                new Dimension(650, 220)
        );

        historyTable.setDefaultRenderer(
                Object.class, new PurchaseTableRenderer()
        );

        historyTable.getTableHeader().setFont(ui(Font.BOLD, 11));

        historyTable.setRowSelectionInterval(0, 0);

        JPanel panel = new JPanel(new BorderLayout(8, 8));

        panel.add(new JScrollPane(historyTable), BorderLayout.CENTER);

        JLabel hint = new JLabel(
                "Select a GRN and choose View Items to inspect received products."
        );

        hint.setForeground(MUTED);

        panel.add(hint, BorderLayout.SOUTH);

        Object[] options = {"View Items", "Close"};

        while (JOptionPane.showOptionDialog(
                this, panel, "GRN History",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE,
                null, options, options[0]
        ) == 0) {

            int selected = historyTable.getSelectedRow();

            if (selected < 0) {
                message("Select a GRN", true);
                continue;
            }

            GrnSummary grn =
                    receipts.get(historyTable.convertRowIndexToModel(selected));

            List<GrnItem> items =
                    purchaseDao.receiptItems(grn.id());

            StringBuilder text = new StringBuilder();

            text.append("GRN: ").append(grn.grnNo()).append("\n\n");

            for (GrnItem item : items) {

                text.append(item.productName())
                        .append("  |  Qty: ")
                        .append(item.qty().stripTrailingZeros().toPlainString())
                        .append("  |  Rate: ₹")
                        .append(item.unitCost().toPlainString())
                        .append("  |  Total: ₹")
                        .append(item.total().toPlainString())
                        .append("\n");
            }

            JOptionPane.showMessageDialog(
                    this,
                    text.toString(),
                    "GRN Items",
                    JOptionPane.INFORMATION_MESSAGE
            );
        }
    }

    // =========================================================
    // STATUS MESSAGE
    // =========================================================

    private void message(String text, boolean error) {

        status.setText(text);
        status.setForeground(error ? RED : GREEN);
    }
}
