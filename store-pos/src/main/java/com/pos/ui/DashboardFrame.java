package com.pos.ui;

import com.pos.dao.DashboardStatsDao;
import com.pos.dao.DashboardDrilldownDao;
import com.pos.dao.InvoiceReportDao;
import com.pos.dao.InvoiceReportDao.InvoiceRow;
import com.pos.dao.ProductDao;
import com.pos.model.Product;
import com.pos.security.UserSession;
import com.pos.security.Permission;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import javax.swing.table.DefaultTableCellRenderer;
import javax.swing.table.DefaultTableModel;
import javax.swing.table.JTableHeader;
import javax.swing.table.TableRowSorter;
import java.awt.*;
import java.awt.event.*;
import java.awt.geom.RoundRectangle2D;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.text.NumberFormat;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import javax.swing.plaf.basic.BasicButtonUI;
import com.pos.dao.BuddyEngine;

public class DashboardFrame extends JFrame {

    private static final Color NAVY  = new Color(15, 29, 49);
    private static final Color NAVY2 = new Color(24, 43, 68);
    private static final Color TEAL  = new Color(0, 150, 143);
    private static final Color BG    = new Color(244, 247, 251);
    private static final Color TEXT  = new Color(34, 48, 68);
    private static final Color MUTED = new Color(113, 129, 149);
    private static final Color LINE  = new Color(229, 235, 242);

    private final UserSession user = UserSession.current();
    private JPanel dashboardPanel;
    private DashboardStatsDao.Snapshot lastSnapshot;
    
    private JDialog chatDialog;
    private final BuddyEngine buddyEngine = new BuddyEngine();

    public DashboardFrame() {
       super("Prixo Billing | Dashboard");

        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1320, 850);
        setMinimumSize(new Dimension(1120, 740));
        setLocationRelativeTo(null);

        getContentPane().setBackground(BG);
        setLayout(new BorderLayout());

        add(sidebar(), BorderLayout.WEST);
        dashboardPanel = mainContent();
        add(dashboardPanel, BorderLayout.CENTER);
    }

    // =====================================================================
    //  SMALL HELPERS
    // =====================================================================

    private static Font ui(int style, int size) {
        return new Font("Segoe UI", style, size);
    }

    /** Picks a font that can really draw the glyph (avoids the box character). */
    private static Font font(String glyph, int style, int size) {
        for (String name : new String[]{"Segoe UI Symbol", "Segoe UI", "Dialog"}) {
            Font f = new Font(name, style, size);
            if (glyph == null || f.canDisplayUpTo(glyph) == -1) return f;
        }
        return new Font("Dialog", style, size);
    }

    private static JLabel lbl(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static JLabel glyphLabel(String glyph, Color color, int size) {
        JLabel l = new JLabel(glyph, SwingConstants.CENTER);
        l.setForeground(color);
        l.setFont(font(glyph, Font.BOLD, size));
        l.setPreferredSize(new Dimension(24, 22));
        return l;
    }

    // =====================================================================
    //  REUSABLE COMPONENTS
    // =====================================================================

    /** Left aligned, never stretches vertically. Fixes BoxLayout misalignment. */
    private static class Block extends JPanel {
        Block() { this(new FlowLayout()); }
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

    /** Scroll content that follows the viewport width (no clipping / no shifting). */
    private static class ScrollablePanel extends JPanel implements Scrollable {
        private final boolean fillHeight;
        ScrollablePanel(boolean fillHeight) { this.fillHeight = fillHeight; }

        public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 18; }
        public int getScrollableBlockIncrement(Rectangle r, int o, int d) {
            return o == SwingConstants.VERTICAL ? r.height - 40 : r.width - 40;
        }
        public boolean getScrollableTracksViewportWidth() { return true; }
        public boolean getScrollableTracksViewportHeight() {
            if (!fillHeight) return false;
            Container p = getParent();
            return p instanceof JViewport && ((JViewport) p).getHeight() > getPreferredSize().height;
        }
    }

    private static class RoundedPanel extends Block {
        private final int radius;
        private final Color fill;
        private Color borderColor = new Color(224, 231, 239);
        private Color hoverBorder;
        private boolean shadow = true;
        private boolean hover;

        RoundedPanel(int radius, Color fill) {
            super();
            this.radius = radius;
            this.fill = fill;
        }

        RoundedPanel flat() {
            shadow = false;
            borderColor = new Color(0, 0, 0, 0);
            return this;
        }

        void makeClickable(Color accent, Runnable action) {
            hoverBorder = accent;
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseReleased(MouseEvent e) {
                    if (contains(e.getPoint())) action.run();
                }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = shadow ? getWidth() - 3 : getWidth() - 1;
            int h = shadow ? getHeight() - 4 : getHeight() - 1;

            if (shadow) {
                g2.setColor(new Color(15, 29, 49, hover ? 22 : 10));
                g2.fillRoundRect(1, 3, w, h, radius, radius);
            }
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, w, h, radius, radius);
            g2.setColor(hover && hoverBorder != null ? hoverBorder : borderColor);
            g2.drawRoundRect(0, 0, w, h, radius, radius);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static class GradientPanel extends Block {
        GradientPanel() { super(new BorderLayout(18, 0)); }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            g2.setPaint(new GradientPaint(0, 0, new Color(14, 38, 64), w, h, new Color(0, 128, 130)));
            g2.fillRoundRect(0, 0, w, h, 22, 22);
            g2.setClip(new RoundRectangle2D.Float(0, 0, w, h, 22, 22));
            g2.setColor(new Color(255, 255, 255, 18));
            g2.fillOval(w - 190, -70, 250, 250);
            g2.setColor(new Color(255, 255, 255, 12));
            g2.fillOval(w - 330, 50, 200, 200);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static class PillButton extends JButton {
        private final Color bg, hoverBg;
        private boolean hover;

        PillButton(String text, Color bg, Color fg, Color hoverBg) {
            super(text);
            this.bg = bg;
            this.hoverBg = hoverBg;
            setContentAreaFilled(false);
            setFocusPainted(false);
            setBorderPainted(false);
            setFocusable(false);
            setOpaque(false);
            setForeground(fg);
            setFont(ui(Font.BOLD, 12));
            setBorder(new EmptyBorder(10, 18, 10, 18));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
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

    private static class Chevron extends JComponent {
        private boolean open;
        Chevron(boolean open) {
            this.open = open;
            setPreferredSize(new Dimension(16, 16));
        }
        void setOpen(boolean open) { this.open = open; repaint(); }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setStroke(new BasicStroke(1.8f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g2.setColor(new Color(145, 166, 188));
            int cx = getWidth() / 2, cy = getHeight() / 2;
            if (open) {
                g2.drawLine(cx - 4, cy - 2, cx, cy + 2);
                g2.drawLine(cx, cy + 2, cx + 4, cy - 2);
            } else {
                g2.drawLine(cx - 2, cy - 4, cx + 2, cy);
                g2.drawLine(cx + 2, cy, cx - 2, cy + 4);
            }
            g2.dispose();
        }
    }

    private static class Avatar extends JComponent {
        private final String text;
        Avatar(String text) {
            this.text = text;
            Dimension d = new Dimension(40, 40);
            setPreferredSize(d);
            setMinimumSize(d);
            setMaximumSize(d);
        }
        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g2.setPaint(new GradientPaint(0, 0, new Color(0, 170, 160), getWidth(), getHeight(), new Color(45, 90, 140)));
            g2.fillOval(0, 0, getWidth() - 1, getHeight() - 1);
            g2.setColor(Color.WHITE);
            g2.setFont(ui(Font.BOLD, 14));
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(text, (getWidth() - fm.stringWidth(text)) / 2,
                    (getHeight() - fm.getHeight()) / 2 + fm.getAscent());
            g2.dispose();
        }
    }

    /** Sidebar row: used for nav items AND collapsible section headers. */
    private static class NavItem extends Block {
        private boolean hover;
        private final boolean active;

        NavItem(String icon, String text, boolean active, boolean header, Chevron chevron, Runnable action) {
            super(new BorderLayout(10, 0));
            this.active = active;
            setBorder(new EmptyBorder(header ? 10 : 9, 12, header ? 10 : 9, 10));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

            JLabel glyph = glyphLabel(icon,
                    header ? new Color(105, 190, 190)
                           : active ? new Color(95, 220, 205) : new Color(135, 164, 190),
                    header ? 15 : 14);

            JLabel label = new JLabel(text);
            label.setFont(ui(Font.BOLD, header ? 11 : 12));
            label.setForeground(header ? new Color(170, 190, 209)
                    : active ? Color.WHITE : new Color(205, 219, 233));

            add(glyph, BorderLayout.WEST);
            add(label, BorderLayout.CENTER);
            if (chevron != null) add(chevron, BorderLayout.EAST);

            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
                @Override public void mouseReleased(MouseEvent e) {
                    if (contains(e.getPoint())) action.run();
                }
            });
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            if (active) {
                g2.setColor(new Color(31, 65, 91));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
                g2.setColor(new Color(0, 190, 175));
                g2.fillRoundRect(0, 8, 4, getHeight() - 16, 4, 4);
            } else if (hover) {
                g2.setColor(new Color(24, 48, 71));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 10, 10);
            }
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // =====================================================================
    //  SIDEBAR
    // =====================================================================

    private JScrollPane sidebar() {

        ScrollablePanel side = new ScrollablePanel(true);
        side.setOpaque(true);
        side.setBackground(NAVY);
        side.setBorder(new EmptyBorder(22, 14, 16, 14));
        side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));

        // BRAND
        Block brand = new Block(new BorderLayout(10, 0));
        brand.setBorder(new EmptyBorder(0, 4, 0, 0));
ImageIcon logoIcon = new ImageIcon(
    getClass().getResource("/images/prixo-logo.png")
);

Image scaled = logoIcon.getImage()
    .getScaledInstance(44, 44, Image.SCALE_SMOOTH);

JLabel mark = new JLabel(new ImageIcon(scaled));
        mark.setForeground(Color.WHITE);
        mark.setFont(ui(Font.BOLD, 20));
        mark.setPreferredSize(new Dimension(44, 44));

        JLabel logo = new JLabel("Prixo Billing");
        logo.setForeground(Color.WHITE);
        logo.setFont(ui(Font.BOLD, 21));

        JPanel markWrap = new JPanel(new BorderLayout());
        markWrap.setOpaque(false);
        markWrap.add(mark, BorderLayout.CENTER);

        brand.add(markWrap, BorderLayout.WEST);
        brand.add(logo, BorderLayout.CENTER);
        side.add(brand);
        side.add(Box.createVerticalStrut(28));

        // OVERVIEW
        addSidebarLabel(side, "OVERVIEW");
        side.add(new NavItem("⌂", "Dashboard", true, false, null, () -> {}));
        side.add(Box.createVerticalStrut(14));

        addSidebarLabel(side, "MODULES");
        
        
                addModule(side, "▣", "SALES", true,
                new Object[]{"▤", "Sales Billing", Permission.SALES_BILLING, (Runnable) this::openBilling},
                new Object[]{"▧", "Invoice Reports", Permission.INVOICE_REPORTS, (Runnable) this::openInvoiceReports},
                new Object[]{"↩", "Sales Returns", Permission.SALES_RETURNS, (Runnable) this::openSalesReturns});

        addModule(side, "▦", "INVENTORY", false,
                new Object[]{"□", "Products", Permission.PRODUCTS, (Runnable) this::openProducts},
                new Object[]{"▥", "Inventory Masters", Permission.INVENTORY_MASTERS, (Runnable) this::openMasters});

        addModule(side, "↘", "PURCHASES", false,
                new Object[]{"＋", "Purchases", Permission.PURCHASES, (Runnable) this::openPurchases},
                new Object[]{"●", "Supplier Management", Permission.SUPPLIERS, (Runnable) this::openSuppliers});

        addModule(side, "₹", "ACCOUNTS", false,
                new Object[]{"≡", "Ledger Creation", Permission.LEDGERS, (Runnable) this::openLedgers},
                new Object[]{"●", "Customer Management", Permission.CUSTOMERS, (Runnable) this::openCustomers},
                new Object[]{"₹", "Customer Accounts", Permission.ACCOUNTS_VIEW, (Runnable) this::openCustomerAccounts});

        addModule(side, "➜", "DELIVERY", false,
                new Object[]{"▱", "Delivery Challan", Permission.DELIVERY_CHALLAN, (Runnable) this::openDeliveryChallan},
                new Object[]{"▤", "DC Register", Permission.DC_REGISTER, (Runnable) this::openDeliveryChallanRegister});

        addModule(side, "▤", "REPORTS", false,
                new Object[]{"▥", "Reports & Analytics", Permission.REPORTS, (Runnable) this::openReports});

        addModule(side, "⚙", "SETTINGS", false,
                new Object[]{"●", "User Management", "ADMIN", (Runnable) this::openUsers},
                new Object[]{"⚙", "Shop Settings", Permission.SHOP_SETTINGS, (Runnable) this::openShopSettings},
                new Object[]{"●", "Backup & Restore", "ADMIN", (Runnable) this::openBackup});
        
        

//        if (user.isAdmin()) {
//            addSection(side, "▣", "SALES", true,
//                    new String[][]{{"▤", "Sales Billing"}, {"▧", "Invoice Reports"}},
//                    new Runnable[]{this::openBilling, this::openInvoiceReports});
//
//            addSection(side, "▦", "INVENTORY", false,
//                    new String[][]{{"□", "Products"}, {"▥", "Inventory Masters"}},
//                    new Runnable[]{
//                            () -> new ProductFrame().setVisible(true),
//                            () -> new MasterManagementFrame().setVisible(true)});
//
//            addSection(side, "↘", "PURCHASES", false,
//                    new String[][]{{"＋", "Purchases"}, {"●", "Supplier Management"}},
//                    new Runnable[]{
//                            () -> new PurchaseManagementFrame().setVisible(true),
//                            () -> new SupplierFrame().setVisible(true)});
//
//            addSection(side, "₹", "ACCOUNTS", false,
//                    new String[][]{{"≡", "Ledger Creation"}, {"●", "Customer Management"}},
//                    new Runnable[]{
//                            () -> new LedgerFrame().setVisible(true),
//                            () -> new CustomerFrame().setVisible(true)});
//
//            addSection(side, "➜", "DELIVERY", false,
//                    new String[][]{{"▱", "Delivery Challan"}, {"▤", "DC Register"}},
//                    new Runnable[]{this::openDeliveryChallan, this::openDeliveryChallanRegister});
//
//            addSection(side, "▤", "REPORTS", false,
//                    new String[][]{{"▥", "Reports & Analytics"}},
//                    new Runnable[]{this::openReports});
//
//            addSection(side, "⚙", "SETTINGS", false,
//                    new String[][]{{"●", "User Management"}, {"⚙", "Shop Settings"}},
//                    new Runnable[]{
//                            () -> new UserManagementFrame().setVisible(true),
//                            this::openShopSettings});
//            
//                        addSection(side, "₹", "ACCOUNTS", false,
//                    new String[][]{{"≡", "Ledger Creation"}, {"●", "Customer Management"}, {"₹", "Customer Accounts"}},
//                    new Runnable[]{
//                            () -> new LedgerFrame().setVisible(true),
//                            () -> new CustomerFrame().setVisible(true),
//                            () -> AccountsSection.showAll(this, this::refreshDashboard, false)});
//        } else {
//            addSection(side, "▣", "SALES", true,
//                    new String[][]{{"▤", "Sales Billing"}},
//                    new Runnable[]{this::openBilling});
//        }

        side.add(Box.createVerticalGlue());
        side.add(Box.createVerticalStrut(18));

        // PROFILE CARD
        RoundedPanel profile = new RoundedPanel(14, NAVY2).flat();
        profile.setLayout(new BorderLayout(12, 0));
        profile.setBorder(new EmptyBorder(10, 10, 10, 10));

        JPanel avatarWrap = new JPanel(new GridBagLayout());
        avatarWrap.setOpaque(false);
        avatarWrap.add(new Avatar(initials(user.fullName())));

        Block info = new Block();
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));
        info.add(lbl(user.fullName(), ui(Font.BOLD, 13), Color.WHITE));
        info.add(Box.createVerticalStrut(3));
        info.add(lbl(user.role().toUpperCase(), ui(Font.BOLD, 10), new Color(135, 160, 184)));

        JPanel infoWrap = new JPanel(new GridBagLayout());
        infoWrap.setOpaque(false);
        GridBagConstraints gc = new GridBagConstraints();
        gc.anchor = GridBagConstraints.WEST;
        gc.weightx = 1;
        infoWrap.add(info, gc);

        profile.add(avatarWrap, BorderLayout.WEST);
        profile.add(infoWrap, BorderLayout.CENTER);

        side.add(profile);
        side.add(Box.createVerticalStrut(8));
        side.add(new NavItem("⇥", "Sign out", false, false, null, this::logout));

        JScrollPane scroll = new JScrollPane(side);
        scroll.setPreferredSize(new Dimension(264, 0));
        scroll.setBorder(null);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setVerticalScrollBarPolicy(ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(7, 0));
        scroll.getViewport().setBackground(NAVY);
        scroll.setBackground(NAVY);
        return scroll;
    }

    private void addSidebarLabel(JPanel side, String text) {
        JLabel label = lbl(text, ui(Font.BOLD, 10), new Color(119, 151, 177));
        label.setBorder(new EmptyBorder(0, 12, 8, 0));
        side.add(label);
    }

    private void addSection(JPanel side, String icon, String title, boolean expanded,
                            String[][] items, Runnable[] actions) {

        Block group = new Block();
        group.setLayout(new BoxLayout(group, BoxLayout.Y_AXIS));

        Block children = new Block();
        children.setLayout(new BoxLayout(children, BoxLayout.Y_AXIS));
        children.setBorder(BorderFactory.createCompoundBorder(
                new EmptyBorder(0, 22, 4, 0),
                BorderFactory.createMatteBorder(0, 1, 0, 0, new Color(40, 62, 88))));
        for (int i = 0; i < items.length; i++) {
            children.add(new NavItem(items[i][0], items[i][1], false, false, null, actions[i]));
        }
        children.setVisible(expanded);

        Chevron chevron = new Chevron(expanded);
        NavItem header = new NavItem(icon, title, false, true, chevron, () -> {
            boolean show = !children.isVisible();
            children.setVisible(show);
            chevron.setOpen(show);
            group.revalidate();
            side.revalidate();
            side.repaint();
        });

        group.add(header);
        group.add(children);
        side.add(group);
        side.add(Box.createVerticalStrut(2));
    }
    
        private boolean can(Permission p) {
        return user.can(p);
    }

    /** Items: {icon, label, Permission | "ADMIN", Runnable}. Items the user may not use are left out; empty sections vanish. */
    private void addModule(JPanel side, String icon, String title, boolean expanded, Object[]... items) {
        List<String[]> labels = new ArrayList<>();
        List<Runnable> actions = new ArrayList<>();
        for (Object[] it : items) {
            boolean ok = it[2] instanceof Permission p ? can(p) : user.isAdmin();
            if (!ok) continue;
            labels.add(new String[]{(String) it[0], (String) it[1]});
            actions.add((Runnable) it[3]);
        }
        if (labels.isEmpty()) return;
        addSection(side, icon, title, expanded, labels.toArray(new String[0][]), actions.toArray(new Runnable[0]));
    }

    private String initials(String name) {
        if (name == null || name.isBlank()) return "U";
        String[] parts = name.trim().split("\\s+");
        return parts.length > 1
                ? (parts[0].substring(0, 1) + parts[parts.length - 1].substring(0, 1)).toUpperCase()
                : parts[0].substring(0, 1).toUpperCase();
    }

    // =====================================================================
    //  MAIN CONTENT
    // =====================================================================

   
private JPanel mainContent() {

    JPanel outer = new JPanel(new BorderLayout());
    outer.setBackground(BG);

    ScrollablePanel page = new ScrollablePanel(false);
    page.setOpaque(false);
    page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
    page.setBorder(new EmptyBorder(28, 32, 24, 32));

    final LocalDate today = LocalDate.now();
    final LocalDate monday = today.with(
            TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
    final LocalDate monthStart = today.withDayOfMonth(1);

    final boolean figures = can(Permission.DASHBOARD_FIGURES);
    final boolean exporting = can(Permission.EXPORT_EXCEL);
    boolean anything = false;

    // ---------- TOP BAR ----------
    Block top = new Block(new BorderLayout());

    Block greeting = new Block();
    greeting.setLayout(new BoxLayout(greeting, BoxLayout.Y_AXIS));

    greeting.add(lbl(
            "Welcome back, " + user.fullName(),
            ui(Font.BOLD, 28), TEXT));

    greeting.add(Box.createVerticalStrut(6));

    greeting.add(lbl(
            "Here's your business overview for today.",
            ui(Font.PLAIN, 14), MUTED));

    RoundedPanel datePill = new RoundedPanel(14, Color.WHITE);
    datePill.setLayout(new FlowLayout(FlowLayout.CENTER, 10, 6));

    JLabel date = new JLabel(
            today.format(DateTimeFormatter.ofPattern("EEE, dd MMM yyyy")));

    date.setForeground(new Color(75, 93, 115));
    date.setFont(ui(Font.BOLD, 12));
    date.setBorder(new EmptyBorder(0, 6, 0, 0));

    PillButton refresh = new PillButton(
            "↻  Refresh",
            new Color(0, 150, 143, 20),
            TEAL,
            new Color(0, 150, 143, 45));

    refresh.setFont(font("↻", Font.BOLD, 11));
    refresh.setBorder(new EmptyBorder(6, 12, 6, 12));
    refresh.addActionListener(e -> refreshDashboard());

    datePill.add(date);
    datePill.add(refresh);

    if (figures && exporting) {

        PillButton exportAll = new PillButton(
                "Export Excel",
                TEAL,
                Color.WHITE,
                new Color(0, 128, 122));

        exportAll.setFont(ui(Font.BOLD, 11));
        exportAll.setBorder(new EmptyBorder(6, 14, 6, 14));
        exportAll.addActionListener(e -> exportSummary());

        datePill.add(exportAll);
    }

    JPanel pillWrap = new JPanel(
            new FlowLayout(FlowLayout.RIGHT, 0, 2));

    pillWrap.setOpaque(false);
    pillWrap.add(datePill);

    top.add(greeting, BorderLayout.WEST);
    top.add(pillWrap, BorderLayout.EAST);

    page.add(top);
    page.add(Box.createVerticalStrut(22));

    // ---------- BANNER ----------
    GradientPanel banner = new GradientPanel();
    banner.setBorder(new EmptyBorder(24, 28, 24, 28));

    Block bannerText = new Block();
    bannerText.setLayout(new BoxLayout(
            bannerText, BoxLayout.Y_AXIS));

    bannerText.add(lbl(
            "Your store. One smart workspace.",
            ui(Font.BOLD, 21), Color.WHITE));

    bannerText.add(Box.createVerticalStrut(7));

    bannerText.add(lbl(
            "Manage billing, stock, purchases and your daily operations.",
            ui(Font.PLAIN, 13),
            new Color(205, 226, 240)));

    banner.add(bannerText, BorderLayout.CENTER);

    if (can(Permission.SALES_BILLING)) {

        PillButton startBill = new PillButton(
                "Start new bill  →",
                Color.WHITE,
                new Color(8, 90, 95),
                new Color(228, 246, 245));

        startBill.setFont(ui(Font.BOLD, 13));
        startBill.setBorder(new EmptyBorder(12, 22, 12, 22));
        startBill.addActionListener(e -> openBilling());

        JPanel btnWrap = new JPanel(new GridBagLayout());
        btnWrap.setOpaque(false);
        btnWrap.add(startBill);

        banner.add(btnWrap, BorderLayout.EAST);
    }

    page.add(banner);
    page.add(Box.createVerticalStrut(26));

    // ---------- BUSINESS FIGURES ----------
    DashboardStatsDao.Snapshot snapshot = null;

    if (figures) {

        anything = true;

        try {
            snapshot = new DashboardStatsDao().load(LocalDate.now());

        } catch (RuntimeException ex) {

            snapshot = DashboardStatsDao.Snapshot.empty();

            JOptionPane.showMessageDialog(
                    this,
                    "Unable to load dashboard data.\n" + ex.getMessage(),
                    "Dashboard data",
                    JOptionPane.WARNING_MESSAGE);
        }

        lastSnapshot = snapshot;

        page.add(sectionHeading(
                "Business overview",
                "Live figures  |  click any card to see the records"
                        + (exporting ? " and export to Excel" : "")));

        page.add(Box.createVerticalStrut(13));

        Block metrics = new Block(
                new GridLayout(2, 3, 16, 16));

        metrics.add(metric(
                "TODAY'S SALES",
                money(snapshot.today().sales()),
                snapshot.today().billCount() + " bills generated today",
                TEAL,
                "₹",
                () -> showSales("Today's Sales", today, today)));

        metrics.add(metric(
                "THIS WEEK'S SALES",
                money(snapshot.week().sales()),
                snapshot.week().billCount() + " bills · Monday to today",
                new Color(69, 112, 190),
                "W",
                () -> showSales("This Week's Sales", monday, today)));

        metrics.add(metric(
                "THIS MONTH'S SALES",
                money(snapshot.month().sales()),
                snapshot.month().billCount() + " bills · month to date",
                new Color(117, 83, 172),
                "M",
                () -> showSales("This Month's Sales", monthStart, today)));

        metrics.add(metric(
                "TODAY'S PURCHASES",
                money(snapshot.purchaseToday()),
                "Goods received today",
                new Color(201, 126, 44),
                "P",
                this::showPurchases));

        metrics.add(metric(
                "ACTIVE PRODUCTS",
                String.valueOf(snapshot.inventory().productCount()),
                snapshot.inventory().outOfStockCount() + " out of stock",
                new Color(45, 135, 105),
                "SKU",
                this::showProducts));

        metrics.add(metric(
                "LOW STOCK ALERTS",
                String.valueOf(snapshot.inventory().lowStockCount()),
                "At or below minimum stock",
                new Color(220, 147, 45),
                "!",
                this::showLowStock));

        page.add(metrics);
        page.add(Box.createVerticalStrut(26));

    } else {

        lastSnapshot = null;
    }

    // ---------- CUSTOMER ACCOUNTS ----------
    if (can(Permission.ACCOUNTS_VIEW)) {

        anything = true;

        page.add(sectionHeading(
                "Customer accounts",
                "Who owes how much"
                        + (can(Permission.ACCOUNTS_RECEIVE)
                        ? "  |  receive payments and the balance updates instantly"
                        : ""),
                "View all accounts",
                () -> AccountsSection.showAll(
                        this, this::refreshDashboard, false)));

        page.add(Box.createVerticalStrut(12));

        page.add(AccountsSection.build(
                this, this::refreshDashboard));

        page.add(Box.createVerticalStrut(26));
    }

    // ---------- INVENTORY & SALES ACTIVITY ----------
    if (figures && snapshot != null) {

        page.add(sectionHeading(
                "Inventory alerts",
                "Products that reached their configured minimum stock level",
                "View all & Export",
                this::showLowStock));

        page.add(Box.createVerticalStrut(12));

        page.add(buildLowStockPanel(snapshot.lowStock()));

        page.add(Box.createVerticalStrut(24));

        page.add(sectionHeading(
                "Sales activity",
                "Recent invoices and best-selling products this month"));

        page.add(Box.createVerticalStrut(12));

        Block activity = new Block(
                new GridLayout(1, 2, 16, 0));

        activity.add(buildRecentInvoicesPanel(
                snapshot.recentInvoices(), monthStart, today));

        activity.add(buildTopProductsPanel(
                snapshot.topProducts()));

        page.add(activity);
        page.add(Box.createVerticalStrut(16));

        Block byMaster = new Block(new GridLayout(1, 2, 16, 0));
        byMaster.add(buildSalesByPanel("SALES BY GROUP · THIS MONTH", "GROUP", 0, monthStart, today));
        byMaster.add(buildSalesByPanel("SALES BY BRAND · THIS MONTH", "BRAND", 1, monthStart, today));
        page.add(byMaster);
        page.add(Box.createVerticalStrut(26));
    }

    // ---------- QUICK ACCESS ----------
    Color blue = new Color(66, 105, 174);
    Color purple = new Color(117, 83, 172);
    Color green = new Color(45, 135, 105);
    Color orange = new Color(201, 126, 44);

    Block cards = new Block(
            new GridLayout(0, 3, 16, 16));

    addCard(cards,
            Permission.SALES_BILLING,
            "Sales Billing",
            "Create bills, scan items and print receipts",
            "Open billing",
            TEAL,
            "B",
            this::openBilling);

    addCard(cards,
            Permission.INVOICE_REPORTS,
            "Invoice Reports",
            "View invoices, payment status, outstanding balance and sales details",
            "View invoices",
            TEAL,
            "I",
            this::openInvoiceReports);

    addCard(cards,
            Permission.PRODUCTS,
            "Product Management",
            "Add products, update prices and maintain items",
            "Manage products",
            blue,
            "P",
            this::openProducts);

    addCard(cards,
            Permission.INVENTORY_MASTERS,
            "Inventory Masters",
            "Groups, brands, sections, racks and tax rates",
            "Open masters",
            purple,
            "M",
            this::openMasters);

    if (user.isAdmin()) {

        cards.add(actionCard(
                "User Management",
                "Staff accounts, roles and exactly what each user can access",
                "Manage users",
                green,
                "U",
                this::openUsers));
    }

    addCard(cards,
            Permission.PURCHASES,
            "Purchase Management",
            "Purchase orders and supplier goods receiving",
            "Manage purchases",
            orange,
            "P",
            this::openPurchases);

    addCard(cards,
            Permission.LEDGERS,
            "Ledger Creation",
            "Manage customers, suppliers and account balances",
            "Manage ledgers",
            TEAL,
            "L",
            this::openLedgers);

    addCard(cards,
            Permission.CUSTOMERS,
            "Customer Management",
            "Manage customers, contact details and balances",
            "Manage customers",
            purple,
            "C",
            this::openCustomers);

    addCard(cards,
            Permission.ACCOUNTS_VIEW,
            "Customer Accounts",
            "Paid, pending balance and payment history of every customer",
            "Open accounts",
            green,
            "A",
            this::openCustomerAccounts);

    addCard(cards,
            Permission.SUPPLIERS,
            "Supplier Management",
            "Manage suppliers, GSTIN and account balances",
            "Manage suppliers",
            new Color(45, 105, 175),
            "S",
            this::openSuppliers);

    addCard(cards,
            Permission.DELIVERY_CHALLAN,
            "Delivery Challan",
            "Prepare goods for delivery and save a DC draft",
            "Create DC",
            orange,
            "D",
            this::openDeliveryChallan);

    addCard(cards,
            Permission.DC_REGISTER,
            "DC Register",
            "View delivery challans, dispatch, delivery and convert DC into invoice",
            "Manage DC",
            TEAL,
            "R",
            this::openDeliveryChallanRegister);

    addCard(cards,
            Permission.REPORTS,
            "Reports & Analytics",
            "Generate sales, item-wise, payment, GST, purchase, stock and DC reports",
            "Open reports",
            green,
            "A",
            this::openReports);

    addCard(cards,
            Permission.SHOP_SETTINGS,
            "Shop Settings",
            "Update shop name, address, contact details and GSTIN used across documents",
            "Manage shop details",
            blue,
            "S",
            this::openShopSettings);

    if (cards.getComponentCount() > 0) {

        anything = true;

        page.add(sectionHeading(
                "Quick access",
                "Frequently used modules"));

        page.add(Box.createVerticalStrut(13));
        page.add(cards);
        page.add(Box.createVerticalStrut(20));
    }

    // ---------- NO PERMISSION MESSAGE ----------
    if (!anything) {

        page.add(lbl(
                "No modules have been assigned to your account yet.",
                ui(Font.BOLD, 16),
                TEXT));

        page.add(Box.createVerticalStrut(6));

        page.add(lbl(
                "Please ask your administrator to give you access.",
                ui(Font.PLAIN, 13),
                MUTED));

        page.add(Box.createVerticalStrut(20));
    }

    // ---------- FOOTER ----------
    page.add(lbl(
            "Prixo Billing  •  Retail management workspace",
            ui(Font.PLAIN, 11),
            new Color(148, 160, 176)));

    // ---------- SCROLL PANE ----------
    JScrollPane scroll = new JScrollPane(page);

    scroll.setBorder(null);
    scroll.setOpaque(false);
    scroll.getViewport().setOpaque(false);

    scroll.setHorizontalScrollBarPolicy(
            ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);

    scroll.getVerticalScrollBar().setUnitIncrement(18);
    scroll.getVerticalScrollBar().setPreferredSize(
            new Dimension(10, 0));

    outer.add(scroll, BorderLayout.CENTER);

    // =====================================================
    // PRIXO BILLING CHAT BUTTON
    // =====================================================

    JPanel chatBar = new JPanel(
            new FlowLayout(FlowLayout.RIGHT, 22, 12));

    chatBar.setOpaque(true);
    chatBar.setBackground(BG);

    JButton chatButton = new JButton("Chat with Prixo");

    // ---------- RABBIT IMAGE ----------
    java.net.URL rabbitUrl =
            getClass().getResource("/images/prixo-logo.png");

    if (rabbitUrl != null) {

        ImageIcon originalIcon = new ImageIcon(rabbitUrl);

        Image rabbitImage = originalIcon.getImage()
                .getScaledInstance(
                        26,
                        26,
                        Image.SCALE_SMOOTH);

        chatButton.setIcon(new ImageIcon(rabbitImage));
        chatButton.setIconTextGap(10);

    } else {

        // Fallback if image is missing
        chatButton.setText("Chat with Prixo");
    }

    // ---------- BUTTON DESIGN ----------
    chatButton.setFont(ui(Font.BOLD, 14));
    chatButton.setForeground(Color.WHITE);
    chatButton.setBackground(TEAL);

    chatButton.setOpaque(true);
    chatButton.setContentAreaFilled(true);
    chatButton.setFocusPainted(false);
    chatButton.setBorderPainted(false);
    chatButton.setRolloverEnabled(false);

    chatButton.setCursor(
            Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

    chatButton.setBorder(
            new EmptyBorder(13, 22, 13, 22));

    // Prevent default gray pressed effect
    chatButton.setUI(
            new javax.swing.plaf.basic.BasicButtonUI() {

        @Override
        protected void paintButtonPressed(
                Graphics g, AbstractButton b) {
            // Keep teal theme while clicking
        }
    });

    // ---------- HOVER EFFECT ----------
    chatButton.addMouseListener(new MouseAdapter() {

        @Override
        public void mouseEntered(MouseEvent e) {
            chatButton.setBackground(
                    new Color(0, 125, 120));
        }

        @Override
        public void mouseExited(MouseEvent e) {
            chatButton.setBackground(TEAL);
        }
    });

    // ---------- OPEN CHATBOT ----------
    chatButton.addActionListener(e -> openBuddyChat());

    // IMPORTANT: Add button to chat bar
    chatBar.add(chatButton);

    // Add chat bar to dashboard bottom
    outer.add(chatBar, BorderLayout.SOUTH);

    return outer;
}


    private void addCard(Block cards, Permission p, String title, String desc, String cta,
                         Color accent, String letter, Runnable action) {
        if (can(p)) cards.add(actionCard(title, desc, cta, accent, letter, action));
    }

    private String money(BigDecimal amount) {
        NumberFormat format = NumberFormat.getNumberInstance(new Locale("en", "IN"));
        format.setMinimumFractionDigits(2);
        format.setMaximumFractionDigits(2);
        return "₹ " + format.format(amount == null ? BigDecimal.ZERO : amount);
    }

    // =====================================================================
    //  SECTIONS / CARDS
    // =====================================================================

    private JPanel sectionHeading(String title, String hint) {
        return sectionHeading(title, hint, null, null);
    }

    private JPanel sectionHeading(String title, String hint, String linkText, Runnable linkAction) {
        Block p = new Block(new BorderLayout());
        Block labels = new Block();
        labels.setLayout(new BoxLayout(labels, BoxLayout.Y_AXIS));
        labels.add(lbl(title, ui(Font.BOLD, 17), TEXT));
        labels.add(Box.createVerticalStrut(3));
        labels.add(lbl(hint, ui(Font.PLAIN, 12), MUTED));
        p.add(labels, BorderLayout.WEST);
        if (linkText != null) p.add(linkButton(linkText, linkAction), BorderLayout.EAST);
        return p;
    }

    private JPanel linkButton(String text, Runnable action) {
        PillButton link = new PillButton(text, new Color(0, 150, 143, 20), TEAL, new Color(0, 150, 143, 45));
        link.setFont(ui(Font.BOLD, 11));
        link.setBorder(new EmptyBorder(7, 14, 7, 14));
        link.addActionListener(e -> action.run());
        JPanel wrap = new JPanel(new GridBagLayout());
        wrap.setOpaque(false);
        wrap.add(link);
        return wrap;
    }

    private JPanel panelHead(String title, String linkText, Runnable action) {
        JPanel head = new JPanel(new BorderLayout());
        head.setOpaque(false);
        head.add(lbl(title, ui(Font.BOLD, 10), MUTED), BorderLayout.WEST);
        head.add(linkButton(linkText, action), BorderLayout.EAST);
        return head;
    }

    private JPanel iconBox(String symbol, Color accent, int size) {
        RoundedPanel icon = new RoundedPanel(12,
                new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 28)).flat();
        icon.setLayout(new GridBagLayout());
        Dimension d = new Dimension(size, size);
        icon.setPreferredSize(d);
        icon.setMinimumSize(d);
        icon.setMaximumSize(d);

        JLabel glyph = new JLabel(symbol, SwingConstants.CENTER);
        glyph.setForeground(accent);
        glyph.setFont(font(symbol, Font.BOLD, symbol.length() > 1 ? 11 : 16));
        icon.add(glyph);
        return icon;
    }

    private JPanel metric(String title, String value, String description, Color accent, String symbol,
                          Runnable onClick) {
        RoundedPanel card = new RoundedPanel(16, Color.WHITE);
        card.setLayout(new BorderLayout(0, 10));
        card.setBorder(new EmptyBorder(16, 18, 16, 18));

        JPanel headRow = new JPanel(new BorderLayout());
        headRow.setOpaque(false);
        headRow.add(lbl(title, ui(Font.BOLD, 10), MUTED), BorderLayout.WEST);
        headRow.add(iconBox(symbol, accent, 38), BorderLayout.EAST);

        Block texts = new Block();
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(lbl(value, ui(Font.BOLD, 24), TEXT));
        texts.add(Box.createVerticalStrut(5));
        texts.add(lbl(description, ui(Font.PLAIN, 11), new Color(148, 160, 176)));
        texts.add(Box.createVerticalStrut(8));
        texts.add(lbl("View details & export  →", ui(Font.BOLD, 11), accent));

        card.add(headRow, BorderLayout.NORTH);
        card.add(texts, BorderLayout.CENTER);
        card.makeClickable(accent, onClick);
        return card;
    }

    private JPanel actionCard(String title, String desc, String cta,
                              Color accent, String letter, Runnable action) {

        RoundedPanel card = new RoundedPanel(16, Color.WHITE);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(new EmptyBorder(18, 18, 20, 18));

        JPanel badge = iconBox(letter, accent, 44);
        badge.setAlignmentX(Component.LEFT_ALIGNMENT);

        JLabel description = new JLabel("<html><div style='width:190px'>" + desc + "</div></html>");
        description.setForeground(MUTED);
        description.setFont(ui(Font.PLAIN, 12));
        description.setAlignmentX(Component.LEFT_ALIGNMENT);

        card.add(badge);
        card.add(Box.createVerticalStrut(14));
        card.add(lbl(title, ui(Font.BOLD, 15), TEXT));
        card.add(Box.createVerticalStrut(6));
        card.add(description);
        card.add(Box.createVerticalStrut(14));
        card.add(lbl(cta + "  →", ui(Font.BOLD, 12), accent));

        card.makeClickable(accent, action);
        return card;
    }

    // =====================================================================
    //  TABLE PANELS
    // =====================================================================

    private JPanel buildLowStockPanel(java.util.List<DashboardStatsDao.LowStockRow> rows) {
        RoundedPanel panel = new RoundedPanel(16, Color.WHITE);
        panel.setLayout(new BorderLayout());
        panel.setBorder(new EmptyBorder(12, 14, 14, 14));

        if (rows.isEmpty()) {
            JLabel ok = new JLabel("●  All products are above their minimum stock level.");
            ok.setForeground(new Color(45, 135, 105));
            ok.setFont(ui(Font.BOLD, 13));
            ok.setBorder(new EmptyBorder(12, 6, 12, 6));
            panel.add(ok, BorderLayout.CENTER);
            return panel;
        }

        Object[][] data = new Object[rows.size()][4];
        for (int i = 0; i < rows.size(); i++) {
            DashboardStatsDao.LowStockRow row = rows.get(i);
            data[i][0] = row.productName();
            data[i][1] = row.stock() + " " + row.unit();
            data[i][2] = row.minimumStock() + " " + row.unit();
            data[i][3] = row.stock().compareTo(BigDecimal.ZERO) <= 0 ? "OUT OF STOCK" : "LOW STOCK";
        }
        panel.add(tableView(new String[]{"PRODUCT", "AVAILABLE", "MINIMUM", "STATUS"}, data, 1, 2), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildRecentInvoicesPanel(java.util.List<DashboardStatsDao.RecentInvoice> rows,
                                            LocalDate monthStart, LocalDate today) {
        RoundedPanel panel = new RoundedPanel(16, Color.WHITE);
        panel.setLayout(new BorderLayout(0, 10));
        panel.setBorder(new EmptyBorder(12, 14, 16, 14));
        panel.add(panelHead("RECENT INVOICES", "View all & Export",
                () -> showSales("Invoices - This Month", monthStart, today)), BorderLayout.NORTH);

        if (rows.isEmpty()) {
            panel.add(emptyLabel("No invoices found yet."), BorderLayout.CENTER);
            return panel;
        }
        Object[][] data = new Object[rows.size()][3];
        DateTimeFormatter dtf = DateTimeFormatter.ofPattern("dd MMM, hh:mm a");
        for (int i = 0; i < rows.size(); i++) {
            DashboardStatsDao.RecentInvoice row = rows.get(i);
            data[i][0] = row.invoiceNo();
            data[i][1] = Instant.ofEpochMilli(row.createdAt())
                    .atZone(ZoneId.systemDefault()).format(dtf);
            data[i][2] = money(row.total());
        }
        panel.add(tableView(new String[]{"INVOICE", "DATE", "TOTAL"}, data, 2), BorderLayout.CENTER);
        return panel;
    }

    private JPanel buildTopProductsPanel(java.util.List<DashboardStatsDao.TopProduct> rows) {
        RoundedPanel panel = new RoundedPanel(16, Color.WHITE);
        panel.setLayout(new BorderLayout(0, 10));
        panel.setBorder(new EmptyBorder(12, 14, 16, 14));
        panel.add(panelHead("TOP SELLING PRODUCTS · THIS MONTH", "View all & Export",
                this::showTopProducts), BorderLayout.NORTH);

        if (rows.isEmpty()) {
            panel.add(emptyLabel("No product sales recorded this month."), BorderLayout.CENTER);
            return panel;
        }
        Object[][] data = new Object[rows.size()][3];
        for (int i = 0; i < rows.size(); i++) {
            DashboardStatsDao.TopProduct row = rows.get(i);
            data[i][0] = row.productName();
            data[i][1] = row.quantity().stripTrailingZeros().toPlainString();
            data[i][2] = money(row.sales());
        }
        panel.add(tableView(new String[]{"PRODUCT", "QTY SOLD", "SALES"}, data, 1, 2), BorderLayout.CENTER);
        return panel;
    }

    /** column: 0 = group, 1 = brand in the Group / Brand Sales report. */
    private JPanel buildSalesByPanel(String title, String heading, int column, LocalDate from, LocalDate to) {
        RoundedPanel panel = new RoundedPanel(16, Color.WHITE);
        panel.setLayout(new BorderLayout(0, 10));
        panel.setBorder(new EmptyBorder(12, 14, 16, 14));
        panel.add(panelHead(title, "Open reports", this::openReports), BorderLayout.NORTH);

        java.util.Map<String, java.math.BigDecimal> totals = new java.util.HashMap<>();
        try {
            var report = new com.pos.dao.ReportsDao().load(
                    com.pos.dao.ReportsDao.ReportType.GROUP_BRAND_SALES, from, to);
            for (Object[] row : report.rows()) {
                totals.merge(String.valueOf(row[column]),
                        new java.math.BigDecimal(String.valueOf(row[4])), java.math.BigDecimal::add);
            }
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            panel.add(emptyLabel("Could not load sales figures."), BorderLayout.CENTER);
            return panel;
        }
        if (totals.isEmpty()) {
            panel.add(emptyLabel("No sales recorded this month."), BorderLayout.CENTER);
            return panel;
        }
        var sorted = new java.util.ArrayList<>(totals.entrySet());
        sorted.sort((a, b) -> b.getValue().compareTo(a.getValue()));
        Object[][] data = new Object[Math.min(8, sorted.size())][2];
        for (int i = 0; i < data.length; i++) {
            data[i][0] = sorted.get(i).getKey();
            data[i][1] = money(sorted.get(i).getValue());
        }
        panel.add(tableView(new String[]{heading, "SALES"}, data, 1), BorderLayout.CENTER);
        return panel;
    }

    private JLabel emptyLabel(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(MUTED);
        label.setFont(ui(Font.PLAIN, 12));
        label.setBorder(new EmptyBorder(14, 4, 14, 4));
        return label;
    }

    /** Header + table without inner scrollbars; right-aligned numeric columns. */
    private JPanel tableView(String[] columns, Object[][] data, int... rightCols) {
        DefaultTableModel model = new DefaultTableModel(data, columns) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        JTable table = new JTable(model);
        table.setRowHeight(34);
        table.setShowVerticalLines(false);
        table.setShowHorizontalLines(true);
        table.setGridColor(LINE);
        table.setIntercellSpacing(new Dimension(0, 1));
        table.setFocusable(false);
        table.setRowSelectionAllowed(false);
        table.setBackground(Color.WHITE);
        table.setDefaultRenderer(Object.class, new CellRenderer(false, rightCols));

        JTableHeader header = table.getTableHeader();
        header.setReorderingAllowed(false);
        header.setResizingAllowed(false);
        header.setDefaultRenderer(new CellRenderer(true, rightCols));
        header.setPreferredSize(new Dimension(0, 32));

        Block wrap = new Block(new BorderLayout());
        wrap.add(header, BorderLayout.NORTH);
        wrap.add(table, BorderLayout.CENTER);
        return wrap;
    }

    private static class CellRenderer extends DefaultTableCellRenderer {
        private final boolean header;
        private final int[] rightCols;

        CellRenderer(boolean header, int[] rightCols) {
            this.header = header;
            this.rightCols = rightCols;
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object value, boolean sel,
                                                       boolean focus, int row, int col) {
            super.getTableCellRendererComponent(t, value, false, false, row, col);
            boolean right = false;
            for (int c : rightCols) if (c == col) right = true;
            setHorizontalAlignment(right ? SwingConstants.RIGHT : SwingConstants.LEFT);
            setBorder(new EmptyBorder(0, 10, 0, 10));

            if (header) {
                setBackground(new Color(247, 249, 252));
                setForeground(MUTED);
                setFont(ui(Font.BOLD, 10));
            } else {
                setBackground(Color.WHITE);
                setForeground(TEXT);
                setFont(ui(Font.PLAIN, 12));
                String s = String.valueOf(value);
                if ("OUT OF STOCK".equals(s)) {
                    setForeground(new Color(200, 60, 60));
                    setFont(ui(Font.BOLD, 11));
                } else if ("LOW STOCK".equals(s)) {
                    setForeground(new Color(205, 130, 20));
                    setFont(ui(Font.BOLD, 11));
                }
            }
            return this;
        }
    }

    private void refreshDashboard() {
        if (dashboardPanel == null) return;
        remove(dashboardPanel);
        dashboardPanel = mainContent();
        add(dashboardPanel, BorderLayout.CENTER);
        revalidate();
        repaint();
    }
    
    
    // =====================================================================
    // PRIXO BILLING - FLOATING CHATBOT
    // =====================================================================

   
private void openBuddyChat() {

    if (chatDialog != null && chatDialog.isDisplayable()) {
        chatDialog.setVisible(true);
        chatDialog.toFront();
        return;
    }

    chatDialog = new JDialog(this, "Prixo Billing Assistant", false);
    chatDialog.setSize(410, 580);
    chatDialog.setMinimumSize(new Dimension(360, 480));
    chatDialog.setLayout(new BorderLayout());
    chatDialog.getContentPane().setBackground(Color.WHITE);

    // ================= HEADER =================
    JPanel header = new JPanel(new BorderLayout(12, 0));
    header.setBackground(NAVY);
    header.setBorder(new EmptyBorder(14, 16, 14, 16));

    // RABBIT MASCOT IMAGE
    JLabel rabbitLabel;

    java.net.URL rabbitUrl =
            getClass().getResource("/images/prixo-logo.png");

    if (rabbitUrl != null) {

        ImageIcon originalIcon = new ImageIcon(rabbitUrl);

        Image rabbitImage = originalIcon.getImage()
                .getScaledInstance(48, 48, Image.SCALE_SMOOTH);

        rabbitLabel = new JLabel(new ImageIcon(rabbitImage));

    } else {

        // Fallback if image is not found
        rabbitLabel = new JLabel("P");
        rabbitLabel.setFont(ui(Font.PLAIN, 35));
        rabbitLabel.setForeground(Color.WHITE);
    }

    rabbitLabel.setPreferredSize(new Dimension(50, 50));
    rabbitLabel.setHorizontalAlignment(SwingConstants.CENTER);

    // HEADER TEXT
    JPanel headerText = new JPanel();
    headerText.setOpaque(false);
    headerText.setLayout(new BoxLayout(headerText, BoxLayout.Y_AXIS));

    JLabel title = lbl(
            "Prixo Billing",
            ui(Font.BOLD, 19),
            Color.WHITE
    );

    JLabel status = lbl(
            "●  Online Assistant",
            ui(Font.PLAIN, 11),
            new Color(105, 220, 185)
    );

    headerText.add(title);
    headerText.add(Box.createVerticalStrut(5));
    headerText.add(status);

    // CLOSE BUTTON
    JButton close = new JButton("×");
    close.setFont(ui(Font.BOLD, 24));
    close.setForeground(Color.WHITE);
    close.setBackground(NAVY);
    close.setOpaque(true);
    close.setContentAreaFilled(true);
    close.setBorderPainted(false);
    close.setFocusPainted(false);
    close.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

    close.addActionListener(e -> chatDialog.dispose());

    // HEADER LAYOUT
    header.add(rabbitLabel, BorderLayout.WEST);
    header.add(headerText, BorderLayout.CENTER);
    header.add(close, BorderLayout.EAST);

    // ================= CHAT AREA =================
    JTextArea chatArea = new JTextArea();
    chatArea.setEditable(false);
    chatArea.setLineWrap(true);
    chatArea.setWrapStyleWord(true);
    chatArea.setFont(ui(Font.PLAIN, 13));
    chatArea.setForeground(TEXT);
    chatArea.setBackground(new Color(247, 249, 252));
    chatArea.setBorder(new EmptyBorder(15, 15, 15, 15));

    JScrollPane chatScroll = new JScrollPane(chatArea);
    chatScroll.setBorder(null);
    chatScroll.getVerticalScrollBar().setUnitIncrement(18);

    // ================= INPUT AREA =================
    JPanel inputPanel = new JPanel(new BorderLayout(8, 0));
    inputPanel.setBackground(Color.WHITE);
    inputPanel.setBorder(new EmptyBorder(12, 12, 12, 12));

    JTextField messageField = new JTextField();
    messageField.setFont(ui(Font.PLAIN, 13));

    messageField.setBorder(BorderFactory.createCompoundBorder(
            BorderFactory.createLineBorder(LINE, 1),
            new EmptyBorder(11, 10, 11, 10)
    ));

    messageField.setToolTipText("Type your message here...");

    JButton sendButton = new JButton("Send");
    sendButton.setFont(ui(Font.BOLD, 12));
    sendButton.setForeground(Color.WHITE);
    sendButton.setBackground(TEAL);
    sendButton.setOpaque(true);
    sendButton.setContentAreaFilled(true);
    sendButton.setFocusPainted(false);
    sendButton.setBorderPainted(false);
    sendButton.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    sendButton.setBorder(new EmptyBorder(11, 18, 11, 18));

    // Prevent gray pressed effect
    sendButton.setUI(new javax.swing.plaf.basic.BasicButtonUI() {
        @Override
        protected void paintButtonPressed(Graphics g, AbstractButton b) {
            // Keep original teal color
        }
    });

    inputPanel.add(messageField, BorderLayout.CENTER);
    inputPanel.add(sendButton, BorderLayout.EAST);

    // ================= MAIN CONTENT =================
    JPanel center = new JPanel(new BorderLayout());
    center.add(chatScroll, BorderLayout.CENTER);
    center.add(inputPanel, BorderLayout.SOUTH);

    chatDialog.add(header, BorderLayout.NORTH);
    chatDialog.add(center, BorderLayout.CENTER);

    // ================= INITIAL MESSAGE =================
    appendBuddyMessage(chatArea,
            "Hello " + user.fullName() + "! 👋\n\n"
            + "I'm your Prixo Billing assistant.\n\n"
            + "You can ask me:\n"
            + "• Today's sales\n"
            + "• Weekly sales\n"
            + "• Monthly sales\n"
            + "• Today's purchases\n"
            + "• Low stock products\n"
            + "• Top selling products\n"
            + "• Active products\n\n"
            + "How can I help you today?");

    // ================= SEND MESSAGE =================
    Runnable sendMessage = () -> {

        String question = messageField.getText().trim();

        if (question.isEmpty()) {
            return;
        }

        appendUserMessage(chatArea, question);

        messageField.setText("");

        String answer = getBuddyResponse(question);

        appendBuddyMessage(chatArea, answer);
    };

    sendButton.addActionListener(e -> sendMessage.run());

    messageField.addActionListener(e -> sendMessage.run());

    // ESC TO CLOSE
    chatDialog.getRootPane().registerKeyboardAction(
            e -> chatDialog.dispose(),
            KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0),
            JComponent.WHEN_IN_FOCUSED_WINDOW
    );

    chatDialog.setLocationRelativeTo(this);
    chatDialog.setVisible(true);

    messageField.requestFocusInWindow();
}


    // =====================================================================
    // CHAT MESSAGE DESIGN
    // =====================================================================

    private void appendUserMessage(JTextArea area, String message) {

        area.append("\n\nYOU:\n");
        area.append(message);
        area.append("\n");
        area.setCaretPosition(area.getDocument().getLength());
    }

    private void appendBuddyMessage(JTextArea area, String message) {

        area.append("\n\nPRIXO:\n");
        area.append(message);
        area.append("\n");
        area.setCaretPosition(area.getDocument().getLength());
    }

    // =====================================================================
    // BUDDY RESPONSE ENGINE
    // =====================================================================

    private String getBuddyResponse(String question) {

        String q = question.toLowerCase(Locale.ROOT).trim();
        
        // NEW SMART BUDDY ENGINE
String smartAnswer = buddyEngine.answer(question, user);

if (smartAnswer != null) {
    return smartAnswer;
}

        if (q.matches(".*\\b(hi|hello|hey|vanakkam)\\b.*")) {
            return "Hello buddy! 😊\n\n"
                    + "Welcome to Prixo Billing!\n"
                    + "What business information do you need?";
        }

        if (q.contains("help") || q.contains("what can you do")) {
            return "I'm here to help you with your shop operations.\n\n"
                    + "Try these questions:\n"
                    + "1. Today's sales\n"
                    + "2. Weekly sales\n"
                    + "3. Monthly sales\n"
                    + "4. Today's purchases\n"
                    + "5. Low stock products\n"
                    + "6. Top selling products\n"
                    + "7. Active products";
        }

        if (!can(Permission.DASHBOARD_FIGURES)) {
            return "Sorry buddy! 🔒\n\n"
                    + "Your account does not have permission to view dashboard business figures.\n"
                    + "Please contact your administrator.";
        }

        DashboardStatsDao.Snapshot s = lastSnapshot;

        if (s == null) {
            try {
                s = new DashboardStatsDao().load(LocalDate.now());
                lastSnapshot = s;
            } catch (Exception ex) {
                return "Sorry buddy! I couldn't load the dashboard data.\n\n"
                        + ex.getMessage();
            }
        }

        // TODAY'S SALES
        if (q.contains("today") && q.contains("sale")) {

            return "📊 TODAY'S SALES\n\n"
                    + "Date: " + LocalDate.now() + "\n"
                    + "Total Sales: " + money(s.today().sales()) + "\n"
                    + "Bills Generated: " + s.today().billCount() + "\n\n"
                    + "Keep growing your business! 🚀";
        }

        // WEEKLY SALES
        if ((q.contains("week") || q.contains("weekly"))
                && q.contains("sale")) {

            return "📊 THIS WEEK'S SALES\n\n"
                    + "Total Sales: " + money(s.week().sales()) + "\n"
                    + "Bills Generated: " + s.week().billCount() + "\n"
                    + "Period: Monday to Today\n\n"
                    + "You can open the weekly sales card for invoice details.";
        }

        // MONTHLY SALES
        if ((q.contains("month") || q.contains("monthly"))
                && q.contains("sale")) {

            return "📊 THIS MONTH'S SALES\n\n"
                    + "Total Sales: " + money(s.month().sales()) + "\n"
                    + "Bills Generated: " + s.month().billCount() + "\n"
                    + "Period: " + LocalDate.now().withDayOfMonth(1)
                    + " to " + LocalDate.now() + "\n\n"
                    + "Great work buddy! 💪";
        }

        // TODAY'S PURCHASES
        if (q.contains("purchase")) {

            return "🛒 TODAY'S PURCHASES\n\n"
                    + "Purchase Amount: " + money(s.purchaseToday()) + "\n"
                    + "Date: " + LocalDate.now() + "\n\n"
                    + "For supplier-wise and item-wise details, "
                    + "open Purchases > Purchase Management.";
        }

        // LOW STOCK
        if (q.contains("low stock")
                || q.contains("minimum stock")
                || q.contains("stock alert")) {

            StringBuilder result = new StringBuilder();

            result.append("⚠️ LOW STOCK ALERTS\n\n");
            result.append("Total Low Stock Products: ")
                    .append(s.inventory().lowStockCount())
                    .append("\n\n");

            if (s.lowStock().isEmpty()) {
                result.append("Great! All products are above their minimum stock level. ✅");
            } else {

                int count = 0;

                for (DashboardStatsDao.LowStockRow row : s.lowStock()) {

                    if (count >= 10) {
                        result.append("\nMore products are available in the dashboard.");
                        break;
                    }

                    result.append("• ")
                            .append(row.productName())
                            .append("\n  Available: ")
                            .append(row.stock().stripTrailingZeros().toPlainString())
                            .append(" ")
                            .append(row.unit())
                            .append("\n  Minimum: ")
                            .append(row.minimumStock().stripTrailingZeros().toPlainString())
                            .append(" ")
                            .append(row.unit())
                            .append("\n\n");

                    count++;
                }
            }

            return result.toString();
        }

        // TOP SELLING PRODUCTS
        if (q.contains("top product")
                || q.contains("best selling")
                || q.contains("top selling")) {

            StringBuilder result = new StringBuilder();

            result.append("🏆 TOP SELLING PRODUCTS\n\n");

            if (s.topProducts().isEmpty()) {
                result.append("No product sales recorded this month.");
            } else {

                int rank = 1;

                for (DashboardStatsDao.TopProduct row : s.topProducts()) {

                    if (rank > 10) break;

                    result.append(rank++)
                            .append(". ")
                            .append(row.productName())
                            .append("\n   Quantity: ")
                            .append(row.quantity().stripTrailingZeros().toPlainString())
                            .append("\n   Sales: ")
                            .append(money(row.sales()))
                            .append("\n\n");
                }
            }

            return result.toString();
        }

        // ACTIVE PRODUCTS
        if (q.contains("active product")
                || q.contains("total product")
                || q.contains("product count")) {

            return "📦 PRODUCT SUMMARY\n\n"
                    + "Active Products: " + s.inventory().productCount() + "\n"
                    + "Out of Stock: " + s.inventory().outOfStockCount() + "\n"
                    + "Low Stock: " + s.inventory().lowStockCount() + "\n\n"
                    + "Use Inventory > Products to manage your products.";
        }

        // OUT OF STOCK
        if (q.contains("out of stock")
                || q.contains("no stock")
                || q.contains("stock empty")) {

            StringBuilder result = new StringBuilder();

            result.append("🚨 OUT OF STOCK SUMMARY\n\n");
            result.append("Out of Stock Products: ")
                    .append(s.inventory().outOfStockCount())
                    .append("\n\n");

            int count = 0;

            for (DashboardStatsDao.LowStockRow row : s.lowStock()) {

                if (row.stock().compareTo(BigDecimal.ZERO) <= 0) {

                    result.append("• ")
                            .append(row.productName())
                            .append("\n");

                    count++;
                }
            }

            if (count == 0) {
                result.append("No out-of-stock products in the low-stock list.");
            }

            return result.toString();
        }

        // GENERAL SALES
        if (q.contains("sales") || q.contains("sale")) {

            return "📊 SALES SUMMARY\n\n"
                    + "Today's Sales: " + money(s.today().sales()) + "\n"
                    + "Weekly Sales: " + money(s.week().sales()) + "\n"
                    + "Monthly Sales: " + money(s.month().sales()) + "\n\n"
                    + "Ask me for a specific period to see more details.";
        }

        return "Sorry buddy! 😊\n\n"
                + "I couldn't understand that question.\n\n"
                + "Try asking:\n"
                + "• Today's sales evlo?\n"
                + "• Weekly sales\n"
                + "• Monthly sales\n"
                + "• Low stock products\n"
                + "• Today's purchases\n"
                + "• Top selling products\n"
                + "• Active products";
    }


    // =====================================================================
    //  DETAIL VIEWS (opened when a widget is clicked)
    // =====================================================================

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("dd MMM yyyy");

    private static String rangeText(LocalDate from, LocalDate to) {
        return from.equals(to) ? from.format(DAY) : from.format(DAY) + "  to  " + to.format(DAY);
    }

    private static BigDecimal bd(BigDecimal v) {
        return v == null ? BigDecimal.ZERO : v;
    }

    private void detailError(String what, Exception ex) {
        ex.printStackTrace();
        JOptionPane.showMessageDialog(this,
                "Unable to load " + what + ":\n" + ex.getMessage(),
                "Dashboard", JOptionPane.ERROR_MESSAGE);
    }

    /** Sales widget: first show one row per invoice; double-click to open its own bill window. */
    private void showSales(String title, LocalDate from, LocalDate to) {
        try {
            DashboardDrilldownDao dao = new DashboardDrilldownDao();
            List<DashboardDrilldownDao.SaleBill> bills = dao.salesBills(from, to);
            DateTimeFormatter dt = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");
            List<Object[]> rows = new ArrayList<>();
            for (DashboardDrilldownDao.SaleBill b : bills) {
                rows.add(new Object[]{b.invoiceNo(), Instant.ofEpochMilli(b.createdAt()).atZone(ZoneId.systemDefault()).format(dt),
                        b.customer(), b.phone(), b.cashier(), b.grandTotal(), b.paid(), b.balance(),
                        b.paymentModes(), b.status()});
            }
            showDetail(title, rangeText(from, to) + " · invoice list · double-click an invoice to view full bill",
                    new String[]{"Invoice No", "Date & Time", "Customer", "Phone", "Cashier", "Invoice Total", "Paid", "Balance", "Payment Mode", "Status"},
                    rows, new int[]{5, 6, 7}, new int[0], "Double-click a row to open the complete invoice in a separate window.",
                    modelRow -> {
                        DashboardDrilldownDao.SaleBill b = bills.get(modelRow);
                        List<DashboardDrilldownDao.SaleItem> items = dao.saleItems(b.id());
                        List<Object[]> itemRows = new ArrayList<>();
                        for (DashboardDrilldownDao.SaleItem it : items) itemRows.add(new Object[]{it.product(), it.quantity(),
                                it.unit(), it.rate(), it.discount(), it.taxPercent(), it.lineTotal()});
                        showTransactionWindow("Sales Invoice · " + b.invoiceNo(), "Complete bill details",
                                new String[][]{{"Invoice No", b.invoiceNo()}, {"Date & Time", Instant.ofEpochMilli(b.createdAt()).atZone(ZoneId.systemDefault()).format(dt)},
                                        {"Customer", b.customer()}, {"Phone", b.phone()}, {"Address", b.address()},
                                        {"GSTIN", b.gstin()}, {"Cashier", b.cashier()},
                                        {"Payment Mode", blankDash(b.paymentModes())}, {"Payment Status", b.status()}},
                                new String[]{"Product", "Qty", "Unit", "Rate", "Item Discount", "GST %", "Line Total"}, itemRows,
                                new String[]{"Subtotal: " + money(b.subtotal()), "Bill Discount: " + money(b.discount()),
                                        "GST: " + money(b.tax()), "Round Off: " + money(b.roundOff()), "Grand Total: " + money(b.grandTotal()),
                                        "Paid: " + money(b.paid()), "Balance: " + money(b.balance())});
                    });
        } catch (Exception ex) { detailError("sales", ex); }
    }

    /** All active products with stock status. */
    private void showProducts() {
        try {
            List<Object[]> rows = new ArrayList<>();
            for (Product p : new ProductDao().all()) {
                boolean out = p.stock().signum() <= 0;
                rows.add(new Object[]{
                        p.name(), p.barcode(), p.salePrice(), p.taxPercent(), p.stock(),
                        out ? "OUT OF STOCK" : "IN STOCK"
                });
            }
            showDetail("Active Products", "Complete product list with current stock",
                    new String[]{"Product", "Barcode", "Sale Price", "Tax %", "Stock", "Status"},
                    rows, new int[0], new int[]{3, 4},
                    "Click a column header to sort, for example by Stock to see the lowest first.");
        } catch (Exception ex) {
            detailError("products", ex);
        }
    }

    /** Products at or below minimum stock (as reported by the dashboard query). */
    private void showLowStock() {
        if (lastSnapshot == null) return;
        List<Object[]> rows = new ArrayList<>();
        for (DashboardStatsDao.LowStockRow r : lastSnapshot.lowStock()) {
            boolean out = r.stock().compareTo(BigDecimal.ZERO) <= 0;
            rows.add(new Object[]{
                    r.productName(), r.stock(), r.unit(), r.minimumStock(),
                    out ? "OUT OF STOCK" : "LOW STOCK"
            });
        }
        showDetail("Low Stock Alerts", "Products that reached their minimum stock level",
                new String[]{"Product", "Available", "Unit", "Minimum", "Status"},
                rows, new int[0], new int[]{1, 3}, null);
    }

    private void showTopProducts() {
        if (lastSnapshot == null) return;
        List<Object[]> rows = new ArrayList<>();
        int rank = 1;
        for (DashboardStatsDao.TopProduct r : lastSnapshot.topProducts()) {
            rows.add(new Object[]{rank++, r.productName(), r.quantity(), r.sales()});
        }
        showDetail("Top Selling Products", "This month: " + rangeText(LocalDate.now().withDayOfMonth(1), LocalDate.now()),
                new String[]{"Rank", "Product", "Qty Sold", "Sales"},
                rows, new int[]{3}, new int[]{2}, null);
    }

    /** Purchase widget: one row per goods receipt; double-click to open its own GRN window. */
    private void showPurchases() {
        LocalDate today = LocalDate.now();
        try {
            DashboardDrilldownDao dao = new DashboardDrilldownDao();
            List<DashboardDrilldownDao.PurchaseBill> bills = dao.purchaseBills(today, today);
            DateTimeFormatter dt = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");
            List<Object[]> rows = new ArrayList<>();
            for (DashboardDrilldownDao.PurchaseBill b : bills) rows.add(new Object[]{b.grnNo(), b.poNo(), b.supplier(),
                    b.supplierPhone(), b.supplierInvoiceNo(), b.supplierInvoiceDate(),
                    Instant.ofEpochMilli(b.receivedAt()).atZone(ZoneId.systemDefault()).format(dt),
                    b.receivedBy(), b.total()});
            showDetail("Today's Purchases", rangeText(today, today) + " · goods receipt list · double-click a GRN to view full purchase",
                    new String[]{"GRN No", "PO No", "Supplier", "Supplier Phone", "Supplier Invoice", "Invoice Date", "Received At", "Received By", "GRN Total"},
                    rows, new int[]{8}, new int[0], "Double-click a row to open the complete goods receipt in a separate window.",
                    modelRow -> {
                        DashboardDrilldownDao.PurchaseBill b = bills.get(modelRow);
                        List<DashboardDrilldownDao.PurchaseItem> items = dao.purchaseItems(b.id());
                        List<Object[]> itemRows = new ArrayList<>();
                        for (DashboardDrilldownDao.PurchaseItem it : items) itemRows.add(new Object[]{it.product(), it.quantity(), it.unit(), it.unitCost(), it.lineTotal()});
                        showTransactionWindow("Purchase GRN · " + b.grnNo(), "Complete goods receipt details",
                                new String[][]{{"GRN No", b.grnNo()}, {"Purchase Order", blankDash(b.poNo())},
                                        {"Supplier", b.supplier()}, {"Supplier Phone", b.supplierPhone()},
                                        {"Supplier Invoice No", b.supplierInvoiceNo()}, {"Supplier Invoice Date", b.supplierInvoiceDate()},
                                        {"Received At", Instant.ofEpochMilli(b.receivedAt()).atZone(ZoneId.systemDefault()).format(dt)},
                                        {"Received By", b.receivedBy()}, {"Notes", blankDash(b.notes())}},
                                new String[]{"Product", "Received Qty", "Unit", "Unit Cost", "Line Total"}, itemRows,
                                new String[]{"Goods Receipt Total: " + money(b.total())});
                    });
        } catch (Exception ex) { detailError("purchase details", ex); }
    }

    private static String blankDash(String value) { return value == null || value.isBlank() ? "-" : value; }

    /** A separate, focused window for the selected invoice or GRN. */
    private void showTransactionWindow(String title, String subtitle, String[][] fields,
                                       String[] itemHeaders, List<Object[]> itemRows, String[] totals) {
        JDialog d = new JDialog(this, title, true);
        d.setLayout(new BorderLayout(0, 0));
        d.getContentPane().setBackground(BG);
        JPanel header = new JPanel(); header.setLayout(new BoxLayout(header, BoxLayout.Y_AXIS));
        header.setBackground(NAVY); header.setBorder(new EmptyBorder(16, 22, 16, 22));
        header.add(lbl("PRIXO BILLING  /  TRANSACTION DETAILS", ui(Font.BOLD, 10), new Color(119, 200, 190)));
        header.add(Box.createVerticalStrut(5));
        header.add(lbl(title, ui(Font.BOLD, 21), Color.WHITE));
        header.add(Box.createVerticalStrut(3));
        header.add(lbl(subtitle, ui(Font.PLAIN, 12), new Color(190, 210, 228)));
        d.add(header, BorderLayout.NORTH);

        JPanel content = new JPanel(new BorderLayout(0, 12)); content.setOpaque(false);
        content.setBorder(new EmptyBorder(16, 20, 14, 20));
        JPanel info = new JPanel(new GridLayout(0, 2, 12, 8)); info.setBackground(Color.WHITE);
        info.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createLineBorder(LINE), new EmptyBorder(14, 16, 14, 16)));
        for (String[] field : fields) {
            JPanel cell = new JPanel(new BorderLayout(0, 3)); cell.setOpaque(false);
            cell.add(lbl(field[0], ui(Font.BOLD, 10), MUTED), BorderLayout.NORTH);
            cell.add(lbl(blankDash(field[1]), ui(Font.BOLD, 13), TEXT), BorderLayout.CENTER);
            info.add(cell);
        }
        content.add(info, BorderLayout.NORTH);

        DefaultTableModel model = new DefaultTableModel(itemHeaders, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
        };
        for (Object[] row : itemRows) model.addRow(row);
        JTable table = new JTable(model); table.setRowHeight(34); table.setFont(ui(Font.PLAIN, 13));
        table.setShowGrid(false); table.setIntercellSpacing(new Dimension(0, 0)); table.setFillsViewportHeight(true);
        table.setDefaultRenderer(Object.class, new DetailRenderer(new int[]{1}));
        JTableHeader th = table.getTableHeader(); th.setPreferredSize(new Dimension(0, 34)); th.setReorderingAllowed(false);
        th.setDefaultRenderer(new CellRenderer(true, new int[0]));
        JScrollPane scroll = new JScrollPane(table); scroll.setBorder(BorderFactory.createLineBorder(LINE));
        scroll.getViewport().setBackground(Color.WHITE);
        content.add(scroll, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new BorderLayout(12, 0)); bottom.setOpaque(false);
        JPanel totalPanel = new JPanel(); totalPanel.setLayout(new BoxLayout(totalPanel, BoxLayout.Y_AXIS));
        totalPanel.setBackground(Color.WHITE); totalPanel.setBorder(new EmptyBorder(10, 14, 10, 14));
        for (String line : totals) totalPanel.add(lbl(line, ui(Font.BOLD, 13), line.startsWith("Grand Total") || line.startsWith("Goods Receipt Total") ? TEAL : TEXT));
        bottom.add(totalPanel, BorderLayout.EAST);
        PillButton close = new PillButton("Close", new Color(240, 244, 249), TEXT, new Color(225, 243, 241));
        close.setFont(ui(Font.BOLD, 13)); close.addActionListener(e -> d.dispose());
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 0)); actions.setOpaque(false); actions.add(close);
        bottom.add(actions, BorderLayout.SOUTH);
        content.add(bottom, BorderLayout.SOUTH);
        d.add(content, BorderLayout.CENTER);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(), KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);
        d.setSize(940, 720); d.setMinimumSize(new Dimension(760, 560)); d.setLocationRelativeTo(this); d.setVisible(true);
    }

    /** Generic detail window: sortable table + summary + Export to Excel. */
    private void showDetail(String title, String subtitle, String[] heads, List<Object[]> rows,
                            int[] sumCols, int[] qtyCols, String note) {
        showDetail(title, subtitle, heads, rows, sumCols, qtyCols, note, null);
    }

    private void showDetail(String title, String subtitle, String[] heads, List<Object[]> rows,
                            int[] sumCols, int[] qtyCols, String note, IntConsumer rowAction) {

        JDialog d = new JDialog(this, title, true);
        d.getContentPane().setBackground(BG);
        d.setLayout(new BorderLayout());

        // ---- header ----
        JPanel head = new JPanel(new BorderLayout());
        head.setBackground(NAVY);
        head.setBorder(new EmptyBorder(16, 24, 16, 24));

        JPanel ht = new JPanel();
        ht.setOpaque(false);
        ht.setLayout(new BoxLayout(ht, BoxLayout.Y_AXIS));
        ht.add(lbl("PRIXO BILLING  /  DASHBOARD", ui(Font.BOLD, 10), new Color(119, 200, 190)));
        ht.add(Box.createVerticalStrut(3));
        ht.add(lbl(title, ui(Font.BOLD, 22), Color.WHITE));
        ht.add(Box.createVerticalStrut(2));
        ht.add(lbl(subtitle, ui(Font.PLAIN, 12), new Color(190, 210, 228)));
        head.add(ht, BorderLayout.WEST);

        // ---- summary line ----
        StringBuilder sum = new StringBuilder(rows.size() + (rows.size() == 1 ? " record" : " records"));
        for (int c : sumCols) {
            BigDecimal t = BigDecimal.ZERO;
            for (Object[] r : rows) if (r[c] instanceof Number n) t = t.add(new BigDecimal(n.toString()));
            sum.append("     |     ").append(heads[c]).append(": ").append(money(t));
        }
        JLabel summary = lbl(sum.toString(), ui(Font.BOLD, 13), TEAL);

        // ---- table ----
        DefaultTableModel model = new DefaultTableModel(heads, 0) {
            @Override public boolean isCellEditable(int r, int c) { return false; }
            @Override public Class<?> getColumnClass(int c) {
                for (int i = 0; i < getRowCount(); i++) {
                    Object v = getValueAt(i, c);
                    if (v != null) return v.getClass();
                }
                return Object.class;
            }
        };
        for (Object[] r : rows) model.addRow(r);

        List<Integer> rightList = new ArrayList<>();
        for (int c = 0; c < heads.length; c++) {
            for (Object[] r : rows) {
                if (r[c] != null) {
                    if (r[c] instanceof Number) rightList.add(c);
                    break;
                }
            }
        }
        int[] rightCols = rightList.stream().mapToInt(Integer::intValue).toArray();

        JTable table = new JTable(model) {
            @Override protected void paintComponent(Graphics g) {
                super.paintComponent(g);
                if (getRowCount() == 0) {
                    Graphics2D g2 = (Graphics2D) g.create();
                    g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    g2.setColor(new Color(160, 172, 188));
                    g2.setFont(ui(Font.BOLD, 16));
                    String a = "No records found";
                    g2.drawString(a, (getWidth() - g2.getFontMetrics().stringWidth(a)) / 2, getHeight() / 2);
                    g2.dispose();
                }
            }
        };
        table.setRowHeight(38);
        table.setFont(ui(Font.PLAIN, 13));
        table.setShowGrid(false);
        table.setIntercellSpacing(new Dimension(0, 0));
        table.setFillsViewportHeight(true);
        table.setFocusable(rowAction != null);
        table.setBackground(Color.WHITE);
        table.setDefaultRenderer(Object.class, new DetailRenderer(qtyCols));
        table.setRowSorter(new TableRowSorter<>(model));
        if (rowAction != null) {
            table.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            table.addMouseListener(new MouseAdapter() {
                @Override public void mouseClicked(MouseEvent e) {
                    if (e.getClickCount() == 2) {
                        int viewRow = table.rowAtPoint(e.getPoint());
                        if (viewRow >= 0) rowAction.accept(table.convertRowIndexToModel(viewRow));
                    }
                }
            });
            table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "openTransaction");
            table.getActionMap().put("openTransaction", new AbstractAction() {
                @Override public void actionPerformed(ActionEvent e) {
                    int viewRow = table.getSelectedRow();
                    if (viewRow >= 0) rowAction.accept(table.convertRowIndexToModel(viewRow));
                }
            });
        }

        JTableHeader th = table.getTableHeader();
        th.setReorderingAllowed(false);
        th.setPreferredSize(new Dimension(0, 36));
        th.setDefaultRenderer(new CellRenderer(true, rightCols));

        JScrollPane sp = new JScrollPane(table);
        sp.setBorder(BorderFactory.createLineBorder(LINE));
        sp.getViewport().setBackground(Color.WHITE);
        sp.getVerticalScrollBar().setUnitIncrement(24);
        sp.getVerticalScrollBar().setPreferredSize(new Dimension(9, 0));

        RoundedPanel card = new RoundedPanel(16, Color.WHITE);
        card.setLayout(new BorderLayout(0, 12));
        card.setBorder(new EmptyBorder(14, 18, 18, 18));
        card.add(summary, BorderLayout.NORTH);
        card.add(sp, BorderLayout.CENTER);

        JPanel body = new JPanel(new BorderLayout());
        body.setOpaque(false);
        body.setBorder(new EmptyBorder(16, 22, 8, 22));
        body.add(card, BorderLayout.CENTER);

        // ---- footer ----
        PillButton export = new PillButton("Export to Excel", TEAL, Color.WHITE, new Color(0, 128, 122));
        export.setFont(ui(Font.BOLD, 13));
        export.addActionListener(e -> exportExcel(d, title, subtitle, heads, rows, sumCols));

        PillButton close = new PillButton("Close", new Color(240, 244, 249), TEXT, new Color(225, 243, 241));
        close.setFont(ui(Font.BOLD, 13));
        close.addActionListener(e -> d.dispose());

        JPanel btns = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        btns.setOpaque(false);
                btns.add(close);
        if (can(Permission.EXPORT_EXCEL)) btns.add(export);

        JPanel foot = new JPanel(new BorderLayout());
        foot.setBackground(Color.WHITE);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE),
                new EmptyBorder(10, 24, 10, 24)));
        foot.add(lbl(note == null ? "Click a column header to sort" : note,
                ui(Font.PLAIN, 11), new Color(130, 142, 158)), BorderLayout.WEST);
        foot.add(btns, BorderLayout.EAST);

        d.add(head, BorderLayout.NORTH);
        d.add(body, BorderLayout.CENTER);
        d.add(foot, BorderLayout.SOUTH);

        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);

        d.setSize(1120, 700);
        d.setMinimumSize(new Dimension(820, 520));
        d.setLocationRelativeTo(this);
        d.setVisible(true);
    }

    /** Cell renderer for the detail tables (money, quantities, status colours, zebra rows). */
    private class DetailRenderer extends DefaultTableCellRenderer {
        private final Set<Integer> qty = new HashSet<>();

        DetailRenderer(int[] qtyCols) {
            for (int c : qtyCols) qty.add(c);
        }

        @Override
        public Component getTableCellRendererComponent(JTable t, Object v, boolean sel,
                                                       boolean focus, int row, int col) {
            String text;
            if (v instanceof BigDecimal b) {
                text = qty.contains(col) ? b.stripTrailingZeros().toPlainString() : money(b);
            } else {
                text = v == null ? "" : String.valueOf(v);
            }
            super.getTableCellRendererComponent(t, text, false, false, row, col);

            setHorizontalAlignment(v instanceof Number ? SwingConstants.RIGHT : SwingConstants.LEFT);
            setBorder(BorderFactory.createCompoundBorder(
                    BorderFactory.createMatteBorder(0, 0, 1, 0, new Color(238, 242, 247)),
                    new EmptyBorder(0, 12, 0, 12)));
            setBackground(sel ? new Color(225, 243, 241)
                    : row % 2 == 0 ? Color.WHITE : new Color(250, 251, 253));
            setForeground(TEXT);
            setFont(ui(Font.PLAIN, 13));

            switch (text) {
                case "PAID", "IN STOCK" -> { setForeground(new Color(30, 120, 80)); setFont(ui(Font.BOLD, 12)); }
                case "UNPAID", "OUT OF STOCK" -> { setForeground(new Color(190, 50, 50)); setFont(ui(Font.BOLD, 12)); }
                case "PARTIAL", "LOW STOCK" -> { setForeground(new Color(190, 110, 15)); setFont(ui(Font.BOLD, 12)); }
                default -> { }
            }
            return this;
        }
    }

    // =====================================================================
    //  EXCEL EXPORT
    // =====================================================================

    /** One-sheet summary of every dashboard figure. */
    private void exportSummary() {
        if (lastSnapshot == null) return;
        DashboardStatsDao.Snapshot s = lastSnapshot;
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[]{"Today's Sales", bd(s.today().sales()), s.today().billCount() + " bills generated today"});
        rows.add(new Object[]{"This Week's Sales", bd(s.week().sales()), s.week().billCount() + " bills, Monday to today"});
        rows.add(new Object[]{"This Month's Sales", bd(s.month().sales()), s.month().billCount() + " bills, month to date"});
        rows.add(new Object[]{"Today's Purchases", bd(s.purchaseToday()), "Goods received today"});
        rows.add(new Object[]{"Active Products", s.inventory().productCount(), s.inventory().outOfStockCount() + " out of stock"});
        rows.add(new Object[]{"Low Stock Alerts", s.inventory().lowStockCount(), "At or below minimum stock"});
        exportExcel(this, "Dashboard Summary", "Business overview as on " + LocalDate.now().format(DAY),
                new String[]{"Metric", "Value", "Details"}, rows, new int[0]);
    }

    private void exportExcel(Component parent, String title, String subtitle, String[] heads,
                             List<Object[]> rows, int[] sumCols) {
        
                if (!can(Permission.EXPORT_EXCEL)) {
            JOptionPane.showMessageDialog(parent, "You do not have permission to export to Excel.",
                    "Access denied", JOptionPane.WARNING_MESSAGE);
            return;
        }

        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Save Excel report");
        fc.setFileFilter(new FileNameExtensionFilter("Excel Workbook (*.xlsx)", "xlsx"));
        String safe = title.replaceAll("[^A-Za-z0-9]+", "_");
        fc.setSelectedFile(new File("PrixoBilling_" + safe + "_" + LocalDate.now() + ".xlsx"));
        if (fc.showSaveDialog(parent) != JFileChooser.APPROVE_OPTION) return;

        File file = fc.getSelectedFile();
        if (!file.getName().toLowerCase().endsWith(".xlsx")) {
            file = new File(file.getParentFile(), file.getName() + ".xlsx");
        }
        if (file.exists()) {
            int ok = JOptionPane.showConfirmDialog(parent,
                    file.getName() + " already exists. Replace it?",
                    "Save Excel report", JOptionPane.YES_NO_OPTION, JOptionPane.WARNING_MESSAGE);
            if (ok != JOptionPane.YES_OPTION) return;
        }

        Object[] totals = null;
        if (sumCols.length > 0 && !rows.isEmpty()) {
            totals = new Object[heads.length];
            Arrays.fill(totals, "");
            totals[0] = "TOTAL (" + rows.size() + ")";
            for (int c : sumCols) {
                BigDecimal t = BigDecimal.ZERO;
                for (Object[] r : rows) if (r[c] instanceof Number n) t = t.add(new BigDecimal(n.toString()));
                totals[c] = t;
            }
        }

        String generated = LocalDateTime.now().format(DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm"));
        try {
            XlsxWriter.write(file, title, "Prixo Billing - " + title,
                    subtitle + "     |     Generated: " + generated, heads, rows, totals);

            int open = JOptionPane.showConfirmDialog(parent,
                    "Excel file saved:\n" + file.getAbsolutePath() + "\n\nOpen it now?",
                    "Export complete", JOptionPane.YES_NO_OPTION, JOptionPane.INFORMATION_MESSAGE);
            if (open == JOptionPane.YES_OPTION && Desktop.isDesktopSupported()) {
                try {
                    Desktop.getDesktop().open(file);
                } catch (IOException ignored) {
                    // file is saved; opening is only a convenience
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

    /** Minimal dependency-free .xlsx writer (a zip of XML parts). */
     static final class XlsxWriter {

        private static final String CONTENT_TYPES = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/><Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/></Types>""";

        private static final String ROOT_RELS = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""";

        private static final String WORKBOOK_RELS = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>""";

        // style ids: 0 default | 1 header | 2 title | 3 money | 4 text | 5 total text | 6 total number | 7 note | 8 integer
        private static final String STYLES = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
                <numFmts count="1"><numFmt numFmtId="164" formatCode="#,##0.00"/></numFmts>
                <fonts count="5">
                <font><sz val="11"/><name val="Calibri"/></font>
                <font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>
                <font><b/><sz val="16"/><color rgb="FF0F1D31"/><name val="Calibri"/></font>
                <font><b/><sz val="11"/><name val="Calibri"/></font>
                <font><i/><sz val="10"/><color rgb="FF71819A"/><name val="Calibri"/></font>
                </fonts>
                <fills count="4">
                <fill><patternFill patternType="none"/></fill>
                <fill><patternFill patternType="gray125"/></fill>
                <fill><patternFill patternType="solid"><fgColor rgb="FF0F1D31"/><bgColor indexed="64"/></patternFill></fill>
                <fill><patternFill patternType="solid"><fgColor rgb="FFE1F3F1"/><bgColor indexed="64"/></patternFill></fill>
                </fills>
                <borders count="2">
                <border><left/><right/><top/><bottom/><diagonal/></border>
                <border><left/><right/><top/><bottom style="thin"><color rgb="FFE5EBF2"/></bottom><diagonal/></border>
                </borders>
                <cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>
                <cellXfs count="9">
                <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
                <xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>
                <xf numFmtId="0" fontId="2" fillId="0" borderId="0" xfId="0" applyFont="1"/>
                <xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
                <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>
                <xf numFmtId="0" fontId="3" fillId="3" borderId="0" xfId="0" applyFont="1" applyFill="1"/>
                <xf numFmtId="164" fontId="3" fillId="3" borderId="0" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1"/>
                <xf numFmtId="0" fontId="4" fillId="0" borderId="0" xfId="0" applyFont="1"/>
                <xf numFmtId="1" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>
                </cellXfs>
                <cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>
                </styleSheet>""";

        static void write(File file, String sheetName, String title, String subtitle,
                          String[] heads, List<Object[]> rows, Object[] totals) throws IOException {

            String name = sheetName.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
            if (name.isEmpty()) name = "Report";
            if (name.length() > 31) name = name.substring(0, 31);

            String workbook = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"
                    + "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" "
                    + "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">"
                    + "<sheets><sheet name=\"" + esc(name) + "\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>";

            try (ZipOutputStream z = new ZipOutputStream(new FileOutputStream(file))) {
                put(z, "[Content_Types].xml", CONTENT_TYPES);
                put(z, "_rels/.rels", ROOT_RELS);
                put(z, "xl/workbook.xml", workbook);
                put(z, "xl/_rels/workbook.xml.rels", WORKBOOK_RELS);
                put(z, "xl/styles.xml", STYLES);
                put(z, "xl/worksheets/sheet1.xml", sheet(title, subtitle, heads, rows, totals));
            }
        }

        private static String sheet(String title, String subtitle, String[] heads,
                                    List<Object[]> rows, Object[] totals) {
            int n = heads.length;
            int lastData = 4 + rows.size();
            int lastRow = Math.max(4, totals == null ? lastData : lastData + 1);

            StringBuilder sb = new StringBuilder(8192);
            sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>");
            sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">");
            sb.append("<dimension ref=\"A1:").append(col(n - 1)).append(lastRow).append("\"/>");
            sb.append("<sheetViews><sheetView workbookViewId=\"0\">")
              .append("<pane ySplit=\"4\" topLeftCell=\"A5\" activePane=\"bottomLeft\" state=\"frozen\"/>")
              .append("<selection pane=\"bottomLeft\"/></sheetView></sheetViews>");
            sb.append("<sheetFormatPr defaultRowHeight=\"15\"/>");

            // column widths
            int[] w = new int[n];
            for (int c = 0; c < n; c++) w[c] = Math.max(10, heads[c].length() + 4);
            for (Object[] r : rows) {
                for (int c = 0; c < n; c++) {
                    Object v = r[c];
                    int len = v == null ? 0 : (v instanceof BigDecimal b
                            ? b.setScale(2, RoundingMode.HALF_UP).toPlainString().length() + 3
                            : String.valueOf(v).length() + 2);
                    w[c] = Math.max(w[c], Math.min(len, 50));
                }
            }
            sb.append("<cols>");
            for (int c = 0; c < n; c++) {
                sb.append("<col min=\"").append(c + 1).append("\" max=\"").append(c + 1)
                  .append("\" width=\"").append(w[c]).append("\" customWidth=\"1\"/>");
            }
            sb.append("</cols>");

            sb.append("<sheetData>");

            sb.append("<row r=\"1\" ht=\"26\" customHeight=\"1\">");
            str(sb, 0, 1, title, 2);
            sb.append("</row>");

            sb.append("<row r=\"2\">");
            str(sb, 0, 2, subtitle, 7);
            sb.append("</row>");

            sb.append("<row r=\"4\" ht=\"22\" customHeight=\"1\">");
            for (int c = 0; c < n; c++) str(sb, c, 4, heads[c], 1);
            sb.append("</row>");

            int r = 5;
            for (Object[] row : rows) {
                sb.append("<row r=\"").append(r).append("\">");
                for (int c = 0; c < n; c++) cell(sb, c, r, row[c], 4, 3, 8);
                sb.append("</row>");
                r++;
            }
            if (totals != null) {
                sb.append("<row r=\"").append(r).append("\" ht=\"20\" customHeight=\"1\">");
                for (int c = 0; c < n; c++) cell(sb, c, r, totals[c], 5, 6, 6);
                sb.append("</row>");
            }
            sb.append("</sheetData>");

            if (!rows.isEmpty()) {
                sb.append("<autoFilter ref=\"A4:").append(col(n - 1)).append(lastData).append("\"/>");
            }
            sb.append("</worksheet>");
            return sb.toString();
        }

        private static void cell(StringBuilder sb, int c, int r, Object v, int sText, int sMoney, int sInt) {
            if (v == null || (v instanceof String s0 && s0.isEmpty())) {
                sb.append("<c r=\"").append(col(c)).append(r).append("\" s=\"").append(sText).append("\"/>");
                return;
            }
            if (v instanceof Number num) {
                boolean decimal = num instanceof BigDecimal || num instanceof Double || num instanceof Float;
                String txt = num instanceof BigDecimal b
                        ? b.setScale(2, RoundingMode.HALF_UP).toPlainString()
                        : num.toString();
                sb.append("<c r=\"").append(col(c)).append(r).append("\" s=\"")
                  .append(decimal ? sMoney : sInt).append("\"><v>").append(txt).append("</v></c>");
                return;
            }
            str(sb, c, r, String.valueOf(v), sText);
        }

        private static void str(StringBuilder sb, int c, int r, String text, int style) {
            sb.append("<c r=\"").append(col(c)).append(r).append("\" s=\"").append(style)
              .append("\" t=\"inlineStr\"><is><t xml:space=\"preserve\">")
              .append(esc(text)).append("</t></is></c>");
        }

        private static String col(int index) {
            StringBuilder s = new StringBuilder();
            int i = index + 1;
            while (i > 0) {
                int m = (i - 1) % 26;
                s.insert(0, (char) ('A' + m));
                i = (i - 1) / 26;
            }
            return s.toString();
        }

        private static String esc(String s) {
            if (s == null) return "";
            StringBuilder o = new StringBuilder(s.length() + 8);
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                switch (ch) {
                    case '&' -> o.append("&amp;");
                    case '<' -> o.append("&lt;");
                    case '>' -> o.append("&gt;");
                    case '"' -> o.append("&quot;");
                    default -> {
                        if (ch >= 0x20 || ch == '\t' || ch == '\n' || ch == '\r') o.append(ch);
                    }
                }
            }
            return o.toString();
        }

        private static void put(ZipOutputStream z, String entry, String content) throws IOException {
            z.putNextEntry(new ZipEntry(entry));
            z.write(content.getBytes(StandardCharsets.UTF_8));
            z.closeEntry();
        }
    }

    // =====================================================================
    //  NAVIGATION
    // =====================================================================

      // =====================================================================
    //  NAVIGATION  (every module checks the user's permission before it opens)
    // =====================================================================

    private boolean require(Permission p, String what) {
        if (user.can(p)) return true;
        JOptionPane.showMessageDialog(this,
                "You do not have permission to access " + what + ".\nAsk your administrator to give you access.",
                "Access denied", JOptionPane.WARNING_MESSAGE);
        return false;
    }

    private boolean requireAdmin(String what) {
        if (user.isAdmin()) return true;
        JOptionPane.showMessageDialog(this,
                "Only an administrator can access " + what + ".",
                "Access denied", JOptionPane.WARNING_MESSAGE);
        return false;
    }

    private void openProducts() {
        if (!require(Permission.PRODUCTS, "Products")) return;
        new ProductFrame().setVisible(true);
    }

    private void openMasters() {
        if (!require(Permission.INVENTORY_MASTERS, "Inventory Masters")) return;
        new MasterManagementFrame().setVisible(true);
    }

    private void openPurchases() {
        if (!require(Permission.PURCHASES, "Purchases")) return;
        new PurchaseManagementFrame().setVisible(true);
    }

    private void openSuppliers() {
        if (!require(Permission.SUPPLIERS, "Supplier Management")) return;
        new SupplierFrame().setVisible(true);
    }

    private void openLedgers() {
        if (!require(Permission.LEDGERS, "Ledger Creation")) return;
        new LedgerFrame().setVisible(true);
    }

    private void openCustomers() {
        if (!require(Permission.CUSTOMERS, "Customer Management")) return;
        new CustomerFrame().setVisible(true);
    }

    private void openCustomerAccounts() {
        if (!require(Permission.ACCOUNTS_VIEW, "Customer Accounts")) return;
        AccountsSection.showAll(this, this::refreshDashboard, false);
    }

    private void openUsers() {
        if (!requireAdmin("User Management")) return;
        new UserManagementFrame().setVisible(true);
    }

    private void openBackup() {
        if (!requireAdmin("Backup & Restore")) return;
        new BackupFrame(this).setVisible(true);
    }

    private void openSalesReturns() {
        if (!require(Permission.SALES_RETURNS, "Sales Returns")) return;
        SalesReturnFrame frame = new SalesReturnFrame();
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    private void openInvoiceReports() {
        if (!require(Permission.INVOICE_REPORTS, "Invoice Reports")) return;
        InvoiceReportFrame frame = new InvoiceReportFrame();
        frame.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    private void openReports() {
        if (!require(Permission.REPORTS, "Reports & Analytics")) return;
        ReportsDashboardFrame frame = new ReportsDashboardFrame();
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    private void openShopSettings() {
        if (!require(Permission.SHOP_SETTINGS, "Shop Settings")) return;
        ShopSettingsFrame frame = new ShopSettingsFrame();
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    private void openDeliveryChallan() {
        if (!require(Permission.DELIVERY_CHALLAN, "Delivery Challan")) return;
        DeliveryChallanFrame frame = new DeliveryChallanFrame();
        frame.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    private void openDeliveryChallanRegister() {
        if (!require(Permission.DC_REGISTER, "DC Register")) return;
        DeliveryChallanRegisterFrame frame = new DeliveryChallanRegisterFrame();
        frame.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    private void openBilling() {
        if (!require(Permission.SALES_BILLING, "Sales Billing")) return;
        setVisible(false);
        BillingFrame frame = new BillingFrame();
        frame.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosed(WindowEvent e) {
                if (UserSession.current() != null) {
                    refreshDashboard();
                    setVisible(true);
                }
            }
        });
        frame.setVisible(true);
    }

    private void logout() {
        UserSession.end();
        new LoginFrame().setVisible(true);
        dispose();
    }
}
