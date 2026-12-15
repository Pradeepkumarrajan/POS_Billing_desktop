package com.pos.ui;

import com.pos.dao.PermissionDao;
import com.pos.dao.UserDao;
import com.pos.dao.UserDao.UserRecord;
import com.pos.security.Permission;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import java.awt.*;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Admin-only screen: staff accounts and what each user is allowed to access. */
public class UserManagementFrame extends JFrame {

    private static final Color NAVY  = new Color(15, 29, 49);
    private static final Color NAVY2 = new Color(24, 43, 68);
    private static final Color TEAL  = new Color(0, 150, 143);
    private static final Color BG    = new Color(244, 247, 251);
    private static final Color TEXT  = new Color(34, 48, 68);
    private static final Color MUTED = new Color(113, 129, 149);
    private static final Color LINE  = new Color(229, 235, 242);
    private static final Color RED   = new Color(200, 60, 60);
    private static final Color GREEN = new Color(45, 135, 105);
    private static final Color BLUE  = new Color(69, 112, 190);

    private final UserDao dao = new UserDao();
    private final PermissionDao permDao = new PermissionDao();
    private List<UserRecord> users = List.of();

    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"Username", "Full name", "Role", "Access", "Status", "Created"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(model);
    private final JLabel statusLbl = new JLabel("Ready");
    private final JLabel countLbl = new JLabel("0 users");

    public UserManagementFrame() {
        super("Prixo Billing | User Management");
        if (UserSession.current() == null || !UserSession.current().isAdmin())
            throw new SecurityException("Administrator access required");

        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1120, 720);
        setMinimumSize(new Dimension(940, 600));
        setLocationRelativeTo(null);
        getContentPane().setBackground(BG);
        setLayout(new BorderLayout());

        add(buildHeader(), BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(18, 24, 10, 24));
        body.add(buildCard(), BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);

        add(buildFooter(), BorderLayout.SOUTH);
        loadUsers();
    }

    // =====================================================================
    //  SMALL COMPONENTS
    // =====================================================================

    private static Font ui(int style, int size) { return new Font("Segoe UI", style, size); }

    private static JLabel lbl(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        return l;
    }

    private static class Card extends JPanel {
        private final int radius;
        Card(int radius, LayoutManager lm) {
            super(lm);
            this.radius = radius;
            setOpaque(false);
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth() - 3, h = getHeight() - 4;
            g2.setColor(new Color(15, 29, 49, 10));
            g2.fillRoundRect(1, 3, w, h, radius, radius);
            g2.setColor(Color.WHITE);
            g2.fillRoundRect(0, 0, w, h, radius, radius);
            g2.setColor(new Color(224, 231, 239));
            g2.drawRoundRect(0, 0, w, h, radius, radius);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static class Btn extends JButton {
        private final Color bg, hoverBg;
        private boolean over;

        Btn(String text, Color bg, Color hoverBg, Color fg) {
            super(text);
            this.bg = bg;
            this.hoverBg = hoverBg;
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setFocusable(false);
            setOpaque(false);
            setForeground(fg);
            setFont(ui(Font.BOLD, 13));
            setBorder(new EmptyBorder(10, 18, 10, 18));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { over = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { over = false; repaint(); }
            });
        }

        static Btn primary(String t) { return new Btn(t, TEAL, new Color(0, 128, 122), Color.WHITE); }
        static Btn dark(String t) { return new Btn(t, NAVY2, new Color(30, 55, 85), Color.WHITE); }
        static Btn soft(String t) { return new Btn(t, new Color(240, 244, 249), new Color(225, 243, 241), TEXT); }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(over ? hoverBg : bg);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // =====================================================================
    //  LAYOUT
    // =====================================================================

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
        titles.add(lbl("PRIXO BILLING  /  SETTINGS", ui(Font.BOLD, 10), new Color(119, 200, 190)));
        titles.add(Box.createVerticalStrut(3));
        titles.add(lbl("User Management", ui(Font.BOLD, 23), Color.WHITE));
        titles.add(Box.createVerticalStrut(2));
        titles.add(lbl("Create staff accounts and decide exactly what each user can access",
                ui(Font.PLAIN, 12), new Color(190, 210, 228)));

        JPanel left = new JPanel(new BorderLayout(14, 0));
        left.setOpaque(false);
        left.add(markWrap, BorderLayout.WEST);
        left.add(titles, BorderLayout.CENTER);

        Btn create = Btn.primary("+  Create User");
        create.addActionListener(e -> createUser());
        JPanel right = new JPanel(new GridBagLayout());
        right.setOpaque(false);
        right.add(create);

        header.add(left, BorderLayout.WEST);
        header.add(right, BorderLayout.EAST);
        return header;
    }

    private JPanel buildCard() {
        Card card = new Card(16, new BorderLayout(0, 12));
        card.setBorder(new EmptyBorder(16, 20, 18, 20));

        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.add(lbl("Staff Accounts", ui(Font.BOLD, 18), TEXT));
        head.add(Box.createVerticalStrut(3));
        countLbl.setFont(ui(Font.PLAIN, 12));
        countLbl.setForeground(MUTED);
        head.add(countLbl);
        card.add(head, BorderLayout.NORTH);

        table.setRowHeight(50);
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setFocusable(false);
        table.setBackground(Color.WHITE);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.setDefaultRenderer(Object.class, new CellRenderer());
        table.getColumnModel().getColumn(2).setCellRenderer(new PillRenderer());
        table.getColumnModel().getColumn(4).setCellRenderer(new PillRenderer());
        int[] w = {150, 230, 110, 200, 110, 120};
        for (int i = 0; i < w.length; i++) table.getColumnModel().getColumn(i).setPreferredWidth(w[i]);

        JTableHeader th = table.getTableHeader();
        th.setReorderingAllowed(false);
        th.setPreferredSize(new Dimension(0, 38));
        th.setDefaultRenderer(new HeadRenderer());

        table.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) {
                if (e.getClickCount() == 2 && table.getSelectedRow() >= 0) {
                    UserRecord u = selectedUser();
                    if (u != null) openAccess(u);
                }
            }
        });

        JScrollPane sp = new JScrollPane(table);
        sp.setBorder(BorderFactory.createLineBorder(LINE));
        sp.getViewport().setBackground(Color.WHITE);
        sp.getVerticalScrollBar().setUnitIncrement(24);
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(9, 0));
        card.add(sp, BorderLayout.CENTER);

        Btn access = Btn.primary("Set Access");
        Btn edit = Btn.dark("Edit Details");
        Btn reset = Btn.soft("Reset Password");
        Btn toggle = Btn.soft("Activate / Deactivate");
        Btn refresh = Btn.soft("Refresh");
        access.addActionListener(e -> { UserRecord u = selectedUser(); if (u != null) openAccess(u); });
        edit.addActionListener(e -> editUser());
        reset.addActionListener(e -> resetPassword());
        toggle.addActionListener(e -> toggleStatus());
        refresh.addActionListener(e -> loadUsers());

        JPanel actions = new JPanel(new BorderLayout());
        actions.setOpaque(false);
        actions.add(lbl("Double-click a user to set what they can access",
                ui(Font.PLAIN, 11), new Color(148, 160, 176)), BorderLayout.WEST);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btns.setOpaque(false);
        btns.add(refresh);
        btns.add(toggle);
        btns.add(reset);
        btns.add(edit);
        btns.add(access);
        actions.add(btns, BorderLayout.EAST);
        card.add(actions, BorderLayout.SOUTH);
        return card;
    }

    private JPanel buildFooter() {
        JPanel footer = new JPanel(new BorderLayout());
        footer.setBackground(Color.WHITE);
        footer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(9, 24, 9, 24)));
        statusLbl.setFont(ui(Font.BOLD, 12));
        statusLbl.setForeground(MUTED);
        footer.add(statusLbl, BorderLayout.WEST);
        footer.add(lbl("Prixo Billing  |  User Management", ui(Font.PLAIN, 11), new Color(148, 160, 176)),
                BorderLayout.EAST);
        return footer;
    }

    private void message(String text, Color color) {
        statusLbl.setText(text);
        statusLbl.setForeground(color);
    }

    // ---------- renderers ----------

    private static class HeadRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, v == null ? "" : v.toString().toUpperCase(), false, false, row, col);
            setBackground(new Color(247, 249, 252));
            setForeground(MUTED);
            setFont(ui(Font.BOLD, 10));
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, LINE), new EmptyBorder(0, 14, 0, 14)));
            return this;
        }
    }

    private static class CellRenderer extends DefaultTableCellRenderer {
        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, v, false, false, row, col);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(238, 242, 247)),
                    new EmptyBorder(0, 14, 0, 14)));
            setBackground(sel ? new Color(225, 243, 241)
                    : row % 2 == 0 ? Color.WHITE : new Color(250, 251, 253));
            setForeground(TEXT);
            setFont(ui(Font.PLAIN, 13));
            if (col == 0) { setFont(ui(Font.BOLD, 13)); setForeground(new Color(0, 120, 114)); }
            if (col == 1) setFont(ui(Font.BOLD, 13));
            if (col == 5) setForeground(MUTED);
            if (col == 3) {
                boolean full = "Full access".equals(String.valueOf(v));
                setForeground(full ? new Color(0, 120, 114) : TEXT);
                setFont(ui(full ? Font.BOLD : Font.PLAIN, 13));
            }
            return this;
        }
    }

    private static class PillRenderer extends DefaultTableCellRenderer {
        private String text = "";
        private Color pillBg = LINE, pillFg = TEXT, rowBg = Color.WHITE;

        @Override public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                                 boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, "", false, false, row, col);
            text = v == null ? "" : v.toString();
            rowBg = sel ? new Color(225, 243, 241) : row % 2 == 0 ? Color.WHITE : new Color(250, 251, 253);
            switch (text) {
                case "ADMIN" -> { pillBg = new Color(0, 150, 143, 34); pillFg = new Color(0, 120, 114); }
                case "CASHIER" -> { pillBg = new Color(69, 112, 190, 34); pillFg = new Color(50, 90, 175); }
                case "ACTIVE" -> { pillBg = new Color(45, 135, 105, 34); pillFg = new Color(30, 120, 80); }
                default -> { pillBg = new Color(200, 60, 60, 30); pillFg = new Color(190, 50, 50); }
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
            int w = fm.stringWidth(text) + 22, h = 22, x = 14, y = (getHeight() - h) / 2;
            g2.setColor(pillBg);
            g2.fillRoundRect(x, y, w, h, h, h);
            g2.setColor(pillFg);
            g2.drawString(text, x + 11, y + (h + fm.getAscent() - fm.getDescent()) / 2);
            g2.dispose();
        }
    }

    // =====================================================================
    //  DATA
    // =====================================================================

    private String accessText(UserRecord u) {
        if ("ADMIN".equals(u.role())) return "Full access";
        int n = permDao.load(u.id()).size();
        return n + " of " + Permission.values().length + " permissions";
    }

    private void loadUsers() {
        model.setRowCount(0);
        try {
            users = dao.findAll();
            SimpleDateFormat f = new SimpleDateFormat("dd-MMM-yyyy");
            for (UserRecord u : users) {
                model.addRow(new Object[]{u.username(), u.fullName(), u.role(), accessText(u),
                        u.active() ? "ACTIVE" : "INACTIVE", f.format(new Date(u.createdAt()))});
            }
            countLbl.setText(users.size() + (users.size() == 1 ? " user account" : " user accounts"));
            message("Ready", MUTED);
        } catch (SQLException | RuntimeException ex) {
            showError("Unable to load users", ex);
        }
    }

    private UserRecord selectedUser() {
        int row = table.getSelectedRow();
        if (row < 0 || row >= users.size()) {
            message("Select a user first", RED);
            JOptionPane.showMessageDialog(this, "Select a user first.");
            return null;
        }
        return users.get(row);
    }

    // =====================================================================
    //  ACCESS (what this user may use)
    // =====================================================================

    private void openAccess(UserRecord u) {
        if ("ADMIN".equals(u.role())) {
            JOptionPane.showMessageDialog(this,
                    u.fullName() + " is an administrator.\nAdministrators always have full access to everything.",
                    "Access", JOptionPane.INFORMATION_MESSAGE);
            return;
        }

        Set<Permission> current;
        try {
            current = permDao.load(u.id());
        } catch (RuntimeException ex) {
            showError("Unable to load access", ex);
            return;
        }

        Map<Permission, JCheckBox> boxes = new EnumMap<>(Permission.class);
        JDialog d = new JDialog(this, "Access - " + u.username(), true);
        d.getContentPane().setBackground(BG);
        d.setLayout(new BorderLayout());

        JPanel head = new JPanel();
        head.setBackground(NAVY);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.setBorder(new EmptyBorder(16, 24, 16, 24));
        head.add(lbl("ACCESS CONTROL", ui(Font.BOLD, 10), new Color(119, 200, 190)));
        head.add(Box.createVerticalStrut(3));
        head.add(lbl(u.fullName(), ui(Font.BOLD, 22), Color.WHITE));
        head.add(Box.createVerticalStrut(2));
        head.add(lbl("@" + u.username() + "   |   Tick what this user is allowed to use",
                ui(Font.PLAIN, 12), new Color(190, 210, 228)));

        // groups of checkboxes
        Map<String, List<Permission>> byGroup = new LinkedHashMap<>();
        for (Permission p : Permission.values()) {
            byGroup.computeIfAbsent(p.group(), k -> new ArrayList<>()).add(p);
        }

        JPanel groups = new JPanel();
        groups.setOpaque(false);
        groups.setLayout(new BoxLayout(groups, BoxLayout.Y_AXIS));

        for (Map.Entry<String, List<Permission>> entry : byGroup.entrySet()) {
            Card card = new Card(14, new BorderLayout(0, 8));
            card.setBorder(new EmptyBorder(12, 16, 14, 16));
            card.add(lbl(entry.getKey().toUpperCase(), ui(Font.BOLD, 10), MUTED), BorderLayout.NORTH);

            JPanel grid = new JPanel(new GridLayout(0, 2, 16, 4));
            grid.setOpaque(false);
            for (Permission p : entry.getValue()) {
                JCheckBox cb = new JCheckBox(p.label(), current.contains(p));
                cb.setOpaque(false);
                cb.setFocusable(false);
                cb.setFont(ui(Font.PLAIN, 13));
                cb.setForeground(TEXT);
                cb.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                boxes.put(p, cb);
                cb.addActionListener(ev -> {
                    if (cb.isSelected() && p.requires() != null) boxes.get(p.requires()).setSelected(true);
                    if (!cb.isSelected()) {
                        for (Permission q : Permission.values()) {
                            if (q.requires() == p) boxes.get(q).setSelected(false);
                        }
                    }
                });
                grid.add(cb);
            }
            card.add(grid, BorderLayout.CENTER);
            card.setAlignmentX(Component.LEFT_ALIGNMENT);
            card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height));
            groups.add(card);
            groups.add(Box.createVerticalStrut(10));
        }

        JPanel holder = new JPanel(new BorderLayout());
        holder.setOpaque(false);
        holder.setBorder(new EmptyBorder(4, 22, 8, 22));
        holder.add(groups, BorderLayout.NORTH);
        JScrollPane scroll = new JScrollPane(holder);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(24);

        // presets
        Consumer<Set<Permission>> apply = set -> boxes.forEach((k, v) -> v.setSelected(set.contains(k)));
        Btn cashier = Btn.soft("Cashier");
        Btn manager = Btn.soft("Manager");
        Btn all = Btn.soft("Select all");
        Btn none = Btn.soft("Clear all");
        cashier.addActionListener(e -> apply.accept(Permission.cashierPreset()));
        manager.addActionListener(e -> apply.accept(Permission.managerPreset()));
        all.addActionListener(e -> apply.accept(EnumSet.allOf(Permission.class)));
        none.addActionListener(e -> apply.accept(EnumSet.noneOf(Permission.class)));

        JPanel presets = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        presets.setOpaque(false);
        presets.setBorder(new EmptyBorder(14, 22, 6, 22));
        presets.add(lbl("Quick presets:", ui(Font.BOLD, 12), TEXT));
        presets.add(cashier);
        presets.add(manager);
        presets.add(all);
        presets.add(none);

        // footer
        Btn cancel = Btn.soft("Cancel");
        Btn save = Btn.primary("Save Access");
        cancel.addActionListener(e -> d.dispose());
        save.addActionListener(e -> {
            Set<Permission> chosen = EnumSet.noneOf(Permission.class);
            boxes.forEach((k, v) -> { if (v.isSelected()) chosen.add(k); });
            try {
                permDao.save(u.id(), chosen);
                d.dispose();
                loadUsers();
                message("Access saved for " + u.fullName() + " (" + chosen.size()
                        + " permissions). It applies the next time they sign in.", TEAL);
            } catch (RuntimeException ex) {
                showError("Could not save access", ex);
            }
        });

        JPanel foot = new JPanel(new BorderLayout());
        foot.setBackground(Color.WHITE);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(10, 24, 10, 24)));
        foot.add(lbl("Applies the next time this user signs in", ui(Font.PLAIN, 11), new Color(130, 142, 158)),
                BorderLayout.WEST);
        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btns.setOpaque(false);
        btns.add(cancel);
        btns.add(save);
        foot.add(btns, BorderLayout.EAST);

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);
        top.add(head, BorderLayout.NORTH);
        top.add(presets, BorderLayout.CENTER);

        d.add(top, BorderLayout.NORTH);
        d.add(scroll, BorderLayout.CENTER);
        d.add(foot, BorderLayout.SOUTH);
        d.setSize(780, 720);
        d.setMinimumSize(new Dimension(640, 520));
        d.setLocationRelativeTo(this);
        d.setVisible(true);
    }

    // =====================================================================
    //  CREATE / EDIT / PASSWORD / STATUS
    // =====================================================================

    private void createUser() {
        JTextField username = new JTextField();
        JTextField fullName = new JTextField();
        JPasswordField password = new JPasswordField();
        JComboBox<String> role = new JComboBox<>(new String[]{"CASHIER", "ADMIN"});
        JPanel form = formPanel(new String[]{"Username", "Full name", "Temporary password", "Role"},
                new JComponent[]{username, fullName, password, role});
        int choice = JOptionPane.showConfirmDialog(this, form, "Create Prixo Billing user",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) return;

        char[] secret = password.getPassword();
        String selectedRole = String.valueOf(role.getSelectedItem());
        String uname = username.getText().trim();
        try {
            dao.createUser(username.getText(), fullName.getText(), secret, selectedRole);
            loadUsers();
            message("User created successfully", TEAL);
            if (!"ADMIN".equals(selectedRole)) {
                users.stream().filter(x -> x.username().equalsIgnoreCase(uname)).findFirst()
                        .ifPresent(this::openAccess);   // choose what the new user can access
            }
        } catch (IllegalArgumentException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Validation", JOptionPane.WARNING_MESSAGE);
        } catch (SQLException ex) {
            JOptionPane.showMessageDialog(this, "Could not create user. Username may already exist.\n" + ex.getMessage(),
                    "Create user failed", JOptionPane.ERROR_MESSAGE);
        } finally {
            Arrays.fill(secret, '\0');
        }
    }

    private void editUser() {
        UserRecord u = selectedUser();
        if (u == null) return;
        JTextField fullName = new JTextField(u.fullName());
        JComboBox<String> role = new JComboBox<>(new String[]{"ADMIN", "CASHIER"});
        role.setSelectedItem(u.role());
        JPanel form = formPanel(new String[]{"Username (cannot change here)", "Full name", "Role"},
                new JComponent[]{readOnly(u.username()), fullName, role});
        if (JOptionPane.showConfirmDialog(this, form, "Edit user", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION)
            return;
        try {
            dao.updateUser(u.id(), fullName.getText(), String.valueOf(role.getSelectedItem()));
            loadUsers();
            message("User details updated", TEAL);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Update failed", JOptionPane.WARNING_MESSAGE);
        }
    }

    private void resetPassword() {
        UserRecord u = selectedUser();
        if (u == null) return;
        JPasswordField pass = new JPasswordField();
        JPasswordField confirm = new JPasswordField();
        JPanel form = formPanel(new String[]{"New password", "Confirm password"}, new JComponent[]{pass, confirm});
        if (JOptionPane.showConfirmDialog(this, form, "Reset password - " + u.username(),
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        char[] a = pass.getPassword(), b = confirm.getPassword();
        try {
            if (!Arrays.equals(a, b)) throw new IllegalArgumentException("Passwords do not match");
            dao.resetPassword(u.id(), a);
            message("Password reset for " + u.username(), TEAL);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Password reset failed", JOptionPane.WARNING_MESSAGE);
        } finally {
            Arrays.fill(a, '\0');
            Arrays.fill(b, '\0');
        }
    }

    private void toggleStatus() {
        UserRecord u = selectedUser();
        if (u == null) return;
        boolean activate = !u.active();
        if (JOptionPane.showConfirmDialog(this, (activate ? "Activate " : "Deactivate ") + u.username() + "?",
                "Confirm status change", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try {
            dao.setActive(u.id(), activate, UserSession.current().userId());
            loadUsers();
            message("User status updated", TEAL);
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Status update failed", JOptionPane.WARNING_MESSAGE);
        }
    }

    private JPanel formPanel(String[] labels, JComponent[] fields) {
        JPanel p = new JPanel(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(7, 7, 7, 7);
        g.fill = GridBagConstraints.HORIZONTAL;
        for (int i = 0; i < labels.length; i++) {
            g.gridx = 0; g.gridy = i; g.weightx = 0;
            JLabel l = new JLabel(labels[i]);
            l.setFont(ui(Font.BOLD, 12));
            p.add(l, g);
            g.gridx = 1; g.weightx = 1;
            fields[i].setFont(ui(Font.PLAIN, 14));
            fields[i].setPreferredSize(new Dimension(260, 34));
            p.add(fields[i], g);
        }
        return p;
    }

    private JTextField readOnly(String value) {
        JTextField f = new JTextField(value);
        f.setEditable(false);
        return f;
    }

    private void showError(String message, Exception ex) {
        ex.printStackTrace();
        this.message(message, RED);
        JOptionPane.showMessageDialog(this, message + ": " + ex.getMessage(), "Prixo Billing", JOptionPane.ERROR_MESSAGE);
    }
}