package com.pos.ui;

import com.pos.dao.AccountDao;
import com.pos.dao.AccountDao.Account;
import com.pos.dao.AccountDao.BillDue;
import com.pos.dao.AccountDao.RecentReceipt;
import com.pos.dao.AccountDao.Receipt;
import com.pos.db.Database;
import com.pos.security.Permission;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.HashSet;

/** Dashboard section + dialogs for customer credit accounts: pending balances, receive payment, statement, Excel export. */
final class AccountsSection {

    private static final Color NAVY  = new Color(15, 29, 49);
    private static final Color NAVY2 = new Color(24, 43, 68);
    private static final Color TEAL  = new Color(0, 150, 143);
    private static final Color BG    = new Color(244, 247, 251);
    private static final Color TEXT  = new Color(34, 48, 68);
    private static final Color MUTED = new Color(113, 129, 149);
    private static final Color LINE  = new Color(229, 235, 242);
    private static final Color RED   = new Color(200, 60, 60);
    private static final Color GREEN = new Color(45, 135, 105);
    private static final Color AMBER = new Color(220, 147, 45);

    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a");
    private static final String[] MODES = {"Cash", "UPI", "Card"};
    
    

    private AccountsSection() {}

    // =====================================================================
    //  HELPERS
    // =====================================================================

    private static Font ui(int style, int size) { return new Font("Segoe UI", style, size); }

    private static JLabel lbl(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        return l;
    }

    private static String money(BigDecimal v) {
        NumberFormat f = NumberFormat.getNumberInstance(new Locale("en", "IN"));
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return "₹ " + f.format(v == null ? BigDecimal.ZERO : v);
    }

    private static String when(long ms) {
        return ms <= 0 ? "-" : Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DT);
    }

    private static String nz(String s) { return s == null || s.isBlank() ? "-" : s.trim(); }

    private static BigDecimal num(String s) {
        try { return s == null || s.isBlank() ? BigDecimal.ZERO : new BigDecimal(s.trim()); }
        catch (NumberFormatException e) { return BigDecimal.ZERO; }
    }

    /** Everything the customer has paid (at billing + later payments + advance). */
    private static BigDecimal paid(Account a) {
        return a.billed().subtract(a.billBalance()).add(a.openingPaid()).add(a.advance());
    }

    private static BigDecimal pending(Account a) { return a.due().max(BigDecimal.ZERO); }

    private static BigDecimal billedTotal(Account a) { return a.billed().add(a.opening().max(BigDecimal.ZERO)); }

    private static Window owner(Component c) {
        if (c instanceof Window w) return w;
        return c == null ? null : SwingUtilities.getWindowAncestor(c);
    }

    private static void error(Component parent, Exception ex) {
        ex.printStackTrace();
        JOptionPane.showMessageDialog(parent, ex.getMessage(), "Prixo Billing", JOptionPane.ERROR_MESSAGE);
    }

    // =====================================================================
    //  SMALL COMPONENTS
    // =====================================================================

    private static class Card extends JPanel {
        private final int radius;
        private final Color fill;
        private boolean hover;
        private Color hoverBorder;

        Card(int radius, Color fill, LayoutManager lm) {
            super(lm);
            this.radius = radius;
            this.fill = fill;
            setOpaque(false);
        }

        void clickable(Color accent, Runnable action) {
            hoverBorder = accent;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseReleased(MouseEvent e) { if (contains(e.getPoint())) action.run(); }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth() - 3, h = getHeight() - 4;
            g2.setColor(new Color(15, 29, 49, hover ? 22 : 10));
            g2.fillRoundRect(1, 3, w, h, radius, radius);
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, w, h, radius, radius);
            g2.setColor(hover && hoverBorder != null ? hoverBorder : new Color(224, 231, 239));
            g2.drawRoundRect(0, 0, w, h, radius, radius);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static class Pill extends JButton {
        private final Color bg, hoverBg;
        private boolean hover;

        Pill(String text, Color bg, Color fg, Color hoverBg) {
            super(text);
            this.bg = bg;
            this.hoverBg = hoverBg;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setFocusable(false);
            setOpaque(false);
            setForeground(fg);
            setFont(ui(Font.BOLD, 12));
            setBorder(new EmptyBorder(9, 18, 9, 18));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        static Pill primary(String t) { return new Pill(t, TEAL, Color.WHITE, new Color(0, 128, 122)); }
        static Pill soft(String t) { return new Pill(t, new Color(240, 244, 249), TEXT, new Color(225, 243, 241)); }
        static Pill link(String t) {
            Pill p = new Pill(t, new Color(0, 150, 143, 20), TEAL, new Color(0, 150, 143, 45));
            p.setFont(ui(Font.BOLD, 11));
            p.setBorder(new EmptyBorder(7, 14, 7, 14));
            return p;
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(hover ? hoverBg : bg);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static class Field extends JTextField {
        private final String hint;
        private boolean focused;

        Field(String hint) {
            this.hint = hint;
            setOpaque(false);
            setBorder(new EmptyBorder(8, 12, 8, 12));
            setFont(ui(Font.PLAIN, 14));
            setForeground(TEXT);
            setCaretColor(TEAL);
            setPreferredSize(new Dimension(100, 40));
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

    private static JPanel header(String kicker, String title, String sub) {
        JPanel head = new JPanel();
        head.setBackground(NAVY);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.setBorder(new EmptyBorder(16, 24, 16, 24));
        head.add(lbl(kicker, ui(Font.BOLD, 10), new Color(119, 200, 190)));
        head.add(Box.createVerticalStrut(3));
        head.add(lbl(title, ui(Font.BOLD, 22), Color.WHITE));
        head.add(Box.createVerticalStrut(2));
        head.add(lbl(sub, ui(Font.PLAIN, 12), new Color(190, 210, 228)));
        return head;
    }

    // ---------- tables ----------

    private static DefaultTableModel model(String[] heads, Class<?>[] types) {
        return new DefaultTableModel(heads, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
            @Override public Class<?> getColumnClass(int c) { return types[c]; }
        };
    }

    private static JTable table(DefaultTableModel m, int[] rightCols, int paidCol, int pendingCol, String emptyText) {
        JTable t = new JTable(m) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (getRowCount() == 0) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setColor(new Color(160, 172, 188));
                    g2.setFont(ui(Font.BOLD, 15));
                    g2.drawString(emptyText, (getWidth() - g2.getFontMetrics().stringWidth(emptyText)) / 2,
                            Math.max(30, getHeight() / 2));
                    g2.dispose();
                }
            }
        };
        t.setRowHeight(40);
        t.setShowGrid(false);
        t.setIntercellSpacing(new Dimension(0, 0));
        t.setFillsViewportHeight(true);
        t.setFocusable(false);
        t.setBackground(Color.WHITE);
        t.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        t.setAutoCreateRowSorter(true);
        t.setDefaultRenderer(Object.class, new Cell(rightCols, paidCol, pendingCol));
        t.setDefaultRenderer(BigDecimal.class, new Cell(rightCols, paidCol, pendingCol));
        t.setDefaultRenderer(Long.class, new Cell(rightCols, paidCol, pendingCol));
        t.setDefaultRenderer(Integer.class, new Cell(rightCols, paidCol, pendingCol));

        JTableHeader th = t.getTableHeader();
        th.setReorderingAllowed(false);
        th.setPreferredSize(new Dimension(0, 36));
        th.setDefaultRenderer(new Head(rightCols));
        return t;
    }

    private static JScrollPane scroll(JTable t) {
        JScrollPane sp = new JScrollPane(t);
        sp.setBorder(BorderFactory.createLineBorder(LINE));
        sp.getViewport().setBackground(Color.WHITE);
        sp.getVerticalScrollBar().setUnitIncrement(24);
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(9, 0));
        return sp;
    }

  private static boolean inCols(int[] arr, int v) {
    for (int x : arr) if (x == v) return true;
    return false;
}
    private static class Head extends DefaultTableCellRenderer {
        private final int[] right;
        Head(int[] right) { this.right = right; }

        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, v == null ? "" : v.toString().toUpperCase(), false, false, row, col);
            setHorizontalAlignment(inCols(right, col) ? SwingConstants.RIGHT : SwingConstants.LEFT);
            setBackground(new Color(247, 249, 252));
            setForeground(MUTED);
            setFont(ui(Font.BOLD, 10));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, LINE), new EmptyBorder(0, 12, 0, 12)));
            return this;
        }
    }

    private static class Cell extends DefaultTableCellRenderer {
        private final int[] right;
        private final int paidCol, pendingCol;

        Cell(int[] right, int paidCol, int pendingCol) {
            this.right = right;
            this.paidCol = paidCol;
            this.pendingCol = pendingCol;
        }

        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            String text = v instanceof BigDecimal b ? money(b)
                    : v instanceof Long l ? when(l)
                    : v == null ? "" : v.toString();
            super.getTableCellRendererComponent(t, text, false, false, row, col);

         setHorizontalAlignment(inCols(right, col) ? SwingConstants.RIGHT : SwingConstants.LEFT);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(238, 242, 247)),
                    new EmptyBorder(0, 12, 0, 12)));
            setBackground(sel ? new Color(225, 243, 241)
                    : row % 2 == 0 ? Color.WHITE : new Color(250, 251, 253));
            setForeground(TEXT);
            setFont(ui(Font.PLAIN, 13));

            if (col == paidCol) {
                setForeground(GREEN);
                setFont(ui(Font.BOLD, 13));
            } else if (col == pendingCol) {
                boolean due = v instanceof BigDecimal b && b.signum() > 0;
                setForeground(due ? RED : MUTED);
                setFont(ui(Font.BOLD, 13));
            } else if (col == 0) {
                setFont(ui(Font.BOLD, 13));
            }
            switch (text) {
                case "PAID" -> { setForeground(GREEN); setFont(ui(Font.BOLD, 12)); }
                case "UNPAID" -> { setForeground(RED); setFont(ui(Font.BOLD, 12)); }
                case "PARTIAL" -> { setForeground(new Color(190, 110, 15)); setFont(ui(Font.BOLD, 12)); }
                default -> { }
            }
            return this;
        }
    }

    // =====================================================================
    //  DASHBOARD SECTION
    // =====================================================================

    /** The "Customer accounts" block shown on the dashboard. */
    static JComponent build(Component parent, Runnable onChanged) {
        JPanel wrap = new JPanel(new BorderLayout(0, 14)) {
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        wrap.setOpaque(false);
        wrap.setAlignmentX(Component.LEFT_ALIGNMENT);

        try {
            AccountDao dao = new AccountDao();
            AccountDao.Stats st = dao.stats();
            List<Account> top = dao.topDue(8);

            JPanel stats = new JPanel(new GridLayout(1, 3, 16, 0));
            stats.setOpaque(false);
            stats.add(stat("TOTAL RECEIVABLE", money(st.receivable()),
                    "Pending from " + st.dueCustomers() + " customer(s)", RED, "₹",
                    () -> showAll(parent, onChanged, true)));
            stats.add(stat("COLLECTED TODAY", money(st.collectedToday()),
                    st.receiptsToday() + " payment(s) received today", GREEN, "+",
                    () -> showReceipts(parent)));
            stats.add(stat("CUSTOMERS WITH DUES", String.valueOf(st.dueCustomers()),
                    "Click to see every customer's balance", AMBER, "!",
                    () -> showAll(parent, onChanged, true)));
            wrap.add(stats, BorderLayout.NORTH);
            wrap.add(topDueCard(parent, dao, top, onChanged), BorderLayout.CENTER);
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            Card c = new Card(16, Color.WHITE, new BorderLayout());
            c.setBorder(new EmptyBorder(18, 20, 18, 20));
            c.add(lbl("Customer accounts could not be loaded: " + ex.getMessage(), ui(Font.BOLD, 12), RED));
            wrap.add(c, BorderLayout.CENTER);
        }
        return wrap;
    }

    private static JComponent stat(String title, String value, String note, Color accent, String symbol,
                                   Runnable onClick) {
        Card card = new Card(16, Color.WHITE, new BorderLayout(14, 0));
        card.setBorder(new EmptyBorder(16, 18, 18, 18));

        JLabel glyph = new JLabel(symbol, SwingConstants.CENTER);
        glyph.setFont(ui(Font.BOLD, 18));
        glyph.setForeground(accent);
        JPanel icon = new JPanel(new BorderLayout()) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 28));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 12, 12);
                g2.dispose();
            }
        };
        icon.setOpaque(false);
        icon.setPreferredSize(new Dimension(44, 44));
        icon.add(glyph);
        JPanel iconWrap = new JPanel(new GridBagLayout());
        iconWrap.setOpaque(false);
        iconWrap.add(icon);

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(lbl(title, ui(Font.BOLD, 10), MUTED));
        texts.add(Box.createVerticalStrut(7));
        texts.add(lbl(value, ui(Font.BOLD, 24), TEXT));
        texts.add(Box.createVerticalStrut(4));
        texts.add(lbl(note, ui(Font.PLAIN, 11), new Color(148, 160, 176)));

        card.add(iconWrap, BorderLayout.WEST);
        card.add(texts, BorderLayout.CENTER);
        card.clickable(accent, onClick);
        return card;
    }

    private static JComponent topDueCard(Component parent, AccountDao dao, List<Account> top, Runnable onChanged) {
        Card card = new Card(16, Color.WHITE, new BorderLayout(0, 12));
        card.setBorder(new EmptyBorder(14, 18, 18, 18));

        JPanel titles = new JPanel();
        titles.setOpaque(false);
        titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        titles.add(lbl("CUSTOMERS WITH PENDING BALANCE", ui(Font.BOLD, 10), MUTED));
        titles.add(Box.createVerticalStrut(3));
        titles.add(lbl("Highest pending first  |  double-click a row to receive payment",
                ui(Font.PLAIN, 11), new Color(148, 160, 176)));

        Pill all = Pill.link("View all accounts");
        all.addActionListener(e -> showAll(parent, onChanged, false));
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(titles, BorderLayout.WEST);
        head.add(all, BorderLayout.EAST);
        card.add(head, BorderLayout.NORTH);

        if (top.isEmpty()) {
            JLabel ok = lbl("●  No pending balances. All customers are clear.", ui(Font.BOLD, 13), GREEN);
            ok.setBorder(new EmptyBorder(14, 6, 14, 6));
            card.add(ok, BorderLayout.CENTER);
            return card;
        }

        DefaultTableModel m = model(new String[]{"CUSTOMER", "MOBILE", "PAID", "PENDING", "LAST PAYMENT"},
                new Class<?>[]{String.class, String.class, BigDecimal.class, BigDecimal.class, Long.class});
        for (Account a : top) {
            m.addRow(new Object[]{a.ledger().getName(), nz(a.ledger().getPhone()),
                    paid(a), pending(a), a.lastReceiptAt()});
        }
        JTable t = table(m, new int[]{2, 3, 4}, 2, 3, "No customers");
        t.setPreferredScrollableViewportSize(new Dimension(100, 40 * Math.min(top.size(), 8) + 2));
        JScrollPane sp = scroll(t);
        sp.setPreferredSize(new Dimension(100, 40 * top.size() + 38));
        card.add(sp, BorderLayout.CENTER);

        Pill receive = Pill.primary("Receive Payment");
        Pill statement = Pill.soft("Statement");

        java.util.function.Supplier<Account> selected = () -> {
            int r = t.getSelectedRow();
            if (r < 0) {
                JOptionPane.showMessageDialog(parent, "Select a customer first.");
                return null;
            }
            return top.get(t.convertRowIndexToModel(r));
        };
        Runnable doReceive = () -> {
            Account a = selected.get();
            if (a != null && receive(parent, dao, a)) onChanged.run();
        };
        receive.addActionListener(e -> doReceive.run());
        statement.addActionListener(e -> {
            Account a = selected.get();
            if (a != null) {
                statement(parent, dao, a.ledger().getId(), onChanged);
                onChanged.run();
            }
        });
        t.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && t.getSelectedRow() >= 0) doReceive.run();
            }
        });

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btns.setOpaque(false);
        btns.add(statement);
        btns.add(receive);
        card.add(btns, BorderLayout.SOUTH);
        return card;
    }

    // =====================================================================
    //  ALL ACCOUNTS WINDOW
    // =====================================================================

    static void showAll(Component parent, Runnable onChanged, boolean onlyDue) {
        AccountDao dao;
        try {
            dao = new AccountDao();
        } catch (RuntimeException ex) {
            error(parent, ex);
            return;
        }

        JDialog d = new JDialog(owner(parent), "Customer Accounts", Dialog.ModalityType.APPLICATION_MODAL);
        d.getContentPane().setBackground(BG);
        d.setLayout(new BorderLayout());
        d.add(header("PRIXO BILLING  /  ACCOUNTS", "Customer Accounts",
                "Billed, paid and pending balance of every customer"), BorderLayout.NORTH);

        Field search = new Field("Search name, mobile or GSTIN...");
        search.setPreferredSize(new Dimension(320, 40));
        JCheckBox only = new JCheckBox("Only customers with pending balance", onlyDue);
        only.setOpaque(false);
        only.setFont(ui(Font.BOLD, 12));
        only.setForeground(TEXT);
        only.setFocusable(false);
        JLabel summary = lbl(" ", ui(Font.BOLD, 13), TEAL);

        String[] heads = {"CUSTOMER", "MOBILE", "BILLED", "PAID", "PENDING", "LAST PAYMENT", "PAYMENTS"};
        DefaultTableModel m = model(heads, new Class<?>[]{String.class, String.class, BigDecimal.class,
                BigDecimal.class, BigDecimal.class, Long.class, Integer.class});
        JTable t = table(m, new int[]{2, 3, 4, 5, 6}, 3, 4, "No customers found");

        List<Account> shown = new ArrayList<>();
        boolean[] changed = {false};

        Runnable reload = () -> {
            shown.clear();
            m.setRowCount(0);
            List<Account> list;
            try {
                list = dao.accounts(search.getText(), only.isSelected());
            } catch (RuntimeException ex) {
                error(d, ex);
                return;
            }
            BigDecimal totalPending = BigDecimal.ZERO;
            for (Account a : list) {
                shown.add(a);
                m.addRow(new Object[]{a.ledger().getName(), nz(a.ledger().getPhone()), billedTotal(a),
                        paid(a), pending(a), a.lastReceiptAt(), a.receiptCount()});
                totalPending = totalPending.add(pending(a));
            }
            summary.setText(list.size() + (list.size() == 1 ? " customer" : " customers")
                    + "     |     Total pending: " + money(totalPending));
        };

        search.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { reload.run(); }
            @Override public void removeUpdate(DocumentEvent e) { reload.run(); }
            @Override public void changedUpdate(DocumentEvent e) { reload.run(); }
        });
        only.addActionListener(e -> reload.run());

        JPanel tools = new JPanel(new BorderLayout(14, 0));
        tools.setOpaque(false);
        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 14, 0));
        left.setOpaque(false);
        left.add(search);
        left.add(only);
        tools.add(left, BorderLayout.WEST);

        Card card = new Card(16, Color.WHITE, new BorderLayout(0, 12));
        card.setBorder(new EmptyBorder(14, 18, 18, 18));
        JPanel top = new JPanel(new BorderLayout(0, 10));
        top.setOpaque(false);
        top.add(tools, BorderLayout.NORTH);
        top.add(summary, BorderLayout.SOUTH);
        card.add(top, BorderLayout.NORTH);
        card.add(scroll(t), BorderLayout.CENTER);

        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(16, 22, 8, 22));
        body.add(card, BorderLayout.CENTER);

        java.util.function.Supplier<Account> selected = () -> {
            int r = t.getSelectedRow();
            if (r < 0) {
                JOptionPane.showMessageDialog(d, "Select a customer first.");
                return null;
            }
            return shown.get(t.convertRowIndexToModel(r));
        };
        Runnable doReceive = () -> {
            Account a = selected.get();
            if (a != null && receive(d, dao, a)) {
                changed[0] = true;
                reload.run();
            }
        };

        Pill receive = Pill.primary("Receive Payment");
        Pill statement = Pill.soft("Statement");
        Pill export = Pill.soft("Export to Excel");
        Pill close = Pill.soft("Close");
        receive.addActionListener(e -> doReceive.run());
        statement.addActionListener(e -> {
            Account a = selected.get();
            if (a != null) {
                statement(d, dao, a.ledger().getId(), () -> changed[0] = true);
                changed[0] = true;
                reload.run();
            }
        });
        export.addActionListener(e -> {
            if (shown.isEmpty()) {
                JOptionPane.showMessageDialog(d, "Nothing to export.");
                return;
            }
            List<Object[]> rows = new ArrayList<>();
            BigDecimal b = BigDecimal.ZERO, p = BigDecimal.ZERO, pe = BigDecimal.ZERO;
            for (Account a : shown) {
                rows.add(new Object[]{a.ledger().getName(), nz(a.ledger().getPhone()), billedTotal(a),
                        paid(a), pending(a), when(a.lastReceiptAt()), a.receiptCount()});
                b = b.add(billedTotal(a));
                p = p.add(paid(a));
                pe = pe.add(pending(a));
            }
            export(d, "Customer Accounts", "Billed, paid and pending balance as on " + LocalDate.now(),
                    new String[]{"Customer", "Mobile", "Billed", "Paid", "Pending", "Last Payment", "Payments"},
                    rows, new Object[]{"TOTAL (" + rows.size() + ")", "", b, p, pe, "", ""});
        });
        close.addActionListener(e -> d.dispose());
        t.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && t.getSelectedRow() >= 0) doReceive.run();
            }
        });

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btns.setOpaque(false);
        btns.add(close);
        btns.add(export);
        btns.add(statement);
        btns.add(receive);

        JPanel foot = new JPanel(new BorderLayout());
        foot.setBackground(Color.WHITE);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(10, 24, 10, 24)));
        foot.add(lbl("Double-click a customer to receive payment   |   Click a column to sort",
                ui(Font.PLAIN, 11), new Color(130, 142, 158)), BorderLayout.WEST);
        foot.add(btns, BorderLayout.EAST);

        d.add(body, BorderLayout.CENTER);
        d.add(foot, BorderLayout.SOUTH);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) {
                if (changed[0]) onChanged.run();
            }
        });

        reload.run();
        d.setSize(1120, 700);
        d.setMinimumSize(new Dimension(860, 520));
        d.setLocationRelativeTo(parent);
        d.setVisible(true);
    }

    // =====================================================================
    //  RECENT PAYMENTS
    // =====================================================================

    static void showReceipts(Component parent) {
        List<RecentReceipt> list;
        try {
            list = new AccountDao().recentReceipts(300);
        } catch (RuntimeException ex) {
            error(parent, ex);
            return;
        }

        JDialog d = new JDialog(owner(parent), "Payments Received", Dialog.ModalityType.APPLICATION_MODAL);
        d.getContentPane().setBackground(BG);
        d.setLayout(new BorderLayout());
        d.add(header("PRIXO BILLING  /  ACCOUNTS", "Payments Received",
                "Latest customer payments (newest first)"), BorderLayout.NORTH);

        DefaultTableModel m = model(new String[]{"RECEIPT NO", "CUSTOMER", "AMOUNT", "MODE", "DATE & TIME"},
                new Class<?>[]{String.class, String.class, BigDecimal.class, String.class, Long.class});
        List<Object[]> rows = new ArrayList<>();
        BigDecimal total = BigDecimal.ZERO;
        for (RecentReceipt r : list) {
            m.addRow(new Object[]{r.receiptNo(), r.customerName(), r.amount(), r.mode(), r.createdAt()});
            rows.add(new Object[]{r.receiptNo(), r.customerName(), r.amount(), r.mode(), when(r.createdAt())});
            total = total.add(r.amount());
        }
        JTable t = table(m, new int[]{2}, 2, -1, "No payments received yet");

        Card card = new Card(16, Color.WHITE, new BorderLayout(0, 12));
        card.setBorder(new EmptyBorder(14, 18, 18, 18));
        card.add(lbl(list.size() + " payments     |     Total received: " + money(total),
                ui(Font.BOLD, 13), TEAL), BorderLayout.NORTH);
        card.add(scroll(t), BorderLayout.CENTER);

        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(16, 22, 8, 22));
        body.add(card, BorderLayout.CENTER);

        Pill export = Pill.primary("Export to Excel");
        Pill close = Pill.soft("Close");
        BigDecimal grand = total;
        export.addActionListener(e -> {
            if (rows.isEmpty()) {
                JOptionPane.showMessageDialog(d, "Nothing to export.");
                return;
            }
            export(d, "Payments Received", "Customer payments as on " + LocalDate.now(),
                    new String[]{"Receipt No", "Customer", "Amount", "Mode", "Date & Time"},
                    rows, new Object[]{"TOTAL (" + rows.size() + ")", "", grand, "", ""});
        });
        close.addActionListener(e -> d.dispose());

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btns.setOpaque(false);
        btns.add(close);
        btns.add(export);
        JPanel foot = new JPanel(new BorderLayout());
        foot.setBackground(Color.WHITE);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(10, 24, 10, 24)));
        foot.add(btns, BorderLayout.EAST);

        d.add(body, BorderLayout.CENTER);
        d.add(foot, BorderLayout.SOUTH);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setSize(900, 600);
        d.setLocationRelativeTo(parent);
        d.setVisible(true);
    }

    // =====================================================================
    //  RECEIVE PAYMENT
    // =====================================================================

    /** Returns true when a payment was saved. */
    static boolean receive(Component parent, AccountDao dao, Account acc) {
        
                UserSession s = UserSession.current();
        if (s == null || !s.can(Permission.ACCOUNTS_RECEIVE)) {
            JOptionPane.showMessageDialog(parent, "You do not have permission to receive customer payments.",
                    "Access denied", JOptionPane.WARNING_MESSAGE);
            return false;
        }
        
        boolean[] saved = {false};
        BigDecimal pend = pending(acc);

        JDialog d = new JDialog(owner(parent), "Receive Payment", Dialog.ModalityType.APPLICATION_MODAL);
        d.getContentPane().setBackground(Color.WHITE);
        d.setLayout(new BorderLayout());
        d.add(header("RECEIVE PAYMENT", acc.ledger().getName(), "Mobile: " + nz(acc.ledger().getPhone())),
                BorderLayout.NORTH);

        Field amount = new Field("0.00");
        if (pend.signum() > 0) amount.setText(pend.toPlainString());
        Field note = new Field("Optional note");
        JComboBox<String> mode = new JComboBox<>(MODES);
        mode.setFont(ui(Font.PLAIN, 14));
        mode.setBackground(Color.WHITE);
        mode.setFocusable(false);
        mode.setPreferredSize(new Dimension(100, 40));
        JLabel err = lbl(" ", ui(Font.BOLD, 12), RED);

        JPanel form = new JPanel();
        form.setOpaque(false);
        form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(new EmptyBorder(18, 24, 8, 24));

        JPanel info = new JPanel(new GridLayout(1, 2, 12, 0));
        info.setOpaque(false);
        info.add(infoBox("PENDING BALANCE", money(pend), pend.signum() > 0 ? RED : GREEN));
        info.add(infoBox("PAID SO FAR", money(paid(acc)), GREEN));
        info.setAlignmentX(Component.LEFT_ALIGNMENT);
        form.add(info);
        form.add(Box.createVerticalStrut(16));
        addField(form, "Amount received (₹)", amount);
        addField(form, "Payment mode", mode);
        addField(form, "Note", note);
        err.setAlignmentX(Component.LEFT_ALIGNMENT);
        form.add(err);

        Pill cancel = Pill.soft("Cancel");
        Pill save = Pill.primary("Save Payment");
        cancel.addActionListener(e -> d.dispose());
        Runnable doSave = () -> {
            BigDecimal amt;
            try {
                amt = new BigDecimal(amount.getText().trim());
            } catch (NumberFormatException ex) {
                err.setText("Enter a valid amount.");
                return;
            }
            if (amt.signum() <= 0) {
                err.setText("Amount must be more than 0.");
                return;
            }
            if (amt.compareTo(pend) > 0) {
                int ok = JOptionPane.showConfirmDialog(d,
                        "This is more than the pending " + money(pend) + ".\nThe extra "
                                + money(amt.subtract(pend)) + " will be kept as advance for this customer.\n\nContinue?",
                        "Amount is more than pending", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
                if (ok != JOptionPane.YES_OPTION) return;
            }
            try {
                Receipt r = dao.receive(acc.ledger().getId(), amt, (String) mode.getSelectedItem(), note.getText());
                Account after = dao.account(acc.ledger().getId());
                saved[0] = true;
                d.dispose();
                JOptionPane.showMessageDialog(parent,
                        "Payment saved\n\nReceipt: " + r.receiptNo()
                                + "\nReceived: " + money(r.amount()) + "  (" + r.mode() + ")"
                                + "\nPending now: " + money(pending(after)),
                        "Payment received", JOptionPane.INFORMATION_MESSAGE);
            } catch (RuntimeException ex) {
                ex.printStackTrace();
                err.setText(ex.getMessage());
            }
        };
        save.addActionListener(e -> doSave.run());
        amount.addActionListener(e -> doSave.run());

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btns.setOpaque(false);
        btns.setBorder(new EmptyBorder(8, 24, 18, 24));
        btns.add(cancel);
        btns.add(save);

        d.add(form, BorderLayout.CENTER);
        d.add(btns, BorderLayout.SOUTH);
        d.getRootPane().setDefaultButton(null);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setSize(460, 560);
        d.setResizable(false);
        d.setLocationRelativeTo(parent);
        SwingUtilities.invokeLater(() -> { amount.requestFocusInWindow(); amount.selectAll(); });
        d.setVisible(true);
        return saved[0];
    }

    private static void addField(JPanel form, String label, JComponent field) {
        JLabel l = lbl(label, ui(Font.BOLD, 12), TEXT);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        form.add(l);
        form.add(Box.createVerticalStrut(6));
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        form.add(field);
        form.add(Box.createVerticalStrut(14));
    }

    private static JComponent infoBox(String title, String value, Color valueColor) {
        Card c = new Card(12, new Color(247, 249, 252), new BorderLayout(0, 4));
        c.setBorder(new EmptyBorder(10, 14, 12, 14));
        c.add(lbl(title, ui(Font.BOLD, 9), MUTED), BorderLayout.NORTH);
        c.add(lbl(value, ui(Font.BOLD, 17), valueColor), BorderLayout.CENTER);
        return c;
    }

    // =====================================================================
    //  STATEMENT
    // =====================================================================

    static void statement(Component parent, AccountDao dao, String customerId, Runnable onChanged) {
        Account acc;
        List<BillDue> bills;
        List<Receipt> receipts;
        try {
            acc = dao.account(customerId);
            bills = dao.bills(customerId);
            receipts = dao.receipts(customerId);
        } catch (RuntimeException ex) {
            error(parent, ex);
            return;
        }
        final Account account = acc;
        final List<BillDue> billList = bills;
        final List<Receipt> receiptList = receipts;

        JDialog d = new JDialog(owner(parent), "Customer Statement", Dialog.ModalityType.APPLICATION_MODAL);
        d.getContentPane().setBackground(BG);
        d.setLayout(new BorderLayout());

        String sub = "Mobile: " + nz(account.ledger().getPhone()) + "     |     Credit limit: "
                + money(account.ledger().getCreditLimit());
        d.add(header("CUSTOMER STATEMENT", account.ledger().getName(), sub), BorderLayout.NORTH);

        // summary strip
        JPanel strip = new JPanel(new GridLayout(1, 4, 12, 0));
        strip.setOpaque(false);
        strip.add(infoBox("OPENING BALANCE", money(account.opening()), TEXT));
        strip.add(infoBox("BILLED", money(account.billed()), TEXT));
        strip.add(infoBox("PAID", money(paid(account)), GREEN));
        strip.add(infoBox(account.due().signum() < 0 ? "ADVANCE" : "PENDING",
                money(account.due().abs()), account.due().signum() > 0 ? RED : GREEN));

        // bills table
        DefaultTableModel bm = model(new String[]{"INVOICE", "DATE & TIME", "TOTAL", "PAID", "BALANCE", "STATUS"},
                new Class<?>[]{String.class, Long.class, BigDecimal.class, BigDecimal.class, BigDecimal.class, String.class});
        for (BillDue b : billList) {
            String status = b.balance().signum() == 0 ? "PAID" : b.paid().signum() > 0 ? "PARTIAL" : "UNPAID";
            bm.addRow(new Object[]{b.billNo(), b.createdAt(), b.total(), b.paid(), b.balance(), status});
        }
        JTable bt = table(bm, new int[]{2, 3, 4}, 3, 4, "No credit bills for this customer");

        // payments table
        DefaultTableModel rm = model(new String[]{"RECEIPT NO", "DATE & TIME", "AMOUNT", "MODE", "NOTE"},
                new Class<?>[]{String.class, Long.class, BigDecimal.class, String.class, String.class});
        for (Receipt r : receiptList) {
            rm.addRow(new Object[]{r.receiptNo(), r.createdAt(), r.amount(), r.mode(), nz(r.note())});
        }
        JTable rt = table(rm, new int[]{2}, 2, -1, "No payments received yet");

        JPanel tables = new JPanel(new GridLayout(2, 1, 0, 12));
        tables.setOpaque(false);
        tables.add(tableCard("BILLS  (" + billList.size() + ")", bt));
        tables.add(tableCard("PAYMENTS RECEIVED  (" + receiptList.size() + ")", rt));

        JPanel body = new JPanel(new BorderLayout(0, 12));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(16, 22, 8, 22));
        body.add(strip, BorderLayout.NORTH);
        body.add(tables, BorderLayout.CENTER);

        Pill receive = Pill.primary("Receive Payment");
        Pill export = Pill.soft("Export to Excel");
        Pill close = Pill.soft("Close");
        close.addActionListener(e -> d.dispose());
        export.addActionListener(e -> exportStatement(d, account, billList, receiptList));
        receive.addActionListener(e -> {
            if (receive(d, dao, account)) {
                onChanged.run();
                d.dispose();
                SwingUtilities.invokeLater(() -> statement(parent, dao, customerId, onChanged));
            }
        });

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btns.setOpaque(false);
        btns.add(close);
        btns.add(export);
        btns.add(receive);
        JPanel foot = new JPanel(new BorderLayout());
        foot.setBackground(Color.WHITE);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(10, 24, 10, 24)));
        foot.add(btns, BorderLayout.EAST);

        d.add(body, BorderLayout.CENTER);
        d.add(foot, BorderLayout.SOUTH);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setSize(1020, 760);
        d.setMinimumSize(new Dimension(820, 560));
        d.setLocationRelativeTo(parent);
        d.setVisible(true);
    }

    private static JComponent tableCard(String title, JTable t) {
        Card c = new Card(16, Color.WHITE, new BorderLayout(0, 8));
        c.setBorder(new EmptyBorder(12, 16, 14, 16));
        c.add(lbl(title, ui(Font.BOLD, 10), MUTED), BorderLayout.NORTH);
        c.add(scroll(t), BorderLayout.CENTER);
        return c;
    }

    /** Customer ledger: opening, bills, payments in date order with a running balance. */
    private static void exportStatement(Component parent, Account acc, List<BillDue> bills, List<Receipt> receipts) {
        Map<String, BigDecimal> allocated = billAllocations(acc.ledger().getId());

        List<Object[]> entries = new ArrayList<>();   // {time, type, ref, detail, billed, paid}
        BigDecimal opening = acc.opening();
        if (opening.signum() > 0) {
            entries.add(new Object[]{0L, "OPENING", "-", "Opening balance (DEBIT)", opening, null});
        } else if (opening.signum() < 0) {
            entries.add(new Object[]{0L, "OPENING", "-", "Opening balance (CREDIT)", null, opening.negate()});
        }
        for (BillDue b : bills) {
            BigDecimal later = allocated.getOrDefault(b.billId(), BigDecimal.ZERO);
            BigDecimal atBilling = b.paid().subtract(later).max(BigDecimal.ZERO);
            entries.add(new Object[]{b.createdAt(), "BILL", b.billNo(), "Paid / adjusted at billing",
                    b.total(), atBilling.signum() == 0 ? null : atBilling});
        }
        for (Receipt r : receipts) {
            String detail = r.mode() + (r.note() == null || r.note().isBlank() ? "" : " - " + r.note().trim());
            entries.add(new Object[]{r.createdAt(), "PAYMENT", r.receiptNo(), detail, null, r.amount()});
        }
        entries.sort((a, b) -> Long.compare((Long) a[0], (Long) b[0]));

        List<Object[]> rows = new ArrayList<>();
        BigDecimal balance = BigDecimal.ZERO, billedSum = BigDecimal.ZERO, paidSum = BigDecimal.ZERO;
        for (Object[] e : entries) {
            BigDecimal billed = (BigDecimal) e[4], paidAmt = (BigDecimal) e[5];
            if (billed != null) { balance = balance.add(billed); billedSum = billedSum.add(billed); }
            if (paidAmt != null) { balance = balance.subtract(paidAmt); paidSum = paidSum.add(paidAmt); }
            long time = (Long) e[0];
            rows.add(new Object[]{time <= 0 ? "-" : when(time), e[1], e[2], e[3], billed, paidAmt, balance});
        }
        if (rows.isEmpty()) {
            JOptionPane.showMessageDialog(parent, "No transactions to export for this customer.");
            return;
        }
        export(parent, "Statement " + acc.ledger().getName(),
                acc.ledger().getName() + "     |     Mobile: " + nz(acc.ledger().getPhone())
                        + "     |     Pending: " + money(pending(acc)),
                new String[]{"Date", "Type", "Reference", "Details", "Billed", "Paid / Credit", "Balance"},
                rows, new Object[]{"CLOSING", "", "", "", billedSum, paidSum, balance});
    }

    private static Map<String, BigDecimal> billAllocations(String customerId) {
        Map<String, BigDecimal> map = new HashMap<>();
        String sql = "SELECT a.bill_id, a.amount FROM acct_receipt_allocation a "
                + "JOIN acct_customer_receipt r ON r.id = a.receipt_id "
                + "WHERE r.customer_id = ? AND a.target_type = 'BILL'";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, customerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) map.merge(rs.getString(1), num(rs.getString(2)), BigDecimal::add);
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not read payment allocations", e);
        }
        return map;
    }

    // =====================================================================
    //  EXCEL
    // =====================================================================

    private static void export(Component parent, String title, String subtitle, String[] heads,
                               List<Object[]> rows, Object[] totals) {
        
                UserSession s = UserSession.current();
        if (s == null || !s.can(Permission.EXPORT_EXCEL)) {
            JOptionPane.showMessageDialog(parent, "You do not have permission to export to Excel.",
                    "Access denied", JOptionPane.WARNING_MESSAGE);
            return;
        }

        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Save Excel report");
        fc.setFileFilter(new FileNameExtensionFilter("Excel Workbook (*.xlsx)", "xlsx"));
        fc.setSelectedFile(new File("PrixoBilling_" + title.replaceAll("[^A-Za-z0-9]+", "_") + "_" + LocalDate.now() + ".xlsx"));
        if (fc.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return;

        File file = fc.getSelectedFile();
        if (!file.getName().toLowerCase().endsWith(".xlsx")) {
            file = new File(file.getParentFile(), file.getName() + ".xlsx");
        }
        if (file.exists()) {
            int ok = JOptionPane.showConfirmDialog(parent, file.getName() + " already exists. Replace it?",
                    "Save Excel report", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok != JOptionPane.YES_OPTION) return;
        }

        String generated = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"));
        try {
            DashboardFrame.XlsxWriter.write(file, title, "Prixo Billing - " + title,
                    subtitle + "     |     Generated: " + generated, heads, rows, totals);
            int open = JOptionPane.showConfirmDialog(parent,
                    "Excel file saved:\n" + file.getAbsolutePath() + "\n\nOpen it now?",
                    "Export complete", JOptionPane.YES_NO_OPTION, JOptionPane.INFORMATION_MESSAGE);
            if (open == JOptionPane.YES_OPTION && Desktop.isDesktopSupported()) {
                try {
                    Desktop.getDesktop().open(file);
                } catch (IOException ignored) {
                    // saved already; opening is only a convenience
                }
            }
        } catch (IOException | RuntimeException ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(parent,
                    "Could not save the Excel file:\n" + ex.getMessage()
                            + "\n\nIf the same file is open in Excel, close it and try again.",
                    "Export failed", JOptionPane.ERROR_MESSAGE);
        }
    }
}