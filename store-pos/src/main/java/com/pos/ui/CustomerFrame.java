package com.pos.ui;

import com.pos.dao.LedgerDao;
import com.pos.model.Ledger;
import com.pos.model.LedgerGroup;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.event.DocumentEvent;
import javax.swing.event.DocumentListener;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableCellRenderer;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import com.pos.security.Permission;

public class CustomerFrame extends JFrame {

    // ---------- theme (same as the other Prixo Billing screens) ----------
    private static final Color NAVY  = new Color(15, 29, 49);
    private static final Color NAVY2 = new Color(24, 43, 68);
    private static final Color TEAL  = new Color(0, 150, 143);
    private static final Color BG    = new Color(244, 247, 251);
    private static final Color TEXT  = new Color(34, 48, 68);
    private static final Color MUTED = new Color(113, 129, 149);
    private static final Color LINE  = new Color(229, 235, 242);
    private static final Color RED   = new Color(200, 60, 60);

    private final LedgerDao dao = new LedgerDao();

    private LedgerGroup debtorGroup;
    private Ledger editingLedger;
    private boolean denied;
    private List<Ledger> loaded = List.of();
    private RoundedPanel formCard;

    private final RoundField nameField    = new RoundField("Customer / shop name");
    private final RoundField phoneField   = new RoundField("10-digit mobile");
    private final RoundField emailField   = new RoundField("name@example.com");
    private final RoundField gstinField   = new RoundField("GSTIN (optional)");
    private final RoundField openingField = new RoundField("0.00");
    private final RoundField creditField  = new RoundField("0.00");
    private final RoundField searchField  = new RoundField("Search name, mobile or GSTIN...");
    private final JTextArea addressField  = new JTextArea(3, 20);

    private final JComboBox<String> balanceType = new JComboBox<>(new String[]{"DEBIT", "CREDIT"});

    private final JLabel formTitle = new JLabel("Add New Customer");
    private final JLabel formHint = new JLabel("Fill in the details and press Save");
    private final JLabel countLabel = new JLabel("0 customers");
    private final JLabel messageLbl = new JLabel("Ready");
    private final StatChip countChip = new StatChip("SHOWING");
    private final AppButton saveBtn = new AppButton("+  Save Customer", Kind.PRIMARY);

    // detail strip labels
    private final JLabel dName = lbl("Select a customer", ui(Font.BOLD, 16), TEXT);
    private final JLabel dCode = lbl("Click any row to see full details", ui(Font.PLAIN, 12), MUTED);
    private final JLabel dAddress = lbl("-", ui(Font.BOLD, 12), TEXT);
    private final JLabel dEmail = lbl("-", ui(Font.BOLD, 12), TEXT);
    private final JLabel dGstin = lbl("-", ui(Font.BOLD, 12), TEXT);
    private final JLabel dOpening = lbl("-", ui(Font.BOLD, 12), TEXT);
    private final JLabel dCredit = lbl("-", ui(Font.BOLD, 12), TEXT);

    /** Table cell value holding a main line and a smaller second line. */
    private record Person(String name, String sub) {
        @Override public String toString() { return name; }
    }

    private final DefaultTableModel tableModel =
            new DefaultTableModel(
                    new String[]{"LEDGER CODE", "CUSTOMER", "CONTACT", "GSTIN",
                            "OPENING BALANCE", "TYPE", "CREDIT LIMIT"}, 0) {
                @Override
                public boolean isCellEditable(int row, int column) {
                    return false;
                }
            };

    private final JTable table = new JTable(tableModel) {
        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getRowCount() == 0) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                g2.setColor(new Color(160, 172, 188));
                g2.setFont(ui(Font.BOLD, 16));
                String a = "No customers found";
                g2.drawString(a, (getWidth() - g2.getFontMetrics().stringWidth(a)) / 2, getHeight() / 2 - 2);
                g2.setFont(ui(Font.PLAIN, 12));
                String b = "Click \"+ New Customer\" or change your search";
                g2.drawString(b, (getWidth() - g2.getFontMetrics().stringWidth(b)) / 2, getHeight() / 2 + 20);
                g2.dispose();
            }
        }
    };

    private TableRowSorter<DefaultTableModel> sorter;

    public CustomerFrame() {

                if (UserSession.current() == null || !UserSession.current().can(Permission.CUSTOMERS)) {
            JOptionPane.showMessageDialog(null, "Admin access required.");
            denied = true;
            dispose();
            return;
        }

        setTitle("Prixo Billing | Customer Management");
        setSize(1280, 820);
        setMinimumSize(new Dimension(1100, 720));
        setLocationRelativeTo(null);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        buildUI();
        loadDebtorGroup();
        loadCustomers();
        updateMode();
    }

    /** A denied frame must never show up as an empty window. */
    @Override
    public void setVisible(boolean b) {
        if (denied) return;
        super.setVisible(b);
    }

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

    private static String nz(String s) {
        return s == null || s.isBlank() ? "-" : s.trim();
    }

    private static String initials(String name) {
        if (name == null || name.isBlank()) return "?";
        String[] parts = name.trim().split("\\s+");
        String a = parts[0].substring(0, 1);
        String b = parts.length > 1 ? parts[parts.length - 1].substring(0, 1) : "";
        return (a + b).toUpperCase();
    }

    private static String fit(String s, FontMetrics fm, int max) {
        if (s == null) return "";
        if (fm.stringWidth(s) <= max) return s;
        String e = "...";
        while (s.length() > 1 && fm.stringWidth(s + e) > max) s = s.substring(0, s.length() - 1);
        return s + e;
    }

    private static class RoundedPanel extends JPanel {
        private final int radius;
        private final Color fill;
        private final boolean shadow;

        RoundedPanel(int radius, Color fill, LayoutManager lm) { this(radius, fill, lm, true); }

        RoundedPanel(int radius, Color fill, LayoutManager lm, boolean shadow) {
            super(lm);
            this.radius = radius;
            this.fill = fill;
            this.shadow = shadow;
            setOpaque(false);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = shadow ? getWidth() - 3 : getWidth() - 1;
            int h = shadow ? getHeight() - 4 : getHeight() - 1;
            if (shadow) {
                g2.setColor(new Color(15, 29, 49, 10));
                g2.fillRoundRect(1, 3, w, h, radius, radius);
            }
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, w, h, radius, radius);
            g2.setColor(shadow ? new Color(224, 231, 239) : LINE);
            g2.drawRoundRect(0, 0, w, h, radius, radius);
            g2.dispose();
            super.paintComponent(g);
        }
    }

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
            setMinimumSize(new Dimension(80, 40));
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

    private enum Kind { PRIMARY, SOFT, DARK, DANGER }

    private static class AppButton extends JButton {
        private final Kind kind;
        private boolean hover;

        AppButton(String text, Kind kind) {
            super(text);
            this.kind = kind;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setFocusable(false);
            setOpaque(false);
            setFont(ui(Font.BOLD, 13));
            setBorder(new EmptyBorder(10, 20, 10, 20));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            updateFg();
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; updateFg(); repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; updateFg(); repaint(); }
            });
        }

        AppButton small() {
            setFont(ui(Font.BOLD, 11));
            setBorder(new EmptyBorder(6, 14, 6, 14));
            return this;
        }

        private void updateFg() {
            switch (kind) {
                case PRIMARY, DARK -> setForeground(Color.WHITE);
                case DANGER -> setForeground(hover ? Color.WHITE : RED);
                default -> setForeground(TEXT);
            }
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill, border = null;
            switch (kind) {
                case PRIMARY -> fill = hover ? new Color(0, 128, 122) : TEAL;
                case DARK -> fill = hover ? new Color(30, 55, 85) : NAVY2;
                case DANGER -> {
                    fill = hover ? RED : new Color(253, 236, 234);
                    border = new Color(200, 60, 60, 90);
                }
                default -> {
                    fill = hover ? new Color(225, 243, 241) : new Color(240, 244, 249);
                    border = LINE;
                }
            }
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            if (border != null) {
                g2.setColor(border);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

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
    //  UI
    // =====================================================================

    private void buildUI() {

        JPanel root = new JPanel(new BorderLayout());
        root.setBackground(BG);

        root.add(buildHeader(), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 16));
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(18, 24, 10, 24));
        formCard = buildFormCard();
        formCard.setVisible(false);              // table gets the full height by default
        body.add(formCard, BorderLayout.NORTH);
        body.add(buildTableCard(), BorderLayout.CENTER);
        root.add(body, BorderLayout.CENTER);

        root.add(buildFooter(), BorderLayout.SOUTH);

        setContentPane(root);
    }

    private void showForm(boolean show) {
        formCard.setVisible(show);
        if (formCard.getParent() != null) {
            formCard.getParent().revalidate();
            formCard.getParent().repaint();
        }
        if (show) nameField.requestFocusInWindow();
    }

    private JPanel buildHeader() {

        JPanel header = new JPanel(new BorderLayout(16, 0));
        header.setBackground(NAVY);
        header.setBorder(new EmptyBorder(14, 24, 14, 24));

        JLabel mark = new JLabel("S", SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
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
        titles.add(lbl("PRIXO BILLING  /  ACCOUNTS", ui(Font.BOLD, 10), new Color(119, 200, 190)));
        titles.add(Box.createVerticalStrut(3));
        titles.add(lbl("Customer Management", ui(Font.BOLD, 23), Color.WHITE));
        titles.add(Box.createVerticalStrut(2));
        titles.add(lbl("Manage customer details, balances and credit limits",
                ui(Font.PLAIN, 12), new Color(190, 210, 228)));

        JPanel left = new JPanel(new BorderLayout(14, 0));
        left.setOpaque(false);
        left.add(markWrap, BorderLayout.WEST);
        left.add(titles, BorderLayout.CENTER);

        JLabel tag = new JLabel("CUSTOMERS", SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(0, 150, 143, 70));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                g2.dispose();
                super.paintComponent(g);
            }
        };
        tag.setForeground(new Color(140, 235, 225));
        tag.setFont(ui(Font.BOLD, 11));
        tag.setBorder(new EmptyBorder(6, 14, 6, 14));

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 12, 0));
        right.setOpaque(false);
        right.add(countChip);
        right.add(tag);

        header.add(left, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    private RoundedPanel buildFormCard() {

        RoundedPanel card = new RoundedPanel(16, Color.WHITE, new BorderLayout(0, 14));
        card.setBorder(new EmptyBorder(16, 20, 18, 20));

        formTitle.setFont(ui(Font.BOLD, 18));
        formTitle.setForeground(TEXT);
        formHint.setFont(ui(Font.PLAIN, 12));
        formHint.setForeground(MUTED);

        JPanel titleBox = new JPanel();
        titleBox.setOpaque(false);
        titleBox.setLayout(new BoxLayout(titleBox, BoxLayout.Y_AXIS));
        titleBox.add(formTitle);
        titleBox.add(Box.createVerticalStrut(3));
        titleBox.add(formHint);

        AppButton close = new AppButton("Close", Kind.SOFT).small();
        close.addActionListener(e -> showForm(false));

        JPanel topRow = new JPanel(new BorderLayout());
        topRow.setOpaque(false);
        topRow.add(titleBox, BorderLayout.WEST);
        topRow.add(close, BorderLayout.EAST);
        card.add(topRow, BorderLayout.NORTH);

        // ---- fields ----
        JPanel fields = new JPanel(new GridBagLayout());
        fields.setOpaque(false);

        GridBagConstraints gbc = new GridBagConstraints();
        gbc.fill = GridBagConstraints.HORIZONTAL;
        gbc.weightx = 1;
        gbc.anchor = GridBagConstraints.NORTH;
        gbc.insets = new Insets(0, 0, 12, 16);

        addField(fields, gbc, "Customer Name *", nameField, 0, 0, 1);
        addField(fields, gbc, "Mobile Number", phoneField, 1, 0, 1);
        addField(fields, gbc, "Email Address", emailField, 2, 0, 1);

        addField(fields, gbc, "GSTIN", gstinField, 0, 1, 1);
        addField(fields, gbc, "Opening Balance (₹)", openingField, 1, 1, 1);

        balanceType.setFont(ui(Font.PLAIN, 14));
        balanceType.setBackground(Color.WHITE);
        balanceType.setFocusable(false);
        balanceType.setPreferredSize(new Dimension(100, 40));
        addField(fields, gbc, "Balance Type", balanceType, 2, 1, 1);

        addField(fields, gbc, "Credit Limit (₹)", creditField, 0, 2, 1);

        addressField.setFont(ui(Font.PLAIN, 14));
        addressField.setForeground(TEXT);
        addressField.setCaretColor(TEAL);
        addressField.setLineWrap(true);
        addressField.setWrapStyleWord(true);
        addressField.setOpaque(false);
        addressField.setBorder(new EmptyBorder(0, 0, 0, 0));

        JScrollPane addrScroll = new JScrollPane(addressField);
        addrScroll.setBorder(null);
        addrScroll.setOpaque(false);
        addrScroll.getViewport().setOpaque(false);
        addrScroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

        RoundedPanel addrBox = new RoundedPanel(12, new Color(247, 249, 252), new BorderLayout(), false);
        addrBox.setBorder(new EmptyBorder(8, 12, 8, 12));
        addrBox.setPreferredSize(new Dimension(100, 40));
        addrBox.add(addrScroll, BorderLayout.CENTER);

        addField(fields, gbc, "Address", addrBox, 1, 2, 2);

        card.add(fields, BorderLayout.CENTER);

        // ---- buttons ----
        AppButton clear = new AppButton("Clear", Kind.SOFT);
        clear.addActionListener(e -> clearForm());
        saveBtn.addActionListener(e -> saveCustomer());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        buttons.setOpaque(false);
        buttons.add(clear);
        buttons.add(saveBtn);
        card.add(buttons, BorderLayout.SOUTH);

        for (JTextField f : new JTextField[]{nameField, phoneField, emailField, gstinField,
                openingField, creditField}) {
            f.addActionListener(e -> saveCustomer());
        }

        return card;
    }

    private void addField(JPanel panel, GridBagConstraints gbc, String label,
                          JComponent component, int x, int y, int width) {

        JPanel wrapper = new JPanel(new BorderLayout(0, 6));
        wrapper.setOpaque(false);
        wrapper.add(lbl(label, ui(Font.BOLD, 12), TEXT), BorderLayout.NORTH);
        wrapper.add(component, BorderLayout.CENTER);

        gbc.gridx = x;
        gbc.gridy = y;
        gbc.gridwidth = width;
        panel.add(wrapper, gbc);
        gbc.gridwidth = 1;
    }

    // =====================================================================
    //  TABLE
    // =====================================================================

    private static final Comparator<Object> NUMERIC = (a, b) -> toNumber(a).compareTo(toNumber(b));
    private static final Comparator<Object> TEXT_CMP =
            (a, b) -> String.valueOf(a).compareToIgnoreCase(String.valueOf(b));

    private static BigDecimal toNumber(Object o) {
        try {
            return new BigDecimal(String.valueOf(o).replaceAll("[^0-9.\\-]", ""));
        } catch (Exception ex) {
            return BigDecimal.ZERO;
        }
    }

    private JPanel buildTableCard() {

        RoundedPanel card = new RoundedPanel(16, Color.WHITE, new BorderLayout(0, 12));
        card.setBorder(new EmptyBorder(16, 20, 18, 20));

        // toolbar
        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setOpaque(false);

        JPanel left = new JPanel();
        left.setOpaque(false);
        left.setLayout(new BoxLayout(left, BoxLayout.Y_AXIS));
        left.add(lbl("Customer List", ui(Font.BOLD, 18), TEXT));
        left.add(Box.createVerticalStrut(3));
        countLabel.setFont(ui(Font.PLAIN, 12));
        countLabel.setForeground(MUTED);
        left.add(countLabel);

        searchField.setPreferredSize(new Dimension(320, 40));
        searchField.setToolTipText("Search customer name, mobile or GSTIN");
        searchField.getDocument().addDocumentListener(new DocumentListener() {
            @Override public void insertUpdate(DocumentEvent e) { loadCustomers(); }
            @Override public void removeUpdate(DocumentEvent e) { loadCustomers(); }
            @Override public void changedUpdate(DocumentEvent e) { loadCustomers(); }
        });

        AppButton newBtn = new AppButton("+  New Customer", Kind.PRIMARY);
        newBtn.addActionListener(e -> {
            clearForm();
            showForm(true);
        });

        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        right.add(searchField);
        right.add(newBtn);

        toolbar.add(left, BorderLayout.WEST);
        toolbar.add(right, BorderLayout.EAST);
        card.add(toolbar, BorderLayout.NORTH);

        // table
        table.setFont(ui(Font.PLAIN, 13));
        table.setForeground(TEXT);
        table.setBackground(Color.WHITE);
        table.setRowHeight(62);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setSelectionBackground(new Color(225, 243, 241));
        table.setSelectionForeground(TEXT);
        table.setFillsViewportHeight(true);
        table.setFocusable(false);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, new CellRenderer());

        JTableHeader th = table.getTableHeader();
        th.setPreferredSize(new Dimension(0, 40));
        th.setReorderingAllowed(false);
        th.setDefaultRenderer(new HeaderRenderer());

        sorter = new TableRowSorter<>(tableModel);
        sorter.setComparator(1, TEXT_CMP);
        sorter.setComparator(2, TEXT_CMP);
        sorter.setComparator(4, NUMERIC);
        sorter.setComparator(6, NUMERIC);
        table.setRowSorter(sorter);

        int[] widths = {115, 290, 240, 150, 140, 90, 130};
        for (int i = 0; i < widths.length; i++) {
            table.getColumnModel().getColumn(i).setPreferredWidth(widths[i]);
        }
        table.getColumnModel().getColumn(1).setCellRenderer(new TwoLineRenderer(true));
        table.getColumnModel().getColumn(2).setCellRenderer(new TwoLineRenderer(false));
        table.getColumnModel().getColumn(5).setCellRenderer(new TypeRenderer());

        table.getSelectionModel().addListSelectionListener(e -> {
            if (!e.getValueIsAdjusting()) updateDetails();
        });

        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2) editCustomer();
            }
        });

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(LINE));
        scroll.getViewport().setBackground(Color.WHITE);
        scroll.getVerticalScrollBar().setUnitIncrement(24);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(9, 0));
        card.add(scroll, BorderLayout.CENTER);

        // bottom: details strip + actions
        AppButton edit = new AppButton("Edit Selected", Kind.DARK);
        AppButton deactivate = new AppButton("Deactivate", Kind.DANGER);
        edit.addActionListener(e -> editCustomer());
        deactivate.addActionListener(e -> deactivateCustomer());

        JPanel actions = new JPanel(new BorderLayout());
        actions.setOpaque(false);
        actions.add(lbl("Double-click a row to edit   |   Click a column to sort",
                ui(Font.PLAIN, 11), new Color(148, 160, 176)), BorderLayout.WEST);

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btns.setOpaque(false);
        btns.add(edit);
        btns.add(deactivate);
        actions.add(btns, BorderLayout.EAST);

        JPanel south = new JPanel(new BorderLayout(0, 12));
        south.setOpaque(false);
        south.add(buildDetailStrip(), BorderLayout.NORTH);
        south.add(actions, BorderLayout.SOUTH);

        card.add(south, BorderLayout.SOUTH);
        return card;
    }

    // ---------- selected customer details ----------

    private JPanel buildDetailStrip() {

        RoundedPanel strip = new RoundedPanel(12, new Color(247, 249, 252), new BorderLayout(20, 0), false);
        strip.setBorder(new EmptyBorder(12, 16, 12, 16));

        JPanel who = new JPanel();
        who.setOpaque(false);
        who.setLayout(new BoxLayout(who, BoxLayout.Y_AXIS));
        who.setPreferredSize(new Dimension(230, 40));
        who.add(dName);
        who.add(Box.createVerticalStrut(3));
        who.add(dCode);

        JPanel grid = new JPanel(new GridLayout(1, 5, 18, 0));
        grid.setOpaque(false);
        grid.add(detail("ADDRESS", dAddress));
        grid.add(detail("EMAIL", dEmail));
        grid.add(detail("GSTIN", dGstin));
        grid.add(detail("OPENING BALANCE", dOpening));
        grid.add(detail("CREDIT LIMIT", dCredit));

        strip.add(who, BorderLayout.WEST);
        strip.add(grid, BorderLayout.CENTER);
        return strip;
    }

    private JPanel detail(String title, JLabel value) {
        JPanel p = new JPanel();
        p.setOpaque(false);
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.add(lbl(title, ui(Font.BOLD, 9), MUTED));
        p.add(Box.createVerticalStrut(5));
        p.add(value);
        return p;
    }

    private void updateDetails() {
        String code = selectedCode();
        Ledger sel = null;
        if (code != null) {
            for (Ledger l : loaded) {
                if (code.equals(l.getLedgerCode())) { sel = l; break; }
            }
        }
        if (sel == null) {
            dName.setText("Select a customer");
            dCode.setText("Click any row to see full details");
            for (JLabel l : new JLabel[]{dAddress, dEmail, dGstin, dOpening, dCredit}) {
                l.setText("-");
                l.setToolTipText(null);
            }
            return;
        }
        dName.setText(sel.getName());
        dCode.setText(sel.getLedgerCode() + "   |   " + nz(sel.getPhone()));
        String addr = nz(sel.getAddress()).replaceAll("\\s*[\\r\\n]+\\s*", ", ");
        dAddress.setText(addr);
        dAddress.setToolTipText(addr);
        dEmail.setText(nz(sel.getEmail()));
        dEmail.setToolTipText(nz(sel.getEmail()));
        dGstin.setText(nz(sel.getGstin()));
        dOpening.setText(money(sel.getOpeningBalance()) + "  " + nz(sel.getBalanceType()));
        dCredit.setText(money(sel.getCreditLimit()));
    }

    // ---------- renderers ----------

    private static int alignFor(int col) {
        return col == 4 || col == 6 ? SwingConstants.RIGHT : SwingConstants.LEFT;
    }

    private static class HeaderRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, v == null ? "" : v.toString().toUpperCase(), false, false, row, col);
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

    private static class CellRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                                                                 boolean focused, int row, int column) {
            super.getTableCellRendererComponent(t, value, false, false, row, column);

            setHorizontalAlignment(alignFor(column));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(238, 242, 247)),
                    new EmptyBorder(0, 14, 0, 14)));
            setBackground(selected ? new Color(225, 243, 241)
                    : row % 2 == 0 ? Color.WHITE : new Color(250, 251, 253));
            setForeground(TEXT);
            setFont(ui(Font.PLAIN, 13));

            switch (column) {
                case 0 -> { setFont(ui(Font.BOLD, 12)); setForeground(new Color(0, 120, 114)); }
                case 3 -> setForeground(MUTED);
                case 4, 6 -> setFont(ui(Font.BOLD, 14));
                default -> { }
            }
            return this;
        }
    }

    /** Two-line cell: main text + smaller second line, optional coloured initials avatar. */
    private static class TwoLineRenderer extends JComponent implements TableCellRenderer {
        private static final Color[] PALETTE = {
                new Color(0, 150, 143), new Color(69, 112, 190), new Color(117, 83, 172),
                new Color(201, 126, 44), new Color(45, 135, 105), new Color(190, 80, 110)};

        private final boolean avatar;
        private String top = "", bottom = "";
        private Color bg = Color.WHITE;

        TwoLineRenderer(boolean avatar) { this.avatar = avatar; }

        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            if (v instanceof Person p) {
                top = p.name() == null ? "" : p.name();
                bottom = p.sub() == null ? "" : p.sub();
            } else {
                top = v == null ? "" : v.toString();
                bottom = "";
            }
            bg = sel ? new Color(225, 243, 241) : row % 2 == 0 ? Color.WHITE : new Color(250, 251, 253);
            return this;
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();

            g2.setColor(bg);
            g2.fillRect(0, 0, w, h);
            g2.setColor(new Color(238, 242, 247));
            g2.drawLine(0, h - 1, w, h - 1);

            int x = 14;
            if (avatar) {
                int d = 40, y = (h - d) / 2;
                Color c = PALETTE[(top.hashCode() & 0x7fffffff) % PALETTE.length];
                g2.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 38));
                g2.fillOval(x, y, d, d);
                g2.setColor(c);
                g2.setFont(ui(Font.BOLD, 14));
                FontMetrics af = g2.getFontMetrics();
                String ini = initials(top);
                g2.drawString(ini, x + (d - af.stringWidth(ini)) / 2,
                        y + (d + af.getAscent() - af.getDescent()) / 2);
                x += d + 12;
            }

            int max = w - x - 12;

            g2.setFont(ui(Font.BOLD, 14));
            FontMetrics f1 = g2.getFontMetrics();
            g2.setColor(TEXT);
            if (bottom.isEmpty()) {
                g2.drawString(fit(top, f1, max), x, (h + f1.getAscent() - f1.getDescent()) / 2);
            } else {
                g2.drawString(fit(top, f1, max), x, h / 2 - 3);
                g2.setFont(ui(Font.PLAIN, 12));
                FontMetrics f2 = g2.getFontMetrics();
                g2.setColor(MUTED);
                g2.drawString(fit(bottom, f2, max), x, h / 2 + 15);
            }
            g2.dispose();
        }
    }

    /** Draws DEBIT / CREDIT as a coloured pill. */
    private static class TypeRenderer extends DefaultTableCellRenderer {
        private String text = "";
        private Color pillBg = LINE, pillFg = TEXT, rowBg = Color.WHITE;

        @Override public Component getTableCellRendererComponent(JTable t, Object value, boolean selected,
                                                                 boolean focused, int row, int column) {
            super.getTableCellRendererComponent(t, "", false, false, row, column);
            text = value == null ? "" : value.toString();
            rowBg = selected ? new Color(225, 243, 241)
                    : row % 2 == 0 ? Color.WHITE : new Color(250, 251, 253);
            if ("CREDIT".equalsIgnoreCase(text)) {
                pillBg = new Color(45, 135, 105, 32);
                pillFg = new Color(30, 120, 80);
            } else {
                pillBg = new Color(69, 112, 190, 32);
                pillFg = new Color(50, 90, 175);
            }
            return this;
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setColor(rowBg);
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.setColor(new Color(238, 242, 247));
            g2.drawLine(0, getHeight() - 1, getWidth(), getHeight() - 1);

            g2.setFont(ui(Font.BOLD, 10));
            FontMetrics fm = g2.getFontMetrics();
            int w = fm.stringWidth(text) + 22, h = 22;
            int x = 14, y = (getHeight() - h) / 2;
            g2.setColor(pillBg);
            g2.fillRoundRect(x, y, w, h, h, h);
            g2.setColor(pillFg);
            g2.drawString(text, x + 11, y + (h + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }
    }

    // =====================================================================
    //  FOOTER
    // =====================================================================

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Color.WHITE);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE),
                new EmptyBorder(9, 24, 9, 24)));

        messageLbl.setFont(ui(Font.BOLD, 12));
        messageLbl.setForeground(MUTED);

        footer.add(messageLbl, BorderLayout.WEST);
        footer.add(lbl("Prixo Billing  |  Customer Management", ui(Font.PLAIN, 11), new Color(148, 160, 176)),
                BorderLayout.EAST);
        return footer;
    }

    private void message(String text, Color color) {
        messageLbl.setText(text);
        messageLbl.setForeground(color);
    }

    /** Updates the form heading + save button for add / edit mode. */
    private void updateMode() {
        if (editingLedger == null) {
            formTitle.setText("Add New Customer");
            formHint.setText("Fill in the details and press Save   (Enter = Save)");
            saveBtn.setText("+  Save Customer");
        } else {
            formTitle.setText("Edit Customer  -  " + editingLedger.getName());
            formHint.setText("Update the details and press Update, or Clear to cancel");
            saveBtn.setText("Update Customer");
        }
    }

    // =====================================================================
    //  DATA (logic unchanged)
    // =====================================================================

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
                JOptionPane.showMessageDialog(this, "Sundry Debtors group not found.");
            }

        } catch (SQLException e) {
            showError(e);
        }
    }

    private static String money(Object o) {
        if (o == null) return "";
        try {
            return "₹ " + new BigDecimal(o.toString()).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
        } catch (NumberFormatException ex) {
            return o.toString();
        }
    }

    private void loadCustomers() {

        if (debtorGroup == null) {
            return;
        }

        try {

            List<Ledger> customers = dao.searchByGroupCode("DEBTORS", searchField.getText());
            loaded = customers;

            tableModel.setRowCount(0);

            for (Ledger ledger : customers) {

                String address = ledger.getAddress() == null || ledger.getAddress().isBlank()
                        ? "No address added"
                        : ledger.getAddress().trim().replaceAll("\\s*[\\r\\n]+\\s*", ", ");
                String email = ledger.getEmail() == null || ledger.getEmail().isBlank()
                        ? "No email" : ledger.getEmail().trim();

                tableModel.addRow(new Object[]{
                        ledger.getLedgerCode(),
                        new Person(ledger.getName(), address),
                        new Person(nz(ledger.getPhone()), email),
                        nz(ledger.getGstin()),
                        money(ledger.getOpeningBalance()),
                        ledger.getBalanceType(),
                        money(ledger.getCreditLimit())
                });
            }

            int n = customers.size();
            countLabel.setText(n + (n == 1 ? " customer" : " customers"));
            countChip.setValue(n);
            updateDetails();

        } catch (SQLException e) {
            showError(e);
        }
    }

    private void saveCustomer() {

        if (debtorGroup == null) {
            message("Customer group is not available", RED);
            JOptionPane.showMessageDialog(this, "Customer group is not available.");
            return;
        }

        String name = nameField.getText().trim();
        String phone = phoneField.getText().trim();
        String email = emailField.getText().trim();
        String gstin = gstinField.getText().trim();

        if (name.isEmpty()) {
            message("Please enter customer name", RED);
            nameField.requestFocus();
            return;
        }

        if (!phone.isEmpty() && !phone.matches("\\d{10}")) {
            message("Enter a valid 10-digit mobile number", RED);
            phoneField.requestFocus();
            return;
        }

        if (!email.isEmpty() && !email.matches("^[A-Za-z0-9+_.-]+@[A-Za-z0-9.-]+$")) {
            message("Enter a valid email address", RED);
            emailField.requestFocus();
            return;
        }

        try {

            BigDecimal opening = new BigDecimal(openingField.getText().trim());
            BigDecimal credit = new BigDecimal(creditField.getText().trim());

            if (opening.compareTo(BigDecimal.ZERO) < 0 || credit.compareTo(BigDecimal.ZERO) < 0) {
                message("Opening balance and credit limit cannot be negative", RED);
                return;
            }

            boolean isNew = editingLedger == null;
            Ledger ledger = isNew ? new Ledger() : editingLedger;

            if (isNew) {
                ledger.setLedgerCode("CUS-" + UUID.randomUUID().toString().substring(0, 8).toUpperCase());
            }

            ledger.setName(name);
            ledger.setGroupId(debtorGroup.getId());
            ledger.setGroupName(debtorGroup.getName());
            ledger.setPhone(phone);
            ledger.setEmail(email);
            ledger.setGstin(gstin);
            ledger.setAddress(addressField.getText().trim());
            ledger.setOpeningBalance(opening);
            ledger.setBalanceType(balanceType.getSelectedItem().toString());
            ledger.setCreditLimit(credit);

            if (isNew) {
                dao.insert(ledger);
            } else {
                dao.update(ledger);
            }

            clearForm();
            loadCustomers();
            message(isNew ? "Customer added successfully" : "Customer updated successfully", TEAL);

        } catch (NumberFormatException e) {
            message("Enter valid numeric values for balances", RED);
        } catch (SQLException e) {
            showError(e);
        }
    }

    /** Ledger code of the selected row (sorting-safe), or null. */
    private String selectedCode() {
        int row = table.getSelectedRow();
        if (row < 0) return null;
        return tableModel.getValueAt(table.convertRowIndexToModel(row), 0).toString();
    }

    private void editCustomer() {

        String code = selectedCode();

        if (code == null) {
            message("Please select a customer to edit", RED);
            return;
        }

        try {

            List<Ledger> customers = dao.searchByGroupCode("DEBTORS", "");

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
            openingField.setText(editingLedger.getOpeningBalance().toPlainString());
            creditField.setText(editingLedger.getCreditLimit().toPlainString());
            addressField.setText(editingLedger.getAddress());
            balanceType.setSelectedItem(editingLedger.getBalanceType());

            updateMode();
            showForm(true);
            message("Editing " + editingLedger.getName(), MUTED);

        } catch (SQLException e) {
            showError(e);
        }
    }

    private void deactivateCustomer() {

        String code = selectedCode();

        if (code == null) {
            message("Please select a customer", RED);
            return;
        }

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

            List<Ledger> customers = dao.searchByGroupCode("DEBTORS", "");

            for (Ledger ledger : customers) {
                if (ledger.getLedgerCode().equals(code)) {
                    dao.deactivate(ledger.getId());
                    break;
                }
            }

            clearForm();
            loadCustomers();
            message("Customer deactivated successfully", TEAL);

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

        table.clearSelection();
        updateMode();
        message("Form cleared", MUTED);
        if (formCard != null && formCard.isVisible()) nameField.requestFocus();
    }

    private void showError(Exception e) {

        e.printStackTrace();
        message("Operation failed", RED);

        JOptionPane.showMessageDialog(
                this,
                "Operation failed:\n" + e.getMessage(),
                "Prixo Billing Error",
                JOptionPane.ERROR_MESSAGE
        );
    }
}