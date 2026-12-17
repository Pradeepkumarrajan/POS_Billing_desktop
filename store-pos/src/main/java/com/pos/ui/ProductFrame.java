package com.pos.ui;

import com.pos.dao.ProductDao;
import com.pos.model.Product;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableRowSorter;

import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Comparator;
import com.pos.security.Permission;

public class ProductFrame extends JFrame {

    // ---------- theme (same as dashboard / billing) ----------
    private static final Color NAVY  = new Color(15, 29, 49);
    private static final Color NAVY2 = new Color(24, 43, 68);
    private static final Color TEAL  = new Color(0, 150, 143);
    private static final Color BG    = new Color(244, 247, 251);
    private static final Color TEXT  = new Color(34, 48, 68);
    private static final Color MUTED = new Color(113, 129, 149);
    private static final Color LINE  = new Color(229, 235, 242);
    private static final Color ERR   = new Color(200, 60, 60);

    private final ProductDao dao = new ProductDao();
    private boolean denied;

    private final DefaultTableModel model =
            new DefaultTableModel(
                    new String[]{
    "PRODUCT NAME", "BARCODE", "SALE PRICE",
    "TAX %", "UNIT", "STOCK"
}, 0) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return false;
                }
            };

    private final RoundField name    = new RoundField("e.g. Basmati Rice 1kg");
    private final RoundField barcode = new RoundField("Scan or type barcode");
    private final RoundField price   = new RoundField("0.00");
    private final RoundField tax     = new RoundField("0");
    private final RoundField stock   = new RoundField("0");
    private final RoundField perBox  = new RoundField("e.g. 10");
    private final RoundField nosRate = new RoundField("0.00");
    private final JPanel boxRow = new JPanel(new GridBagLayout());
    private final java.util.List<Product> rows = new java.util.ArrayList<>();   // same order as table model
    private Product editing;          // null = adding a new product
    private String loadedStock = "";
    private final JLabel formTitle = lbl("ADD NEW PRODUCT", ui(Font.BOLD, 11), MUTED);
    private final JLabel boxHint = lbl("", ui(Font.PLAIN, 12), MUTED);
    private final AppButton saveBtn = new AppButton("+  Save Product", Kind.PRIMARY);
    private final com.pos.dao.MasterDataDao masterDao = new com.pos.dao.MasterDataDao();
    // order: group, brand, section, rack, tax (same as MasterDataDao.Type)
    private final java.util.List<JComboBox<com.pos.dao.MasterDataDao.Entry>> masters = new java.util.ArrayList<>();
    private boolean loadingMasters;
    private final RoundField search  = new RoundField("Search name or barcode...");

    private final JLabel message = new JLabel("Ready");
    private final JLabel countLabel = new JLabel("0 Products");
    private final StatChip totalChip = new StatChip("TOTAL PRODUCTS");
    private final StatChip outChip = new StatChip("OUT OF STOCK");

    private JTable table;
    private TableRowSorter<DefaultTableModel> sorter;

    public ProductFrame() {

        super("Prixo Billing | Product Master");

                if (UserSession.current() == null
                || !UserSession.current().can(Permission.PRODUCTS)) {
            JOptionPane.showMessageDialog(null,
                    "Administrator access is required.",
                    "Access Denied", JOptionPane.WARNING_MESSAGE);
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
        body.setBorder(new EmptyBorder(18, 24, 10, 24));
        body.add(createFormCard(), BorderLayout.NORTH);
        body.add(createTableCard(), BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);

        add(createFooter(), BorderLayout.SOUTH);
        
              unit.setFont(ui(Font.PLAIN, 14));
unit.setForeground(TEXT);
unit.setBackground(new Color(247, 249, 252));
unit.setPreferredSize(new Dimension(100, 40));
        unit.setMinimumSize(new Dimension(70, 40));
        unit.putClientProperty("FlatLaf.style", "buttonBackground: #F7F9FC; buttonEditableBackground: #F7F9FC");

        loadProducts();
        setupShortcuts();
    }

    /** A denied frame must never show up as an empty window. */
    @Override
    public void setVisible(boolean b) {
        if (denied) return;
        super.setVisible(b);
    }
    
    
    
        private final JComboBox<String> unit = new JComboBox<>(
        new String[]{
            "PCS", "NOS", "KG", "G", "LTR",
            "ML", "MTR", "FT", "BOX", "PACK", "DOZEN"
        }
                
                
);
        
  

    // =====================================================================
    //  SMALL COMPONENTS
    // =====================================================================

    private static Font ui(int style, int size) {
        return new Font("Segoe UI", style, size);
    }

    private static JLabel lbl(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        return l;
    }

    private static class RoundedPanel extends JPanel {
        private final int radius;
        private final Color fill;

        RoundedPanel(int radius, Color fill, LayoutManager lm) {
            super(lm);
            this.radius = radius;
            this.fill = fill;
            setOpaque(false);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth() - 3, h = getHeight() - 4;
            g2.setColor(new Color(15, 29, 49, 10));
            g2.fillRoundRect(1, 3, w, h, radius, radius);
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, w, h, radius, radius);
            g2.setColor(new Color(224, 231, 239));
            g2.drawRoundRect(0, 0, w, h, radius, radius);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Rounded text field with placeholder + teal focus ring. */
    private static class RoundField extends JTextField {
        private final String hint;
        private boolean focused;

        RoundField(String hint) {
            this.hint = hint;
            setOpaque(false);
            setBorder(new EmptyBorder(8, 12, 8, 12));
            setFont(ui(Font.PLAIN, 14));
            setForeground(TEXT);
            setCaretColor(TEAL);
            setPreferredSize(new Dimension(100, 40));
            setMinimumSize(new Dimension(70, 40));
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { focused = true; repaint(); }
                @Override public void focusLost(FocusEvent e) { focused = false; repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(new Color(247, 249, 252));
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            g2.setStroke(new BasicStroke(focused ? 2f : 1f));
            g2.setColor(focused ? TEAL : LINE);
            g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 12, 12);
            g2.dispose();
            super.paintComponent(g);
            if (getText().isEmpty()) {
                Graphics2D h = (Graphics2D) g.create();
                h.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                h.setColor(new Color(160, 172, 188));
                h.setFont(ui(Font.PLAIN, 13));
                FontMetrics fm = h.getFontMetrics();
                h.drawString(hint, getInsets().left, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                h.dispose();
            }
        }
    }

    private enum Kind { PRIMARY, SOFT }

    private static class AppButton extends JButton {
        private final Kind kind;
        private boolean hover;

        AppButton(String text, Kind kind) {
            super(text);
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(ui(Font.BOLD, 13));
            setBorder(new EmptyBorder(10, 20, 10, 20));
            setForeground(kind == Kind.PRIMARY ? Color.WHITE : TEXT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (kind == Kind.PRIMARY) {
                g2.setColor(hover ? new Color(0, 128, 122) : TEAL);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            } else {
                g2.setColor(hover ? new Color(225, 243, 241) : new Color(240, 244, 249));
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
                g2.setColor(LINE);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /** Small stat card shown in the header. */
    private static class StatChip extends JPanel {
        private final JLabel value = lbl("0", ui(Font.BOLD, 20), Color.WHITE);

        StatChip(String caption) {
            setOpaque(false);
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setBorder(new EmptyBorder(8, 16, 9, 16));
            add(lbl(caption, ui(Font.BOLD, 9), new Color(140, 175, 200)));
            add(Box.createVerticalStrut(2));
            add(value);
        }

        void setValue(int n) { value.setText(String.valueOf(n)); }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(NAVY2);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // =====================================================================
    //  HEADER
    // =====================================================================

    private JPanel createHeader() {

        JPanel header = new JPanel(new BorderLayout(16, 0));
        header.setBackground(NAVY);
        header.setBorder(new EmptyBorder(14, 24, 14, 24));

        JLabel mark = LogoMark.create(46);
        mark.setPreferredSize(new Dimension(46, 46));

        JPanel markWrap = new JPanel(new GridBagLayout());
        markWrap.setOpaque(false);
        markWrap.add(mark);

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(lbl("PRIXO BILLING  /  INVENTORY", ui(Font.BOLD, 10), new Color(119, 200, 190)));
        titles.add(Box.createVerticalStrut(3));
        titles.add(lbl("Product Master", ui(Font.BOLD, 23), Color.WHITE));
        titles.add(Box.createVerticalStrut(2));
        titles.add(lbl("Manage products, pricing and stock", ui(Font.PLAIN, 12), new Color(190, 210, 228)));

        JPanel left = new JPanel(new BorderLayout(14, 0));
        left.setOpaque(false);
        left.add(markWrap, BorderLayout.WEST);
        left.add(titles, BorderLayout.CENTER);

        JLabel admin = new JLabel("ADMIN", SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(0, 150, 143, 70));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                g2.dispose();
                super.paintComponent(g);
            }
        };
        admin.setForeground(new Color(140, 235, 225));
        admin.setFont(ui(Font.BOLD, 11));
        admin.setBorder(new EmptyBorder(6, 14, 6, 14));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        right.setOpaque(false);
        right.add(totalChip);
        right.add(outChip);
        right.add(admin);

        header.add(left, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        return header;
    }
    


    // =====================================================================
    //  ADD PRODUCT FORM
    // =====================================================================

    private JPanel createFormCard() {

        RoundedPanel card = new RoundedPanel(16, Color.WHITE, new BorderLayout(0, 12));
        card.setBorder(new EmptyBorder(16, 20, 20, 20));

        JPanel heading = new JPanel(new BorderLayout());
        heading.setOpaque(false);
        heading.add(formTitle, BorderLayout.WEST);
        heading.add(lbl("* Required fields   |   Enter = Save   |   Esc = Clear",
                ui(Font.PLAIN, 11), new Color(148, 160, 176)), BorderLayout.EAST);

        JPanel row = new JPanel(new GridBagLayout());
        row.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.gridy = 0;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.SOUTH;

       addFieldToRow(row, gbc, 0, "Product Name *", name, 2.0);
addFieldToRow(row, gbc, 1, "Barcode", barcode, 1.4);
addFieldToRow(row, gbc, 2, "Sale Price (₹) *", price, 1.0);
addFieldToRow(row, gbc, 3, "Tax (%)", tax, 0.7);
addFieldToRow(row, gbc, 4, "Unit *", unit, 0.9);
addFieldToRow(row, gbc, 5, "Opening Stock", stock, 0.9);

        AppButton clear = new AppButton("Clear", Kind.SOFT);
        clear.addActionListener(e -> clearForm());
        saveBtn.addActionListener(e -> addProduct());

        // second line: Item Group, Brand, Section, Rack, Tax master + the action buttons
        gbc.gridy = 1;
        addMasterFields(row, gbc);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(clear);
        buttons.add(saveBtn);
        gbc.gridx = 5;
        gbc.weightx = 1.4;
        gbc.fill = GridBagConstraints.NONE;
        gbc.anchor = GridBagConstraints.SOUTHEAST;
        gbc.insets = new Insets(12, 0, 0, 0);
        row.add(buttons, gbc);

        // third line, only for Unit = BOX (price field becomes the box rate)
        boxRow.setOpaque(false);
        GridBagConstraints bc = new GridBagConstraints();
        bc.gridy = 0;
        addFieldToRow(boxRow, bc, 0, "Nos per Box *", perBox, 1.0);
        addFieldToRow(boxRow, bc, 1, "Rate per Nos (\u20B9) *", nosRate, 1.0);
        bc.gridx = 2;
        bc.weightx = 3.0;
        bc.anchor = GridBagConstraints.SOUTHWEST;
        boxHint.setText("Sale Price = 1 box rate   |   Opening Stock = no. of boxes");
        boxRow.add(boxHint, bc);
        boxRow.setVisible(false);
        gbc.gridy = 2;
        gbc.gridx = 0;
        gbc.gridwidth = 6;
        gbc.weightx = 1;
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.anchor = GridBagConstraints.WEST;
        gbc.insets = new Insets(0, 0, 0, 0);
        row.add(boxRow, gbc);

        card.add(heading, BorderLayout.NORTH);
        card.add(row, BorderLayout.CENTER);

        unit.addActionListener(e -> {
            boxRow.setVisible("BOX".equals(unit.getSelectedItem()));
            card.revalidate();
            card.repaint();
        });
        return card;
    }

   private void addFieldToRow(
        JPanel panel,
        GridBagConstraints gbc,
        int column,
        String labelText,
        JComponent field,
        double weight
) {

    JPanel fieldPanel = new JPanel(new BorderLayout(0, 6));
    fieldPanel.setOpaque(false);

    fieldPanel.add(
            lbl(labelText, ui(Font.BOLD, 12), TEXT),
            BorderLayout.NORTH
    );

    fieldPanel.add(field, BorderLayout.CENTER);

    gbc.gridx = column;
    gbc.weightx = weight;
    gbc.fill = GridBagConstraints.HORIZONTAL;
    gbc.insets = new Insets(gbc.gridy > 0 ? 12 : 0, 0, 0, 12);
    gbc.anchor = GridBagConstraints.SOUTH;
    gbc.gridwidth = 1;

    panel.add(fieldPanel, gbc);
}

    // =====================================================================
    //  PRODUCT TABLE
    // =====================================================================

    private static final Comparator<Object> NUMERIC = (a, b) -> toNumber(a).compareTo(toNumber(b));

    private static BigDecimal toNumber(Object o) {
        try {
            return new BigDecimal(String.valueOf(o).replaceAll("[^0-9.\\-]", ""));
        } catch (Exception ex) {
            return BigDecimal.ZERO;
        }
    }

    private JPanel createTableCard() {

        RoundedPanel card = new RoundedPanel(16, Color.WHITE, new BorderLayout(0, 14));
        card.setBorder(new EmptyBorder(16, 20, 20, 20));

        // toolbar
        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setOpaque(false);

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.add(lbl("Product Inventory", ui(Font.BOLD, 18), TEXT));
        left.add(Box.createVerticalStrut(3));
        countLabel.setFont(ui(Font.PLAIN, 12));
        countLabel.setForeground(MUTED);
        left.add(countLabel);

        search.setPreferredSize(new Dimension(280, 40));
        search.setToolTipText("Search product name or barcode");
        AppButton refresh = new AppButton("Refresh", Kind.SOFT);
        refresh.addActionListener(e -> loadProducts());
        AppButton edit = new AppButton("Edit Selected", Kind.SOFT);
        edit.addActionListener(e -> startEdit());

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        right.add(search);
        right.add(edit);
        right.add(refresh);

        toolbar.add(left, BorderLayout.WEST);
        toolbar.add(right, BorderLayout.EAST);

        // table (with empty-state message)
        table = new JTable(model) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (getRowCount() == 0) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setColor(new Color(160, 172, 188));
                    g2.setFont(ui(Font.BOLD, 16));
                    String a = "No products found";
                    g2.drawString(a, (getWidth() - g2.getFontMetrics().stringWidth(a)) / 2, getHeight() / 2 - 2);
                    g2.setFont(ui(Font.PLAIN, 12));
                    String b = "Add a product above or change your search";
                    g2.drawString(b, (getWidth() - g2.getFontMetrics().stringWidth(b)) / 2, getHeight() / 2 + 20);
                    g2.dispose();
                }
            }
        };

        table.setFont(ui(Font.PLAIN, 14));
        table.setForeground(TEXT);
        table.setBackground(Color.WHITE);
        table.setRowHeight(42);
        table.setSelectionBackground(new Color(225, 243, 241));
        table.setSelectionForeground(TEXT);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setFocusable(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.rowAtPoint(e.getPoint()) >= 0) startEdit();
            }
        });

        JTableHeader header = table.getTableHeader();
        header.setPreferredSize(new Dimension(0, 38));
        header.setReorderingAllowed(false);
        header.setDefaultRenderer(new HeaderRenderer());

        sorter = new TableRowSorter<>(model);
        sorter.setComparator(2, NUMERIC);
        sorter.setComparator(3, NUMERIC);
        sorter.setComparator(5, NUMERIC);
      
        table.setRowSorter(sorter);

      table.getColumnModel().getColumn(0).setPreferredWidth(240);
table.getColumnModel().getColumn(1).setPreferredWidth(150);
table.getColumnModel().getColumn(2).setPreferredWidth(130);
table.getColumnModel().getColumn(3).setPreferredWidth(90);
table.getColumnModel().getColumn(4).setPreferredWidth(190);
table.getColumnModel().getColumn(5).setPreferredWidth(110);

        table.setDefaultRenderer(Object.class, new ProductTableRenderer());

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(LINE));
        scroll.getViewport().setBackground(Color.WHITE);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(9, 0));

        // search filter
        search.getDocument().addDocumentListener(new DocumentListener() {
            private void filter() {
                String value = search.getText().trim();
                if (value.isEmpty()) {
                    sorter.setRowFilter(null);
                } else {
                    sorter.setRowFilter(RowFilter.regexFilter(
                            "(?i)" + java.util.regex.Pattern.quote(value)));
                }
                updateCount();
            }
            @Override public void insertUpdate(DocumentEvent e) { filter(); }
            @Override public void removeUpdate(DocumentEvent e) { filter(); }
            @Override public void changedUpdate(DocumentEvent e) { filter(); }
        });

        card.add(toolbar, BorderLayout.NORTH);
        card.add(scroll, BorderLayout.CENTER);
        return card;
    }

private static int alignFor(int col) {
    return (col == 2 || col == 3 || col == 5)
            ? SwingConstants.RIGHT
            : SwingConstants.LEFT;
}

    private static class HeaderRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, v, false, false, row, col);
            setHorizontalAlignment(alignFor(col));
            setBackground(new Color(247, 249, 252));
            setForeground(MUTED);
            setFont(ui(Font.BOLD, 10));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, LINE),
                    new EmptyBorder(0, 14, 0, 14)));
            return this;
        }
    }

    private static class ProductTableRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                                                                 boolean focused, int row, int column) {
            super.getTableCellRendererComponent(t, value, selected, false, row, column);

            setHorizontalAlignment(alignFor(column));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(238, 242, 247)),
                    new EmptyBorder(0, 14, 0, 14)));

            setBackground(selected
                    ? new Color(225, 243, 241)
                    : row % 2 == 0 ? Color.WHITE : new Color(250, 251, 253));

            setForeground(TEXT);
            setFont(ui(Font.PLAIN, 14));

            switch (column) {
                case 0 -> setFont(ui(Font.BOLD, 14));
                case 1 -> setForeground(MUTED);
                case 2 -> setFont(ui(Font.BOLD, 14));
                case 5 -> {
                    boolean out = toNumber(value).signum() <= 0;
                    setForeground(out ? ERR : new Color(45, 135, 105));
                    setFont(ui(Font.BOLD, 14));
                }
                default -> { }
            }
            return this;
        }
    }

    // =====================================================================
    //  FOOTER
    // =====================================================================

    private JPanel createFooter() {

        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Color.WHITE);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE),
                new EmptyBorder(9, 24, 9, 24)));

        message.setFont(ui(Font.BOLD, 12));
        message.setForeground(MUTED);

        footer.add(message, BorderLayout.WEST);
        footer.add(lbl("Prixo Billing  |  Inventory Management", ui(Font.PLAIN, 11), new Color(148, 160, 176)),
                BorderLayout.EAST);
        return footer;
    }

    // =====================================================================
    //  LOAD / ADD / CLEAR (logic unchanged)
    // =====================================================================

    private void loadProducts() {

        model.setRowCount(0);
        rows.clear();

        try {
            int outOfStock = 0;

            for (Product p : dao.all()) {

                if (p.stock().signum() <= 0) outOfStock++;
                rows.add(p);

              model.addRow(new Object[]{
        p.name(),
        p.barcode(),
        "₹ " + p.salePrice().setScale(2, java.math.RoundingMode.HALF_UP).toPlainString(),
        p.taxPercent().stripTrailingZeros().toPlainString() + "%",
        p.hasBox()
                ? "Box of " + p.pcsPerBox().stripTrailingZeros().toPlainString()
                        + " = \u20B9" + p.boxPrice().stripTrailingZeros().toPlainString()
                : p.unit(),
        p.stock().stripTrailingZeros().toPlainString()
});
            }

            totalChip.setValue(model.getRowCount());
            outChip.setValue(outOfStock);
            updateCount();
            showMessage("Products loaded successfully", TEAL);

        } catch (Exception ex) {

            showMessage("Unable to load products", ERR);

            JOptionPane.showMessageDialog(this, ex.getMessage(),
                    "Database Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void addProduct() {

        try {

            String productName = name.getText().trim();
            String productBarcode = barcode.getText().trim();

            if (productName.isEmpty()) {
                showMessage("Product name is required", ERR);
                name.requestFocus();
                return;
            }

            if (price.getText().trim().isEmpty()) {
                showMessage("Sale price is required", ERR);
                price.requestFocus();
                return;
            }

            BigDecimal salePrice = new BigDecimal(price.getText().trim());
            BigDecimal taxValue = new BigDecimal(tax.getText().trim());
            BigDecimal stockValue = new BigDecimal(stock.getText().trim());

            // an existing product may already have negative stock; only check it if it was changed
            boolean stockChanged = editing == null || !stock.getText().trim().equals(loadedStock);

            if (salePrice.signum() < 0 || taxValue.signum() < 0 || (stockChanged && stockValue.signum() < 0)) {
                showMessage("Price, tax and stock cannot be negative", ERR);
                return;
            }

            String selectedUnit = String.valueOf(unit.getSelectedItem());

            BigDecimal pcs = BigDecimal.ZERO;
            BigDecimal boxPrice = BigDecimal.ZERO;

            if ("BOX".equals(selectedUnit)) {
                pcs = new BigDecimal(perBox.getText().trim());
                BigDecimal rate = new BigDecimal(nosRate.getText().trim());
                if (pcs.signum() <= 0 || pcs.stripTrailingZeros().scale() > 0 || rate.signum() < 0) {
                    showMessage("Enter a whole number for Nos per box and a valid Nos rate", ERR);
                    return;
                }
                boxPrice = salePrice;                      // Sale Price field = box rate
                salePrice = rate;                          // base rate = per Nos
                if (editing == null) stockValue = stockValue.multiply(pcs);   // edit mode already shows Nos
                selectedUnit = "NOS";
            }

            if (editing != null) {
                dao.update(editing.id(), productName, productBarcode, salePrice, taxValue,
                        stockChanged ? stockValue : null, selectedUnit, pcs, boxPrice);
                masterDao.assign(editing.id(), masterIds());
                clearForm();
                loadProducts();
                showMessage("Product updated successfully!", TEAL);
                return;
            }

            String newId = dao.insert(productName, productBarcode, salePrice, taxValue, stockValue,
                    selectedUnit, pcs, boxPrice);
            masterDao.assign(newId, masterIds());

            showMessage("Product saved successfully!", TEAL);

            clearForm();
            loadProducts();
            showMessage("Product saved successfully!", TEAL);

        } catch (NumberFormatException ex) {
            showMessage("Enter valid numeric values", ERR);
        } catch (IllegalStateException ex) {
            showMessage(ex.getMessage(), ERR);
        } catch (SQLException ex) {
            showMessage("Unable to save. Check barcode uniqueness.", ERR);
        }
    }

    private void startEdit() {
        int view = table.getSelectedRow();
        if (view < 0) { showMessage("Select a product to edit", ERR); return; }
        Product p = rows.get(table.convertRowIndexToModel(view));
        editing = p;

        name.setText(p.name());
        barcode.setText(p.barcode() == null ? "" : p.barcode());
        tax.setText(p.taxPercent().toPlainString());
        price.setText((p.hasBox() ? p.boxPrice() : p.salePrice()).toPlainString());
        perBox.setText(p.hasBox() ? p.pcsPerBox().stripTrailingZeros().toPlainString() : "");
        nosRate.setText(p.hasBox() ? p.salePrice().toPlainString() : "");
        loadedStock = p.stock().stripTrailingZeros().toPlainString();
        stock.setText(loadedStock);

        String u = p.hasBox() ? "BOX" : p.unit();
        if (((DefaultComboBoxModel<String>) unit.getModel()).getIndexOf(u) < 0) unit.addItem(u);
        unit.setSelectedItem(u);

        try {
            var links = masterDao.linked(p.id());
            for (int i = 0; i < 4; i++) select(masters.get(i), links[i]);
            masters.get(4).setSelectedIndex(0);
        } catch (SQLException ex) {
            showMessage(ex.getMessage(), ERR);
            editing = null;            // do not risk overwriting the links
            return;
        }

        setFormMode("EDIT PRODUCT  -  " + p.name(), "Update Product", "Stock (Nos / units)",
                "Sale Price = 1 box rate   |   Stock = total Nos (not boxes)");
        name.requestFocusInWindow();
        showMessage("Editing: " + p.name() + "   (Esc to cancel)", TEAL);
    }

    private void setFormMode(String title, String button, String stockLabel, String hint) {
        formTitle.setText(title);
        saveBtn.setText(button);
        boxHint.setText(hint);
        Container cell = stock.getParent();
        BorderLayout layout = (BorderLayout) cell.getLayout();
        ((JLabel) layout.getLayoutComponent(BorderLayout.NORTH)).setText(stockLabel);
    }

    private void addMasterFields(JPanel row, GridBagConstraints g) {
        com.pos.dao.MasterDataDao.Type[] types = com.pos.dao.MasterDataDao.Type.values();
        for (int i = 0; i < types.length; i++) {
            JComboBox<com.pos.dao.MasterDataDao.Entry> box = new JComboBox<>();
            box.setRenderer(new DefaultListCellRenderer() {
                @Override public Component getListCellRendererComponent(JList<?> list, Object value,
                        int index, boolean selected, boolean focus) {
                    super.getListCellRendererComponent(list, value, index, selected, focus);
                    setText(value instanceof com.pos.dao.MasterDataDao.Entry e ? e.name() : "-- None --");
                    return this;
                }
            });
            styleCombo(box);
            masters.add(box);
            addFieldToRow(row, g, i, types[i].label, box, i == 0 ? 2.0 : i == 1 ? 1.4 : i == 2 ? 1.0 : i == 3 ? 0.7 : 0.9);
        }
        JComboBox<com.pos.dao.MasterDataDao.Entry> taxBox = masters.get(4);
        taxBox.addActionListener(e -> {
            if (!loadingMasters && taxBox.getSelectedItem() instanceof com.pos.dao.MasterDataDao.Entry t) {
                tax.setText(t.rate());
            }
        });
        loadMasters();
        // pick up entries added in Inventory Masters while this screen is open
        addWindowListener(new java.awt.event.WindowAdapter() {
            @Override public void windowActivated(java.awt.event.WindowEvent e) { loadMasters(); }
        });
    }

    private static void styleCombo(JComboBox<?> box) {
        box.setFont(ui(Font.PLAIN, 14));
        box.setForeground(TEXT);
        box.setBackground(new Color(247, 249, 252));
        box.setPreferredSize(new Dimension(100, 40));
        box.setMinimumSize(new Dimension(70, 40));
        box.putClientProperty("FlatLaf.style", "buttonBackground: #F7F9FC; buttonEditableBackground: #F7F9FC");
    }

    private void loadMasters() {
        loadingMasters = true;
        try {
            com.pos.dao.MasterDataDao.Type[] types = com.pos.dao.MasterDataDao.Type.values();
            for (int i = 0; i < types.length; i++) {
                JComboBox<com.pos.dao.MasterDataDao.Entry> box = masters.get(i);
                var old = (com.pos.dao.MasterDataDao.Entry) box.getSelectedItem();
                box.removeAllItems();
                box.addItem(null);
                for (var entry : masterDao.list(types[i])) box.addItem(entry);
                select(box, old);
            }
        } catch (RuntimeException ex) {
            showMessage(ex.getMessage(), ERR);
        } finally {
            loadingMasters = false;
        }
    }

    private void select(JComboBox<com.pos.dao.MasterDataDao.Entry> box, com.pos.dao.MasterDataDao.Entry wanted) {
        if (wanted == null) { box.setSelectedIndex(0); return; }
        for (int i = 1; i < box.getItemCount(); i++) {
            if (box.getItemAt(i).id().equals(wanted.id())) { box.setSelectedIndex(i); return; }
        }
        box.addItem(wanted);          // deactivated master still linked to this product
        box.setSelectedItem(wanted);
    }

    private String[] masterIds() {
        String[] ids = new String[4];
        for (int i = 0; i < 4; i++) {
            var e = (com.pos.dao.MasterDataDao.Entry) masters.get(i).getSelectedItem();
            ids[i] = e == null ? null : e.id();
        }
        return ids;
    }

    private void clearForm() {
        for (var box : masters) if (box.getItemCount() > 0) box.setSelectedIndex(0);
        editing = null;
        table.clearSelection();
        setFormMode("ADD NEW PRODUCT", "+  Save Product", "Opening Stock",
                "Sale Price = 1 box rate   |   Opening Stock = no. of boxes");

        name.setText("");
        barcode.setText("");
        price.setText("");
        tax.setText("0");
        stock.setText("0");
        unit.setSelectedItem("PCS");
        perBox.setText("");
        nosRate.setText("");

        name.requestFocusInWindow();

        showMessage("Form cleared", MUTED);
    }

    private void updateCount() {

        int total = model.getRowCount();
        int visible = table == null ? total : table.getRowCount();

        countLabel.setText(visible == total
                ? total + " Products"
                : visible + " of " + total + " Products");
    }

    private void showMessage(String text, Color color) {
        message.setText(text);
        message.setForeground(color);
    }

    // =====================================================================
    //  KEYBOARD SHORTCUTS
    // =====================================================================

    private void setupShortcuts() {

        // Enter saves the product, but not while typing in the search box
        getRootPane().registerKeyboardAction(
                e -> {
                    if (KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner() == search) return;
                    addProduct();
                },
                KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);

        getRootPane().registerKeyboardAction(
                e -> clearForm(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
    }
}