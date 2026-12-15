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
import com.pos.security.Permission;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.AbstractTableModel;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import com.pos.dao.LedgerDao;
import com.pos.model.Ledger;

import java.util.UUID;

/**
 * Main billing screen.
 * Shortcuts: F2 search | F4 change qty | F5 new bill | F6 hold | F7 resume | F8 bill discount | F12 pay | Del remove item
 * Tip: type  3*1001  to add quantity 3 of barcode 1001.
 */
public class BillingFrame extends JFrame {
    private static final boolean TAX_INCLUSIVE = false;   // later: make this a Settings option

    // ---------- theme (same as dashboard) ----------
    private static final Color NAVY  = new Color(15, 29, 49);
    private static final Color NAVY2 = new Color(24, 43, 68);
    private static final Color TEAL  = new Color(0, 150, 143);
    private static final Color BG    = new Color(244, 247, 251);
    private static final Color TEXT  = new Color(34, 48, 68);
    private static final Color MUTED = new Color(113, 129, 149);
    private static final Color LINE  = new Color(229, 235, 242);

    private final ProductDao productDao = new ProductDao();
    private final BillDao billDao = new BillDao();
    private final HeldBillDao heldDao = new HeldBillDao();
    private final LedgerDao ledgerDao = new LedgerDao();

    private final AppButton resumeBtn = new AppButton("Resume  (F7)", Kind.SOFT);
    private final ItemTableModel model = new ItemTableModel();
    private final JTable table = new JTable(model) {
        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getRowCount() == 0) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(new Color(160, 172, 188));
                g2.setFont(ui(Font.BOLD, 17));
                String a = "No items in this bill";
                g2.drawString(a, (getWidth() - g2.getFontMetrics().stringWidth(a)) / 2, getHeight() / 2 - 4);
                g2.setFont(ui(Font.PLAIN, 13));
                String b = "Scan a barcode or type an item name to start billing";
                g2.drawString(b, (getWidth() - g2.getFontMetrics().stringWidth(b)) / 2, getHeight() / 2 + 20);
                g2.dispose();
            }
        }
    };
    private final SearchField scanField = new SearchField("Barcode or name, press Enter   |   3*1001 = qty 3");
    private final JLabel subLbl = value("0.00", TEXT);
    private final JLabel taxLbl = value("0.00", TEXT);
    private final JLabel discLbl = value("0.00", new Color(205, 130, 20));
    private final JLabel totalLbl = new JLabel("₹ 0.00", SwingConstants.LEFT);
    private final JLabel countLbl = new JLabel("0 items");
    private final JLabel statusLbl = new JLabel("Ready");
    private final JLabel clockLbl = new JLabel();
    private BigDecimal billDiscount = BigDecimal.ZERO;

    public BillingFrame() {
        super("Prixo Billing | Billing");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1240, 780);
        setMinimumSize(new Dimension(1100, 700));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG);
        setLayout(new BorderLayout());

        add(buildHeader(), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(18, 0));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(18, 24, 14, 24));
        body.add(buildLeft(), BorderLayout.CENTER);
        body.add(buildRight(), BorderLayout.EAST);
        add(body, BorderLayout.CENTER);

        add(buildBottom(), BorderLayout.SOUTH);

        bindKeys();
        startClock();
        refresh();
        updateResumeButton();
        SwingUtilities.invokeLater(scanField::requestFocusInWindow);
    }

    // =====================================================================
    //  SMALL HELPERS / COMPONENTS
    // =====================================================================

    private static Font ui(int style, int size) { return new Font("Segoe UI", style, size); }

    private static JLabel lbl(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        return l;
    }

    /** Left aligned panel that never stretches vertically in a BoxLayout. */
    private static class Block extends JPanel {
        Block(LayoutManager lm) {
            super(lm);
            setOpaque(false);
            setAlignmentX(LEFT_ALIGNMENT);
        }
        @Override public Dimension getMaximumSize() {
            if (isMaximumSizeSet()) return super.getMaximumSize();
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }
    }

    private static class RoundedPanel extends Block {
        private final int radius;
        private final Color fill;
        RoundedPanel(int radius, Color fill, LayoutManager lm) {
            super(lm);
            this.radius = radius;
            this.fill = fill;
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

    private static class GradientCard extends Block {
        GradientCard(LayoutManager lm) { super(lm); }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            g2.setPaint(new GradientPaint(0, 0, new Color(14, 38, 64), w, h, new Color(0, 138, 138)));
            g2.fillRoundRect(0, 0, w, h, 18, 18);
            g2.setClip(new java.awt.geom.RoundRectangle2D.Float(0, 0, w, h, 18, 18));
            g2.setColor(new Color(255, 255, 255, 18));
            g2.fillOval(w - 120, -60, 190, 190);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static class SearchField extends JTextField {
        private final String hint;
        private boolean focused;
        SearchField(String hint) {
            this.hint = hint;
            setOpaque(false);
            setBorder(new EmptyBorder(12, 18, 12, 18));
            setFont(ui(Font.PLAIN, 22));
            setForeground(TEXT);
            setCaretColor(TEAL);
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { focused = true; repaint(); }
                @Override public void focusLost(FocusEvent e) { focused = false; repaint(); }
            });
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(new Color(247, 249, 252));
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            g2.setStroke(new BasicStroke(focused ? 2f : 1f));
            g2.setColor(focused ? TEAL : LINE);
            g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 14, 14);
            g2.dispose();
            super.paintComponent(g);
            if (getText().isEmpty()) {
                Graphics2D h = (Graphics2D) g.create();
                h.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                h.setColor(new Color(160, 172, 188));
                h.setFont(ui(Font.PLAIN, 15));
                FontMetrics fm = h.getFontMetrics();
                h.drawString(hint, getInsets().left, (getHeight() + fm.getAscent() - fm.getDescent()) / 2);
                h.dispose();
            }
        }
    }

    private enum Kind { PRIMARY, WARN, DANGER, SOFT }

    private static class AppButton extends JButton {
        private final Kind kind;
        private boolean hover;

        AppButton(String text, Kind kind) {
            super(text);
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setFocusable(false);               // keeps focus in the scan field
            setOpaque(false);
            setFont(ui(Font.BOLD, 13));
            setBorder(new EmptyBorder(12, 14, 12, 14));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            updateFg();
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; updateFg(); repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; updateFg(); repaint(); }
            });
        }

        AppButton tall() {
            setFont(ui(Font.BOLD, 17));
            setBorder(new EmptyBorder(17, 14, 17, 14));
            return this;
        }

        private void updateFg() {
            switch (kind) {
                case PRIMARY, WARN -> setForeground(Color.WHITE);
                case DANGER -> setForeground(hover ? Color.WHITE : new Color(192, 57, 43));
                default -> setForeground(TEXT);
            }
        }

        @Override public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill, border = null;
            switch (kind) {
                case PRIMARY -> fill = hover ? new Color(0, 128, 122) : TEAL;
                case WARN -> fill = hover ? new Color(208, 110, 22) : new Color(230, 126, 34);
                case DANGER -> {
                    fill = hover ? new Color(192, 57, 43) : new Color(253, 236, 234);
                    border = new Color(192, 57, 43, 90);
                }
                default -> {
                    fill = hover ? new Color(225, 243, 241) : new Color(240, 244, 249);
                    border = LINE;
                }
            }
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            if (border != null) {
                g2.setColor(border);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // =====================================================================
    //  UI BUILDING
    // =====================================================================

    private JPanel buildHeader() {
        JPanel bar = new JPanel(new BorderLayout(16, 0));
        bar.setBackground(NAVY);
        bar.setBorder(new EmptyBorder(12, 24, 12, 24));

        // brand
        JLabel mark = new JLabel("S", SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(TEAL);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.dispose();
                super.paintComponent(g);
            }
        };
        mark.setForeground(Color.WHITE);
        mark.setFont(ui(Font.BOLD, 19));
        mark.setPreferredSize(new Dimension(38, 38));

        JPanel markWrap = new JPanel(new GridBagLayout());
        markWrap.setOpaque(false);
        markWrap.add(mark);

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(lbl("Prixo Billing", ui(Font.BOLD, 18), Color.WHITE));
        titles.add(lbl("SALES BILLING", ui(Font.BOLD, 10), new Color(119, 151, 177)));

        JPanel brand = new JPanel(new BorderLayout(12, 0));
        brand.setOpaque(false);
        brand.add(markWrap, BorderLayout.WEST);
        brand.add(titles, BorderLayout.CENTER);

        // right side: products (admin) + cashier + clock
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 18, 0));
        right.setOpaque(false);

        UserSession u = UserSession.current();
       if (u != null && u.can(Permission.PRODUCTS)) {
            AppButton products = new AppButton("Products", Kind.SOFT);
            products.setBorder(new EmptyBorder(8, 16, 8, 16));
            products.addActionListener(e -> new ProductFrame().setVisible(true));
            right.add(products);
        }

        String who = u == null ? "Cashier" : u.fullName();
        JLabel cashier = lbl(who, ui(Font.BOLD, 13), Color.WHITE);
        JLabel role = lbl(u == null ? "" : u.role().toUpperCase(), ui(Font.BOLD, 10), new Color(135, 160, 184));
        JPanel cashierBox = new JPanel();
        cashierBox.setOpaque(false);
        cashierBox.setLayout(new BoxLayout(cashierBox, BoxLayout.Y_AXIS));
        cashierBox.add(cashier);
        cashierBox.add(role);
        right.add(cashierBox);

        clockLbl.setFont(ui(Font.BOLD, 13));
        clockLbl.setForeground(new Color(190, 210, 228));
        right.add(clockLbl);

        bar.add(brand, BorderLayout.WEST);
        bar.add(right, BorderLayout.EAST);
        return bar;
    }

    private void startClock() {
        DateTimeFormatter f = DateTimeFormatter.ofPattern("EEE, dd MMM yyyy  |  hh:mm:ss a");
        clockLbl.setText(LocalDateTime.now().format(f));
        Timer t = new Timer(1000, e -> clockLbl.setText(LocalDateTime.now().format(f)));
        t.start();
        addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) { t.stop(); }
        });
    }

    private JPanel buildLeft() {
        JPanel left = new JPanel(new BorderLayout(0, 16));
        left.setOpaque(false);
        left.add(buildScanCard(), BorderLayout.NORTH);
        left.add(buildTableCard(), BorderLayout.CENTER);
        return left;
    }

    private JPanel buildScanCard() {
        RoundedPanel card = new RoundedPanel(16, Color.WHITE, new BorderLayout(0, 10));
        card.setBorder(new EmptyBorder(14, 16, 18, 16));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(lbl("SCAN BARCODE / ITEM NAME  (F2)", ui(Font.BOLD, 10), MUTED), BorderLayout.WEST);
        head.add(lbl("Tip: 3*1001 adds qty 3 of barcode 1001", ui(Font.PLAIN, 11), new Color(148, 160, 176)),
                BorderLayout.EAST);

        scanField.addActionListener(e -> onScan());
        card.add(head, BorderLayout.NORTH);
        card.add(scanField, BorderLayout.CENTER);
        return card;
    }

    private JPanel buildTableCard() {
        RoundedPanel card = new RoundedPanel(16, Color.WHITE, new BorderLayout(0, 8));
        card.setBorder(new EmptyBorder(14, 14, 18, 14));

        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.setBorder(new EmptyBorder(0, 4, 0, 4));
        head.add(lbl("CURRENT BILL", ui(Font.BOLD, 10), MUTED), BorderLayout.WEST);
        countLbl.setFont(ui(Font.BOLD, 11));
        countLbl.setForeground(TEAL);
        head.add(countLbl, BorderLayout.EAST);

        styleTable();
        JScrollPane sp = new JScrollPane(table);
        sp.setBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, LINE));
        sp.getViewport().setBackground(Color.WHITE);
        sp.getVerticalScrollBar().setUnitIncrement(18);
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(9, 0));

        card.add(head, BorderLayout.NORTH);
        card.add(sp, BorderLayout.CENTER);
        return card;
    }

    private void styleTable() {
        table.setRowHeight(44);
        table.setFont(ui(Font.PLAIN, 15));
        table.setForeground(TEXT);
        table.setBackground(Color.WHITE);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setFillsViewportHeight(true);
        table.setFocusable(false);
        table.setDefaultRenderer(Object.class, new BillCellRenderer());

        JTableHeader h = table.getTableHeader();
        h.setReorderingAllowed(false);
        h.setResizingAllowed(false);
        h.setPreferredSize(new Dimension(0, 36));
        h.setDefaultRenderer(new HeaderRenderer());

        table.getColumnModel().getColumn(0).setMinWidth(54);
        table.getColumnModel().getColumn(0).setMaxWidth(54);
        table.getColumnModel().getColumn(1).setPreferredWidth(380);
        table.getColumnModel().getColumn(2).setPreferredWidth(90);
        table.getColumnModel().getColumn(3).setPreferredWidth(110);
        table.getColumnModel().getColumn(4).setPreferredWidth(80);
        table.getColumnModel().getColumn(5).setPreferredWidth(130);
    }

    private static int alignFor(int col) {
        return col == 0 ? SwingConstants.CENTER : col == 1 ? SwingConstants.LEFT : SwingConstants.RIGHT;
    }

    private static class BillCellRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, v, false, false, row, col);
            setHorizontalAlignment(alignFor(col));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, LINE),
                    new EmptyBorder(0, 12, 0, 12)));
            setBackground(sel ? new Color(225, 243, 241) : Color.WHITE);
            setForeground(col == 0 ? MUTED : TEXT);
            setFont(col == 5 || col == 1 ? ui(Font.BOLD, 15) : ui(Font.PLAIN, 15));
            return this;
        }
    }

    private static class HeaderRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, v == null ? "" : v.toString().toUpperCase(), false, false, row, col);
            setHorizontalAlignment(alignFor(col));
            setBackground(new Color(247, 249, 252));
            setForeground(MUTED);
            setFont(ui(Font.BOLD, 10));
            setBorder(new EmptyBorder(0, 12, 0, 12));
            return this;
        }
    }

    private JPanel buildRight() {
        JPanel col = new JPanel();
        col.setOpaque(false);
        col.setLayout(new BoxLayout(col, BoxLayout.Y_AXIS));
        col.setPreferredSize(new Dimension(350, 0));

        // ---- summary card ----
        RoundedPanel summary = new RoundedPanel(16, Color.WHITE, new BorderLayout());
        summary.setLayout(new BoxLayout(summary, BoxLayout.Y_AXIS));
        summary.setBorder(new EmptyBorder(16, 18, 18, 18));

        JLabel st = lbl("BILL SUMMARY", ui(Font.BOLD, 10), MUTED);
        st.setAlignmentX(Component.LEFT_ALIGNMENT);
        summary.add(st);
        summary.add(Box.createVerticalStrut(10));
        summary.add(row("Subtotal", subLbl));
        summary.add(row("Tax", taxLbl));
        summary.add(row("Discount", discLbl));

        // ---- total card ----
        GradientCard total = new GradientCard(new BorderLayout(0, 4));
        total.setBorder(new EmptyBorder(16, 20, 18, 20));
        total.add(lbl("TOTAL PAYABLE", ui(Font.BOLD, 10), new Color(190, 220, 230)), BorderLayout.NORTH);
        totalLbl.setFont(ui(Font.BOLD, 38));
        totalLbl.setForeground(Color.WHITE);
        total.add(totalLbl, BorderLayout.CENTER);

        // ---- buttons ----
        AppButton pay = new AppButton("Pay & Print  (F12)", Kind.PRIMARY).tall();
        pay.addActionListener(e -> pay());

        AppButton hold = new AppButton("Hold  (F6)", Kind.WARN);
        hold.addActionListener(e -> holdBill());
        resumeBtn.addActionListener(e -> resumeBill());
        Block holdRow = new Block(new GridLayout(1, 2, 10, 0));
        holdRow.add(hold);
        holdRow.add(resumeBtn);

        AppButton qty = new AppButton("Qty  (F4)", Kind.SOFT);
        qty.addActionListener(e -> changeQty());
        AppButton disc = new AppButton("Discount  (F8)", Kind.SOFT);
        disc.addActionListener(e -> billDiscount());
        AppButton remove = new AppButton("Remove  (Del)", Kind.SOFT);
        remove.addActionListener(e -> removeSelected());
        AppButton newBill = new AppButton("New Bill  (F5)", Kind.DANGER);
        newBill.addActionListener(e -> newBillConfirm());
        Block grid = new Block(new GridLayout(2, 2, 10, 10));
        grid.add(qty);
        grid.add(disc);
        grid.add(remove);
        grid.add(newBill);

        col.add(summary);
        col.add(Box.createVerticalStrut(14));
        col.add(total);
        col.add(Box.createVerticalStrut(16));
        col.add(pay);
        col.add(Box.createVerticalStrut(10));
        col.add(holdRow);
        col.add(Box.createVerticalStrut(10));
        col.add(grid);
        col.add(Box.createVerticalGlue());
        return col;
    }

    private JPanel buildBottom() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(Color.WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE),
                new EmptyBorder(9, 24, 9, 24)));
        statusLbl.setForeground(TEAL);
        statusLbl.setFont(ui(Font.BOLD, 12));
        p.add(statusLbl, BorderLayout.WEST);
        p.add(lbl("F2 Search   |   F4 Qty   |   F5 New   |   F6 Hold   |   F7 Resume   |   F8 Discount   |   F12 Pay   |   Del Remove",
                ui(Font.PLAIN, 11), new Color(148, 160, 176)), BorderLayout.EAST);
        return p;
    }

    private static JLabel value(String s, Color c) {
        JLabel l = new JLabel(s, SwingConstants.RIGHT);
        l.setFont(ui(Font.BOLD, 15));
        l.setForeground(c);
        return l;
    }

    private static JPanel row(String name, JLabel val) {
        JPanel r = new JPanel(new BorderLayout());
        r.setOpaque(false);
        r.setBorder(new EmptyBorder(6, 0, 6, 0));
        r.setMaximumSize(new Dimension(Integer.MAX_VALUE, 34));
        r.setAlignmentX(Component.LEFT_ALIGNMENT);
        r.add(lbl(name, ui(Font.PLAIN, 14), MUTED), BorderLayout.WEST);
        r.add(val, BorderLayout.EAST);
        return r;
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

    // =====================================================================
    //  ACTIONS (logic unchanged)
    // =====================================================================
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
        boolean box = false;
        if (p.hasBox()) {
            String[] opts = {
                    "Nos  -  Rs." + p.salePrice().toPlainString(),
                    "Box of " + p.pcsPerBox().stripTrailingZeros().toPlainString()
                            + "  -  Rs." + p.boxPrice().toPlainString()
            };
            int ch = JOptionPane.showOptionDialog(this, "Sell " + p.name() + " as?", "Nos / Box",
                    JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, opts, opts[0]);
            if (ch < 0) { status("Item not added"); return; }
            box = ch == 1;
        }
        BillItem existing = null;
        for (BillItem it : model.items) {
            if (it.getProduct().id().equals(p.id()) && it.isBox() == box) { existing = it; break; }
        }
        if (existing != null) existing.setQty(existing.getQty().add(qty));
        else model.items.add(new BillItem(p, qty, box));

        BigDecimal needed = BigDecimal.ZERO;   // Nos + Box lines together
        for (BillItem it : model.items) {
            if (it.getProduct().id().equals(p.id())) needed = needed.add(it.getStockQty());
        }

        if (p.stock().compareTo(needed) < 0) status("Warning: only " + p.stock().stripTrailingZeros().toPlainString() + " in stock for " + p.name());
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
        
                UserSession me = UserSession.current();
        if (me == null || !me.can(Permission.BILL_DISCOUNT)) {
            status("You do not have permission to give discount");
            return;
        }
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
        list.setFont(ui(Font.PLAIN, 16));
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
        resumeBtn.setText(n > 0 ? "Resume (F7) [" + n + "]" : "Resume  (F7)");
        
        
    }
    
    private Ledger chooseCreditCustomer() throws Exception {

    String[] actions = {
            "Select Existing Customer",
            "Create New Customer",
            "Cancel"
    };

    int action = JOptionPane.showOptionDialog(
            this,
            "Choose customer option",
            "Credit Account",
            JOptionPane.DEFAULT_OPTION,
            JOptionPane.QUESTION_MESSAGE,
            null,
            actions,
            actions[0]
    );

    if (action == 0) {
        String keyword = JOptionPane.showInputDialog(
                this,
                "Enter customer name or mobile (leave blank for all)",
                "Select Customer",
                JOptionPane.QUESTION_MESSAGE
        );

        if (keyword == null) return null;

        List<Ledger> customers =
                ledgerDao.searchByGroupCode("DEBTORS", keyword.trim());

        if (customers.isEmpty()) {
            JOptionPane.showMessageDialog(
                    this,
                    "No customer found. Please create a new customer.",
                    "Customer Not Found",
                    JOptionPane.INFORMATION_MESSAGE
            );
            return null;
        }

        JList<Ledger> customerList =
                new JList<>(customers.toArray(new Ledger[0]));

        customerList.setSelectionMode(
                ListSelectionModel.SINGLE_SELECTION
        );

        customerList.setSelectedIndex(0);
        customerList.setFont(ui(Font.PLAIN, 15));

        customerList.setCellRenderer((list, customer, index, selected, focus) -> {
            String phone = customer.getPhone() == null
                    ? ""
                    : customer.getPhone();

            JLabel label = new JLabel(
                    customer.getName() + "    |    " + phone
            );

            label.setOpaque(true);
            label.setBorder(new EmptyBorder(9, 10, 9, 10));
            label.setBackground(selected
                    ? new Color(225, 243, 241)
                    : Color.WHITE);
            label.setForeground(TEXT);

            return label;
        });

        JScrollPane scroll = new JScrollPane(customerList);
        scroll.setPreferredSize(new Dimension(430, 250));

        int result = JOptionPane.showConfirmDialog(
                this,
                scroll,
                "Select Customer",
                JOptionPane.OK_CANCEL_OPTION,
                JOptionPane.PLAIN_MESSAGE
        );

        if (result != JOptionPane.OK_OPTION) return null;

        return customerList.getSelectedValue();
    }

    if (action == 1) {
        return createCreditCustomer();
    }

    return null;
}


private Ledger createCreditCustomer() throws Exception {

    JTextField nameField = new JTextField(20);
    JTextField phoneField = new JTextField(20);
    JTextArea addressField = new JTextArea(3, 20);

    addressField.setLineWrap(true);
    addressField.setWrapStyleWord(true);

    JPanel panel = new JPanel(new GridLayout(0, 1, 5, 5));

    panel.add(new JLabel("Customer Name *"));
    panel.add(nameField);

    panel.add(new JLabel("Mobile Number"));
    panel.add(phoneField);

    panel.add(new JLabel("Address"));
    panel.add(new JScrollPane(addressField));

    int result = JOptionPane.showConfirmDialog(
            this,
            panel,
            "Create New Customer",
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE
    );

    if (result != JOptionPane.OK_OPTION) return null;

    String name = nameField.getText().trim();
    String phone = phoneField.getText().trim();
    String address = addressField.getText().trim();

    if (name.isBlank()) {
        JOptionPane.showMessageDialog(
                this,
                "Customer name is required.",
                "Validation",
                JOptionPane.WARNING_MESSAGE
        );
        return null;
    }

    String groupId = ledgerDao.findGroupIdByCode("DEBTORS");

    Ledger customer = new Ledger();

    String ledgerCode = "CUS-" +
            UUID.randomUUID().toString()
                    .substring(0, 8)
                    .toUpperCase();

    customer.setLedgerCode(ledgerCode);
    customer.setName(name);
    customer.setGroupId(groupId);
    customer.setPhone(phone);
    customer.setEmail("");
    customer.setAddress(address);
    customer.setGstin("");
    customer.setOpeningBalance(BigDecimal.ZERO);
    customer.setBalanceType("DEBIT");
    customer.setCreditLimit(BigDecimal.ZERO);
    customer.setActive(true);

    ledgerDao.insert(customer);

    // insert() generates the ID in the database.
    // Reload the customer to obtain that ID.
    List<Ledger> created =
            ledgerDao.searchByGroupCode("DEBTORS", ledgerCode);

    for (Ledger saved : created) {
        if (ledgerCode.equals(saved.getLedgerCode())) {
            return saved;
        }
    }

    throw new IllegalStateException(
            "Customer was created, but could not be reloaded."
    );
}

 private void pay() {

    if (model.items.isEmpty()) {
        status("Bill is empty");
        return;
    }

    Totals t = calc();

    String[] opts = {
            "Cash",
            "UPI",
            "Card",
            "Credit Account",
            "Cancel"
    };

    int ch = JOptionPane.showOptionDialog(
            this,
            "Total: Rs. " + t.grandTotal() +
                    "\nSelect payment mode",
            "Payment",
            JOptionPane.DEFAULT_OPTION,
            JOptionPane.QUESTION_MESSAGE,
            null,
            opts,
            opts[0]
    );

    if (ch < 0 || ch == 4) return;

    String mode = opts[ch];
    Ledger customer = null;
    BigDecimal amountPaid = t.grandTotal();

    try {

        // -------------------------------------------------
        // CASH PAYMENT
        // -------------------------------------------------
        if (ch == 0) {

            String s = JOptionPane.showInputDialog(
                    this,
                    "Cash received (Rs.)",
                    t.grandTotal().toPlainString()
            );

            if (s == null) return;

            BigDecimal received = new BigDecimal(s.trim());

            if (received.compareTo(t.grandTotal()) < 0) {
                status("Cash received is less than total");
                return;
            }

            BigDecimal change = received.subtract(t.grandTotal());

            if (change.signum() > 0) {
                JOptionPane.showMessageDialog(
                        this,
                        "Return change: Rs. " + change.toPlainString(),
                        "Change",
                        JOptionPane.INFORMATION_MESSAGE
                );
            }

            // Save only the actual bill amount, not excess cash.
            amountPaid = t.grandTotal();
        }

        // -------------------------------------------------
        // CREDIT ACCOUNT
        // -------------------------------------------------
        else if (ch == 3) {

            customer = chooseCreditCustomer();

            if (customer == null) return;

            String s = JOptionPane.showInputDialog(
                    this,
                    "Customer: " + customer.getName() +
                            "\nBill Total: Rs. " + t.grandTotal() +
                            "\n\nAmount received now (Rs.)",
                    "0"
            );

            if (s == null) return;

            amountPaid = new BigDecimal(s.trim());

            if (amountPaid.signum() < 0 ||
                    amountPaid.compareTo(t.grandTotal()) > 0) {

                JOptionPane.showMessageDialog(
                        this,
                        "Amount must be between 0 and " +
                                t.grandTotal().toPlainString(),
                        "Invalid Amount",
                        JOptionPane.WARNING_MESSAGE
                );

                return;
            }

            // Fully unpaid bill.
            if (amountPaid.signum() == 0) {

                mode = "CREDIT";

            } else {

                // Partial payment or fully paid through Credit Account flow.
                String[] paymentModes = {"Cash", "UPI", "Card"};

                int paymentChoice = JOptionPane.showOptionDialog(
                        this,
                        "Amount received: Rs. " +
                                amountPaid.toPlainString() +
                                "\nSelect received payment mode",
                        "Received Payment",
                        JOptionPane.DEFAULT_OPTION,
                        JOptionPane.QUESTION_MESSAGE,
                        null,
                        paymentModes,
                        paymentModes[0]
                );

                if (paymentChoice < 0) return;

                mode = paymentModes[paymentChoice];
            }
        }

        // -------------------------------------------------
        // SAVE BILL
        // -------------------------------------------------

        List<BillItem> snapshot = new ArrayList<>(model.items);

        UserSession user = UserSession.current();
        String cashier = user == null ? "Cashier" : user.fullName();

        SavedBill saved;

        if (customer != null) {

            saved = billDao.save(
                    snapshot,
                    t,
                    mode,
                    cashier,
                    TAX_INCLUSIVE,
                    customer.getId(),
                    amountPaid
            );

        } else {

            saved = billDao.save(
                    snapshot,
                    t,
                    mode,
                    cashier,
                    TAX_INCLUSIVE
            );
        }

        BigDecimal balanceDue =
                t.grandTotal().subtract(amountPaid);

        String receipt = ReceiptFormatter.format(
                saved,
                snapshot,
                t,
                mode,
                TAX_INCLUSIVE,
                customer,
                amountPaid,
                balanceDue
        );

                    int pr = JOptionPane.showConfirmDialog(this,
                    "Bill " + saved.billNo() + " saved.\nPrint the invoice?",
                    "Print invoice", JOptionPane.YES_NO_OPTION, JOptionPane.QUESTION_MESSAGE);
            if (pr == JOptionPane.YES_OPTION) InvoicePrinter.print(this, saved.id());

        newBill();

        if (customer != null && balanceDue.signum() > 0) {
            status(
                    "Saved " + saved.billNo() +
                            " | Customer due: Rs. " +
                            balanceDue.toPlainString()
            );
        } else {
            status("Saved " + saved.billNo());
        }

    } catch (NumberFormatException ex) {

        JOptionPane.showMessageDialog(
                this,
                "Please enter a valid amount.",
                "Invalid Amount",
                JOptionPane.WARNING_MESSAGE
        );

    } catch (Exception ex) {

        JOptionPane.showMessageDialog(
                this,
                "Could not save bill:\n" + ex.getMessage(),
                "Error",
                JOptionPane.ERROR_MESSAGE
        );
    }

    scanField.requestFocusInWindow();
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
        totalLbl.setText("₹ " + t.grandTotal().toPlainString());
        int n = model.items.size();
        countLbl.setText(n + (n == 1 ? " item" : " items"));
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
                case 1 -> it.getName();
                case 2 -> it.getQty().stripTrailingZeros().toPlainString()
                        + (it.isBox() ? " BOX" : it.getProduct().hasBox() ? " NOS" : "");
                case 3 -> it.getRate().toPlainString();
                case 4 -> it.getTaxPercent().stripTrailingZeros().toPlainString();
                default -> BillCalculator.lineTotal(it, TAX_INCLUSIVE).toPlainString();
            };
        }
    }
}