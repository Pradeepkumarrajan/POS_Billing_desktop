package com.pos.ui;

import com.pos.dao.DashboardStatsDao;
import com.pos.dao.InvoiceReportDao;
import com.pos.dao.InvoiceReportDao.InvoiceRow;
import com.pos.dao.ProductDao;
import com.pos.model.Product;
import com.pos.security.UserSession;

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
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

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

    public DashboardFrame() {
        super("SmartPOS | Dashboard");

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
        mark.setFont(ui(Font.BOLD, 20));
        mark.setPreferredSize(new Dimension(38, 38));

        JLabel logo = new JLabel("SmartPOS");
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

        if (user.isAdmin()) {
            addSection(side, "▣", "SALES", true,
                    new String[][]{{"▤", "Sales Billing"}, {"▧", "Invoice Reports"}},
                    new Runnable[]{this::openBilling, this::openInvoiceReports});

            addSection(side, "▦", "INVENTORY", false,
                    new String[][]{{"□", "Products"}, {"▥", "Inventory Masters"}},
                    new Runnable[]{
                            () -> new ProductFrame().setVisible(true),
                            () -> new MasterManagementFrame().setVisible(true)});

            addSection(side, "↘", "PURCHASES", false,
                    new String[][]{{"＋", "Purchases"}, {"●", "Supplier Management"}},
                    new Runnable[]{
                            () -> new PurchaseManagementFrame().setVisible(true),
                            () -> new SupplierFrame().setVisible(true)});

            addSection(side, "₹", "ACCOUNTS", false,
                    new String[][]{{"≡", "Ledger Creation"}, {"●", "Customer Management"}},
                    new Runnable[]{
                            () -> new LedgerFrame().setVisible(true),
                            () -> new CustomerFrame().setVisible(true)});

            addSection(side, "➜", "DELIVERY", false,
                    new String[][]{{"▱", "Delivery Challan"}, {"▤", "DC Register"}},
                    new Runnable[]{this::openDeliveryChallan, this::openDeliveryChallanRegister});

            addSection(side, "▤", "REPORTS", false,
                    new String[][]{{"▥", "Reports & Analytics"}},
                    new Runnable[]{this::openReports});

            addSection(side, "⚙", "SETTINGS", false,
                    new String[][]{{"●", "User Management"}, {"⚙", "Shop Settings"}},
                    new Runnable[]{
                            () -> new UserManagementFrame().setVisible(true),
                            this::openShopSettings});
        } else {
            addSection(side, "▣", "SALES", true,
                    new String[][]{{"▤", "Sales Billing"}},
                    new Runnable[]{this::openBilling});
        }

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
        final LocalDate monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        final LocalDate monthStart = today.withDayOfMonth(1);

        // ---------- TOP BAR ----------
        Block top = new Block(new BorderLayout());

        Block greeting = new Block();
        greeting.setLayout(new BoxLayout(greeting, BoxLayout.Y_AXIS));
        greeting.add(lbl("Welcome back, " + user.fullName(), ui(Font.BOLD, 28), TEXT));
        greeting.add(Box.createVerticalStrut(6));
        greeting.add(lbl("Here's your business overview for today.", ui(Font.PLAIN, 14), MUTED));

        RoundedPanel datePill = new RoundedPanel(14, Color.WHITE);
        datePill.setLayout(new FlowLayout(FlowLayout.CENTER, 10, 6));
        JLabel date = new JLabel(today.format(DateTimeFormatter.ofPattern("EEE, dd MMM yyyy")));
        date.setForeground(new Color(75, 93, 115));
        date.setFont(ui(Font.BOLD, 12));
        date.setBorder(new EmptyBorder(0, 6, 0, 0));
        PillButton refresh = new PillButton("↻  Refresh",
                new Color(0, 150, 143, 20), TEAL, new Color(0, 150, 143, 45));
        refresh.setFont(font("↻", Font.BOLD, 11));
        refresh.setBorder(new EmptyBorder(6, 12, 6, 12));
        refresh.addActionListener(e -> refreshDashboard());

        PillButton exportAll = new PillButton("Export Excel", TEAL, Color.WHITE, new Color(0, 128, 122));
        exportAll.setFont(ui(Font.BOLD, 11));
        exportAll.setBorder(new EmptyBorder(6, 14, 6, 14));
        exportAll.addActionListener(e -> exportSummary());

        datePill.add(date);
        datePill.add(refresh);
        datePill.add(exportAll);

        JPanel pillWrap = new JPanel(new FlowLayout(FlowLayout.RIGHT, 0, 2));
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
        bannerText.setLayout(new BoxLayout(bannerText, BoxLayout.Y_AXIS));
        bannerText.add(lbl("Your store. One smart workspace.", ui(Font.BOLD, 21), Color.WHITE));
        bannerText.add(Box.createVerticalStrut(7));
        bannerText.add(lbl("Manage billing, stock, purchases and your daily operations.",
                ui(Font.PLAIN, 13), new Color(205, 226, 240)));

        PillButton startBill = new PillButton("Start new bill  →",
                Color.WHITE, new Color(8, 90, 95), new Color(228, 246, 245));
        startBill.setFont(ui(Font.BOLD, 13));
        startBill.setBorder(new EmptyBorder(12, 22, 12, 22));
        startBill.addActionListener(e -> openBilling());

        JPanel btnWrap = new JPanel(new GridBagLayout());
        btnWrap.setOpaque(false);
        btnWrap.add(startBill);

        banner.add(bannerText, BorderLayout.CENTER);
        banner.add(btnWrap, BorderLayout.EAST);
        page.add(banner);
        page.add(Box.createVerticalStrut(26));

        // ---------- LIVE DATA ----------
        DashboardStatsDao.Snapshot snapshot;
        try {
            snapshot = new DashboardStatsDao().load(LocalDate.now());
        } catch (RuntimeException ex) {
            snapshot = DashboardStatsDao.Snapshot.empty();
            JOptionPane.showMessageDialog(this,
                    "Unable to load dashboard data.\n" + ex.getMessage(),
                    "Dashboard data", JOptionPane.WARNING_MESSAGE);
        }
        lastSnapshot = snapshot;

        page.add(sectionHeading("Business overview",
                "Live figures  |  click any card to see the records and export to Excel"));
        page.add(Box.createVerticalStrut(13));

        Block metrics = new Block(new GridLayout(2, 3, 16, 16));
        metrics.add(metric("TODAY'S SALES", money(snapshot.today().sales()),
                snapshot.today().billCount() + " bills generated today", TEAL, "₹",
                () -> showSales("Today's Sales", today, today)));
        metrics.add(metric("THIS WEEK'S SALES", money(snapshot.week().sales()),
                snapshot.week().billCount() + " bills · Monday to today", new Color(69, 112, 190), "W",
                () -> showSales("This Week's Sales", monday, today)));
        metrics.add(metric("THIS MONTH'S SALES", money(snapshot.month().sales()),
                snapshot.month().billCount() + " bills · month to date", new Color(117, 83, 172), "M",
                () -> showSales("This Month's Sales", monthStart, today)));
        metrics.add(metric("TODAY'S PURCHASES", money(snapshot.purchaseToday()),
                "Goods received today", new Color(201, 126, 44), "P",
                this::showPurchases));
        metrics.add(metric("ACTIVE PRODUCTS", String.valueOf(snapshot.inventory().productCount()),
                snapshot.inventory().outOfStockCount() + " out of stock", new Color(45, 135, 105), "SKU",
                this::showProducts));
        metrics.add(metric("LOW STOCK ALERTS", String.valueOf(snapshot.inventory().lowStockCount()),
                "At or below minimum stock", new Color(220, 147, 45), "!",
                this::showLowStock));
        page.add(metrics);
        page.add(Box.createVerticalStrut(26));

        if (user.isAdmin()) {
            page.add(sectionHeading("Inventory alerts",
                    "Products that reached their configured minimum stock level",
                    "View all & Export", this::showLowStock));
            page.add(Box.createVerticalStrut(12));
            page.add(buildLowStockPanel(snapshot.lowStock()));
            page.add(Box.createVerticalStrut(24));

            page.add(sectionHeading("Sales activity",
                    "Recent invoices and best-selling products this month"));
            page.add(Box.createVerticalStrut(12));
            Block activity = new Block(new GridLayout(1, 2, 16, 0));
            activity.add(buildRecentInvoicesPanel(snapshot.recentInvoices(), monthStart, today));
            activity.add(buildTopProductsPanel(snapshot.topProducts()));
            page.add(activity);
            page.add(Box.createVerticalStrut(26));
        }

        // ---------- QUICK ACCESS ----------
        page.add(sectionHeading("Quick access", "Frequently used modules"));
        page.add(Box.createVerticalStrut(13));

        Block cards = new Block(new GridLayout(0, 3, 16, 16));
        cards.add(actionCard("Sales Billing", "Create bills, scan items and print receipts",
                "Open billing", TEAL, "B", this::openBilling));

        if (user.isAdmin()) {
            Color blue = new Color(66, 105, 174), purple = new Color(117, 83, 172),
                  green = new Color(45, 135, 105), orange = new Color(201, 126, 44);

            cards.add(actionCard("Invoice Reports",
                    "View invoices, payment status, outstanding balance and sales details",
                    "View invoices", TEAL, "I", this::openInvoiceReports));
            cards.add(actionCard("Product Management",
                    "Add products, update prices and maintain items",
                    "Manage products", blue, "P", () -> new ProductFrame().setVisible(true)));
            cards.add(actionCard("Inventory Masters",
                    "Groups, brands, sections, racks and tax rates",
                    "Open masters", purple, "M", () -> new MasterManagementFrame().setVisible(true)));
            cards.add(actionCard("User Management",
                    "Staff accounts, roles and access permissions",
                    "Manage users", green, "U", () -> new UserManagementFrame().setVisible(true)));
            cards.add(actionCard("Purchase Management",
                    "Purchase orders and supplier goods receiving",
                    "Manage purchases", orange, "P", () -> new PurchaseManagementFrame().setVisible(true)));
            cards.add(actionCard("Ledger Creation",
                    "Manage customers, suppliers and account balances",
                    "Manage ledgers", TEAL, "L", () -> new LedgerFrame().setVisible(true)));
            cards.add(actionCard("Customer Management",
                    "Manage customers, contact details and balances",
                    "Manage customers", purple, "C", () -> new CustomerFrame().setVisible(true)));
            cards.add(actionCard("Supplier Management",
                    "Manage suppliers, GSTIN and account balances",
                    "Manage suppliers", new Color(45, 105, 175), "S", () -> new SupplierFrame().setVisible(true)));
            cards.add(actionCard("Delivery Challan",
                    "Prepare goods for delivery and save a DC draft",
                    "Create DC", orange, "D", this::openDeliveryChallan));
            cards.add(actionCard("DC Register",
                    "View delivery challans, dispatch, delivery and convert DC into invoice",
                    "Manage DC", TEAL, "R", this::openDeliveryChallanRegister));
            cards.add(actionCard("Reports & Analytics",
                    "Generate sales, item-wise, payment, GST, purchase, stock and DC reports",
                    "Open reports", green, "A", this::openReports));
            cards.add(actionCard("Shop Settings",
                    "Update shop name, address, contact details and GSTIN used across documents",
                    "Manage shop details", blue, "S", this::openShopSettings));
        }
        page.add(cards);
        page.add(Box.createVerticalStrut(20));

        page.add(lbl("SmartPOS  •  Retail management workspace", ui(Font.PLAIN, 11), new Color(148, 160, 176)));

        JScrollPane scroll = new JScrollPane(page);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.setHorizontalScrollBarPolicy(ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.getVerticalScrollBar().setUnitIncrement(18);
        scroll.getVerticalScrollBar().setPreferredSize(new Dimension(10, 0));

        outer.add(scroll, BorderLayout.CENTER);
        return outer;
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

    /** Sales / invoices between two dates (today, this week, this month). */
    private void showSales(String title, LocalDate from, LocalDate to) {
        try {
            List<InvoiceRow> list = new InvoiceReportDao().search(from, to, "", "", "ALL");
            DateTimeFormatter dt = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");
            List<Object[]> rows = new ArrayList<>();
            for (InvoiceRow r : list) {
                rows.add(new Object[]{
                        r.invoiceNo(),
                        Instant.ofEpochMilli(r.createdAt()).atZone(ZoneId.systemDefault()).format(dt),
                        r.cashier(),
                        r.subtotal(), r.discount(), r.tax(), r.grandTotal(), r.paid(), r.balance(),
                        r.paymentModes(),
                        r.status()
                });
            }
            showDetail(title, rangeText(from, to),
                    new String[]{"Invoice No", "Date & Time", "Cashier", "Subtotal", "Discount", "Tax",
                            "Total", "Paid", "Balance", "Payment", "Status"},
                    rows, new int[]{3, 4, 5, 6, 7, 8}, new int[0], null);
        } catch (Exception ex) {
            detailError("sales", ex);
        }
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

    private void showPurchases() {
        if (lastSnapshot == null) return;
        List<Object[]> rows = new ArrayList<>();
        rows.add(new Object[]{LocalDate.now().format(DAY), "Goods received today", bd(lastSnapshot.purchaseToday())});
        showDetail("Today's Purchases", LocalDate.now().format(DAY),
                new String[]{"Date", "Description", "Amount"},
                rows, new int[]{2}, new int[0],
                "Item-wise purchase records are available in Purchases > Purchase Management.");
    }

    /** Generic detail window: sortable table + summary + Export to Excel. */
    private void showDetail(String title, String subtitle, String[] heads, List<Object[]> rows,
                            int[] sumCols, int[] qtyCols, String note) {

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
        ht.add(lbl("SMARTPOS  /  DASHBOARD", ui(Font.BOLD, 10), new Color(119, 200, 190)));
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
        table.setFocusable(false);
        table.setBackground(Color.WHITE);
        table.setDefaultRenderer(Object.class, new DetailRenderer(qtyCols));
        table.setRowSorter(new TableRowSorter<>(model));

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
        btns.add(export);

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

        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Save Excel report");
        fc.setFileFilter(new FileNameExtensionFilter("Excel Workbook (*.xlsx)", "xlsx"));
        String safe = title.replaceAll("[^A-Za-z0-9]+", "_");
        fc.setSelectedFile(new File("SmartPOS_" + safe + "_" + LocalDate.now() + ".xlsx"));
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
            XlsxWriter.write(file, title, "SmartPOS - " + title,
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
    private static final class XlsxWriter {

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

    private boolean requireAdmin(String what) {
        if (user.isAdmin()) return true;
        JOptionPane.showMessageDialog(this,
                "You do not have permission to access " + what + ".",
                "Access denied", JOptionPane.WARNING_MESSAGE);
        return false;
    }

    private void openInvoiceReports() {
        if (!requireAdmin("Invoice Reports")) return;
        InvoiceReportFrame frame = new InvoiceReportFrame();
        frame.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    private void openReports() {
        if (!requireAdmin("Reports & Analytics")) return;
        ReportsDashboardFrame frame = new ReportsDashboardFrame();
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    private void openShopSettings() {
        if (!requireAdmin("Shop Settings")) return;
        ShopSettingsFrame frame = new ShopSettingsFrame();
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    private void openDeliveryChallan() {
        DeliveryChallanFrame frame = new DeliveryChallanFrame();
        frame.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    private void openDeliveryChallanRegister() {
        if (!requireAdmin("DC Register")) return;
        DeliveryChallanRegisterFrame frame = new DeliveryChallanRegisterFrame();
        frame.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    private void openBilling() {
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