
package com.pos.ui;

import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

public class DashboardFrame extends JFrame {

    private static final Color NAVY = new Color(15, 29, 49);
    private static final Color NAVY2 = new Color(24, 43, 68);
    private static final Color TEAL = new Color(0, 150, 143);
    private static final Color BG = new Color(244, 247, 251);
    private static final Color TEXT = new Color(34, 48, 68);
    private static final Color MUTED = new Color(113, 129, 149);
    private static final Color LINE = new Color(229, 235, 242);

    private final UserSession user = UserSession.current();

    public DashboardFrame() {
        super("SmartPOS | Dashboard");

        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1320, 850);
        setMinimumSize(new Dimension(1120, 740));
        setLocationRelativeTo(null);

        getContentPane().setBackground(BG);
        setLayout(new BorderLayout());

        add(sidebar(), BorderLayout.WEST);
        add(mainContent(), BorderLayout.CENTER);
    }

    // ================= SIDEBAR =================

 
private JScrollPane sidebar() {

    JPanel side = new JPanel();
    side.setBackground(NAVY);
    side.setBorder(new EmptyBorder(26, 18, 20, 18));
    side.setLayout(new BoxLayout(side, BoxLayout.Y_AXIS));

    // ================= BRAND =================

    JPanel brand = new JPanel(new FlowLayout(FlowLayout.LEFT, 0, 0));
    brand.setOpaque(false);

    JLabel mark = new JLabel("S");
    mark.setOpaque(true);
    mark.setBackground(TEAL);
    mark.setForeground(Color.WHITE);
    mark.setFont(new Font("Segoe UI", Font.BOLD, 20));
    mark.setHorizontalAlignment(SwingConstants.CENTER);
    mark.setPreferredSize(new Dimension(38, 38));
    mark.setBorder(new EmptyBorder(4, 4, 4, 4));

    JLabel logo = new JLabel("  SmartPOS");
    logo.setForeground(Color.WHITE);
    logo.setFont(new Font("Segoe UI", Font.BOLD, 23));

    brand.add(mark);
    brand.add(logo);
    brand.setAlignmentX(LEFT_ALIGNMENT);

    side.add(brand);
    side.add(Box.createVerticalStrut(42));

    // ================= WORKSPACE =================

    section(side, "WORKSPACE");

    nav(side, "Dashboard", true, () -> {});
    nav(side, "Sales Billing", false, this::openBilling);

    if (user.isAdmin()) {
        nav(side, "Invoice Reports", false, this::openInvoiceReports);
        nav(side, "Reports & Analytics", false, this::openReports);
    }

    // ================= MANAGEMENT =================

    section(side, "MANAGEMENT");

    if (user.isAdmin()) {

        nav(side, "Products", false,
                () -> new ProductFrame().setVisible(true));

        nav(side, "Inventory Masters", false,
                () -> new MasterManagementFrame().setVisible(true));

        nav(side, "User Management", false,
                () -> new UserManagementFrame().setVisible(true));

        nav(side, "Purchases", false,
                () -> new PurchaseManagementFrame().setVisible(true));

        nav(side, "Ledger Creation", false,
                () -> new LedgerFrame().setVisible(true));

        nav(side, "Customer Management", false,
                () -> new CustomerFrame().setVisible(true));

        nav(side, "Supplier Management", false,
                () -> new SupplierFrame().setVisible(true));

        nav(side, "Delivery Challan", false,
                this::openDeliveryChallan);

        nav(side, "DC Register", false,
                this::openDeliveryChallanRegister);

        nav(side, "Shop Settings", false,
                this::openShopSettings);
    }

    // ================= PROFILE =================

    side.add(Box.createVerticalStrut(20));

    JPanel profile = new JPanel();
    profile.setOpaque(false);
    profile.setLayout(new BoxLayout(profile, BoxLayout.Y_AXIS));
    profile.setAlignmentX(LEFT_ALIGNMENT);

    JLabel avatar = new JLabel(initials(user.fullName()));
    avatar.setOpaque(true);
    avatar.setBackground(new Color(45, 70, 98));
    avatar.setForeground(Color.WHITE);
    avatar.setFont(new Font("Segoe UI", Font.BOLD, 14));
    avatar.setHorizontalAlignment(SwingConstants.CENTER);
    avatar.setPreferredSize(new Dimension(40, 40));
    avatar.setMinimumSize(new Dimension(40, 40));
    avatar.setMaximumSize(new Dimension(40, 40));

    JLabel who = new JLabel(user.fullName());
    who.setForeground(Color.WHITE);
    who.setFont(new Font("Segoe UI", Font.BOLD, 13));

    JLabel role = new JLabel(user.role().toUpperCase());
    role.setForeground(new Color(135, 160, 184));
    role.setFont(new Font("Segoe UI", Font.BOLD, 10));

    profile.add(avatar);
    profile.add(Box.createVerticalStrut(12));
    profile.add(who);
    profile.add(Box.createVerticalStrut(4));
    profile.add(role);

    side.add(profile);
    side.add(Box.createVerticalStrut(20));

    // ================= SIGN OUT =================

    nav(side, "Sign out", false, this::logout);

    // IMPORTANT: Calculate the actual content height.
    // Do not set sidebar height to zero.
    Dimension contentSize = side.getPreferredSize();

    side.setPreferredSize(
            new Dimension(248, contentSize.height)
    );

    side.setMinimumSize(
            new Dimension(248, 0)
    );

    side.setMaximumSize(
            new Dimension(248, Integer.MAX_VALUE)
    );

    // ================= SIDEBAR SCROLL =================

    JScrollPane sidebarScroll = new JScrollPane(side);

    sidebarScroll.setPreferredSize(new Dimension(266, 0));
    sidebarScroll.setBorder(null);

    sidebarScroll.setHorizontalScrollBarPolicy(
            JScrollPane.HORIZONTAL_SCROLLBAR_NEVER
    );

    sidebarScroll.setVerticalScrollBarPolicy(
            JScrollPane.VERTICAL_SCROLLBAR_AS_NEEDED
    );

    sidebarScroll.getVerticalScrollBar().setUnitIncrement(18);
    sidebarScroll.getVerticalScrollBar().setPreferredSize(
            new Dimension(7, 0)
    );

    sidebarScroll.getViewport().setBackground(NAVY);
    sidebarScroll.setBackground(NAVY);

    return sidebarScroll;
}


    private String initials(String name) {

        if (name == null || name.isBlank()) {
            return "U";
        }

        String[] parts = name.trim().split("\\s+");

        return parts.length > 1
                ? (parts[0].substring(0, 1)
                + parts[parts.length - 1].substring(0, 1)).toUpperCase()
                : parts[0].substring(0, 1).toUpperCase();
    }

    private void section(JPanel side, String text) {

        JLabel label = new JLabel(text);

        label.setForeground(new Color(119, 151, 177));
        label.setFont(new Font("Segoe UI", Font.BOLD, 10));
        label.setBorder(new EmptyBorder(0, 5, 10, 0));
        label.setAlignmentX(LEFT_ALIGNMENT);

        side.add(label);
        side.add(Box.createVerticalStrut(4));
    }

    // ================= NAVIGATION BUTTON =================

    private void nav(
            JPanel side,
            String text,
            boolean active,
            Runnable action
    ) {

        JButton button = new JButton(text);

        button.setHorizontalAlignment(SwingConstants.LEFT);
        button.setFont(new Font("Segoe UI", Font.BOLD, 14));

        button.setForeground(
                active ? Color.WHITE : new Color(220, 230, 242)
        );

        button.setBackground(
                active ? new Color(27, 54, 82) : new Color(15, 29, 49)
        );

        button.setBorder(
                BorderFactory.createEmptyBorder(13, 16, 13, 12)
        );

        button.setFocusPainted(false);
        button.setBorderPainted(false);
        button.setContentAreaFilled(false);
        button.setOpaque(false);
        button.setRolloverEnabled(false);
        button.setAlignmentX(Component.LEFT_ALIGNMENT);

        button.setMaximumSize(new Dimension(Integer.MAX_VALUE, 48));
        button.setPreferredSize(new Dimension(230, 48));

        button.setCursor(
                Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)
        );

        button.setUI(new javax.swing.plaf.basic.BasicButtonUI() {

            @Override
            public void paint(Graphics g, JComponent c) {

                Graphics2D g2 = (Graphics2D) g.create();

                g2.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON
                );

                Color bg = active
                        ? new Color(31, 58, 87)
                        : new Color(15, 29, 49);

                g2.setColor(bg);

                g2.fillRoundRect(
                        0, 0,
                        c.getWidth(),
                        c.getHeight(),
                        10, 10
                );

                if (active) {

                    g2.setColor(new Color(0, 190, 175));

                    g2.fillRoundRect(
                            0, 8, 4,
                            c.getHeight() - 16,
                            4, 4
                    );
                }

                g2.dispose();

                super.paint(g, c);
            }
        });

        button.addMouseListener(new java.awt.event.MouseAdapter() {

            @Override
            public void mouseEntered(java.awt.event.MouseEvent e) {

                if (!active) {
                    button.setForeground(Color.WHITE);
                    button.repaint();
                }
            }

            @Override
            public void mouseExited(java.awt.event.MouseEvent e) {

                if (!active) {
                    button.setForeground(new Color(220, 230, 242));
                    button.repaint();
                }
            }
        });

        button.addActionListener(e -> action.run());

        side.add(button);
        side.add(Box.createVerticalStrut(5));
    }

    // ================= MAIN CONTENT =================

    private JPanel mainContent() {

        JPanel outer = new JPanel(new BorderLayout());

        outer.setBackground(BG);
        outer.setBorder(new EmptyBorder(28, 32, 24, 32));

        JPanel page = new JPanel();

        page.setOpaque(false);
        page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));

        JPanel top = new JPanel(new BorderLayout());
        top.setOpaque(false);

        JPanel greeting = new JPanel();

        greeting.setOpaque(false);
        greeting.setLayout(new BoxLayout(greeting, BoxLayout.Y_AXIS));

        JLabel hello = new JLabel("Welcome back, " + user.fullName());

        hello.setForeground(TEXT);
        hello.setFont(new Font("Segoe UI", Font.BOLD, 28));

        JLabel subtitle = new JLabel(
                "Here's your business overview for today."
        );

        subtitle.setForeground(MUTED);
        subtitle.setFont(new Font("Segoe UI", Font.PLAIN, 14));

        greeting.add(hello);
        greeting.add(Box.createVerticalStrut(7));
        greeting.add(subtitle);

        JPanel datePill = new JPanel(
                new FlowLayout(FlowLayout.CENTER, 12, 9)
        );

        datePill.setBackground(Color.WHITE);

        datePill.setBorder(
                BorderFactory.createCompoundBorder(
                        BorderFactory.createLineBorder(LINE),
                        new EmptyBorder(2, 4, 2, 4)
                )
        );

        JLabel date = new JLabel(
                LocalDate.now().format(
                        DateTimeFormatter.ofPattern("EEE, dd MMM yyyy")
                )
        );

        date.setForeground(new Color(75, 93, 115));
        date.setFont(new Font("Segoe UI", Font.BOLD, 12));

        datePill.add(date);

        top.add(greeting, BorderLayout.WEST);
        top.add(datePill, BorderLayout.EAST);

        top.setAlignmentX(LEFT_ALIGNMENT);

        page.add(top);
        page.add(Box.createVerticalStrut(24));

        // ================= BANNER =================

        JPanel banner = new RoundedPanel(
                20,
                new Color(19, 50, 76)
        );

        banner.setLayout(new BorderLayout(18, 0));
        banner.setBorder(new EmptyBorder(22, 24, 22, 24));

        JPanel bannerText = new JPanel();

        bannerText.setOpaque(false);
        bannerText.setLayout(new BoxLayout(bannerText, BoxLayout.Y_AXIS));

        JLabel bannerTitle = new JLabel(
                "Your store. One smart workspace."
        );

        bannerTitle.setForeground(Color.WHITE);
        bannerTitle.setFont(new Font("Segoe UI", Font.BOLD, 20));

        JLabel bannerSub = new JLabel(
                "Manage billing, stock, purchases and your daily operations."
        );

        bannerSub.setForeground(new Color(193, 213, 230));
        bannerSub.setFont(new Font("Segoe UI", Font.PLAIN, 13));

        bannerText.add(bannerTitle);
        bannerText.add(Box.createVerticalStrut(7));
        bannerText.add(bannerSub);

        JButton startBill = new JButton("Start new bill  →");

        startBill.setBackground(TEAL);
        startBill.setForeground(Color.WHITE);
        startBill.setFont(new Font("Segoe UI", Font.BOLD, 13));
        startBill.setFocusPainted(false);
        startBill.setBorder(new EmptyBorder(12, 18, 12, 18));
        startBill.setOpaque(true);
        startBill.setBorderPainted(false);

        startBill.addActionListener(e -> openBilling());

        banner.add(bannerText, BorderLayout.CENTER);
        banner.add(startBill, BorderLayout.EAST);

        banner.setAlignmentX(LEFT_ALIGNMENT);

        page.add(banner);
        page.add(Box.createVerticalStrut(24));

        // ================= BUSINESS OVERVIEW =================

        JPanel overview = sectionHeading(
                "Business overview",
                "Quick snapshot"
        );

        overview.setAlignmentX(LEFT_ALIGNMENT);

        page.add(overview);
        page.add(Box.createVerticalStrut(13));

        JPanel metrics = new JPanel(
                new GridLayout(1, 3, 16, 0)
        );

        metrics.setOpaque(false);

        metrics.add(metric(
                "TODAY'S SALES",
                "₹ 0.00",
                "Sales total",
                TEAL,
                "₹"
        ));

        metrics.add(metric(
                "PURCHASES",
                "₹ 0.00",
                "Purchase total",
                new Color(69, 112, 190),
                "P"
        ));

        metrics.add(metric(
                "LOW STOCK ITEMS",
                "0",
                "Needs attention",
                new Color(220, 147, 45),
                "!"
        ));

        metrics.setAlignmentX(LEFT_ALIGNMENT);

        page.add(metrics);
        page.add(Box.createVerticalStrut(26));

        // ================= QUICK ACCESS =================

        JPanel shortcuts = sectionHeading(
                "Quick access",
                "Frequently used modules"
        );

        shortcuts.setAlignmentX(LEFT_ALIGNMENT);

        page.add(shortcuts);
        page.add(Box.createVerticalStrut(13));

        JPanel cards = new JPanel(
                new GridLayout(0, 2, 16, 16)
        );

        cards.setOpaque(false);

        cards.add(actionCard(
                "Sales Billing",
                "Create bills, scan items and print receipts",
                "Open billing",
                TEAL,
                "B",
                this::openBilling
        ));

        if (user.isAdmin()) {

            cards.add(actionCard(
                    "Invoice Reports",
                    "View invoices, payment status, outstanding balance and sales details",
                    "View invoices",
                    new Color(0, 150, 143),
                    "I",
                    this::openInvoiceReports
            ));

            cards.add(actionCard(
                    "Product Management",
                    "Add products, update prices and maintain items",
                    "Manage products",
                    new Color(66, 105, 174),
                    "P",
                    () -> new ProductFrame().setVisible(true)
            ));

            cards.add(actionCard(
                    "Inventory Masters",
                    "Groups, brands, sections, racks and tax rates",
                    "Open masters",
                    new Color(117, 83, 172),
                    "M",
                    () -> new MasterManagementFrame().setVisible(true)
            ));

            cards.add(actionCard(
                    "User Management",
                    "Staff accounts, roles and access permissions",
                    "Manage users",
                    new Color(45, 135, 105),
                    "U",
                    () -> new UserManagementFrame().setVisible(true)
            ));

            cards.add(actionCard(
                    "Purchase Management",
                    "Purchase orders and supplier goods receiving",
                    "Manage purchases",
                    new Color(201, 126, 44),
                    "P",
                    () -> new PurchaseManagementFrame().setVisible(true)
            ));

            cards.add(actionCard(
                    "Ledger Creation",
                    "Manage customers, suppliers and account balances",
                    "Manage ledgers",
                    new Color(0, 150, 143),
                    "L",
                    () -> new LedgerFrame().setVisible(true)
            ));

            cards.add(actionCard(
                    "Customer Management",
                    "Manage customers, contact details and balances",
                    "Manage customers",
                    new Color(0, 150, 143),
                    "C",
                    () -> new CustomerFrame().setVisible(true)
            ));

            cards.add(actionCard(
                    "Supplier Management",
                    "Manage suppliers, GSTIN and account balances",
                    "Manage suppliers",
                    new Color(45, 105, 175),
                    "S",
                    () -> new SupplierFrame().setVisible(true)
            ));

            // DELIVERY CHALLAN CREATION

            cards.add(actionCard(
                    "Delivery Challan",
                    "Prepare goods for delivery and save a DC draft",
                    "Create DC",
                    new Color(45, 105, 175),
                    "D",
                    this::openDeliveryChallan
            ));

            // DELIVERY CHALLAN REGISTER

            cards.add(actionCard(
                    "DC Register",
                    "View delivery challans, dispatch, delivery and convert DC into invoice",
                    "Manage DC",
                    new Color(0, 150, 143),
                    "R",
                    this::openDeliveryChallanRegister
            ));

            cards.add(actionCard(
                    "Reports & Analytics",
                    "Generate sales, item-wise, payment, GST, purchase, stock and DC reports",
                    "Open reports",
                    new Color(0, 150, 143),
                    "R",
                    this::openReports
            ));

            cards.add(actionCard(
                    "Shop Settings",
                    "Update shop name, address, contact details and GSTIN used across documents",
                    "Manage shop details",
                    new Color(66, 105, 174),
                    "S",
                    this::openShopSettings
            ));
        }

        cards.setAlignmentX(LEFT_ALIGNMENT);

        page.add(cards);
        page.add(Box.createVerticalStrut(18));

        JLabel footer = new JLabel(
                "SmartPOS  •  Retail management workspace"
        );

        footer.setForeground(new Color(148, 160, 176));
        footer.setFont(new Font("Segoe UI", Font.PLAIN, 11));
        footer.setAlignmentX(LEFT_ALIGNMENT);

        page.add(footer);

        JScrollPane scroll = new JScrollPane(page);

        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        scroll.getVerticalScrollBar().setUnitIncrement(18);

        outer.add(scroll, BorderLayout.CENTER);

        return outer;
    }

    // ================= INVOICE REPORT NAVIGATION =================

    private void openInvoiceReports() {

        if (!user.isAdmin()) {
            JOptionPane.showMessageDialog(
                    this,
                    "You do not have permission to access Invoice Reports.",
                    "Access denied",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        InvoiceReportFrame frame = new InvoiceReportFrame();

        frame.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    // ================= REPORTS NAVIGATION =================

    private void openReports() {

        if (!user.isAdmin()) {
            JOptionPane.showMessageDialog(
                    this,
                    "You do not have permission to access Reports & Analytics.",
                    "Access denied",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        ReportsDashboardFrame frame = new ReportsDashboardFrame();
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    // ================= SHOP SETTINGS NAVIGATION =================

    private void openShopSettings() {
        if (!user.isAdmin()) {
            JOptionPane.showMessageDialog(this,
                    "You do not have permission to access Shop Settings.",
                    "Access denied", JOptionPane.WARNING_MESSAGE);
            return;
        }
        ShopSettingsFrame frame = new ShopSettingsFrame();
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    // ================= DELIVERY CHALLAN NAVIGATION =================

    private void openDeliveryChallan() {

        DeliveryChallanFrame frame = new DeliveryChallanFrame();

        frame.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    // ================= DC REGISTER NAVIGATION =================

    private void openDeliveryChallanRegister() {

        if (!user.isAdmin()) {
            JOptionPane.showMessageDialog(
                    this,
                    "You do not have permission to access DC Register.",
                    "Access denied",
                    JOptionPane.WARNING_MESSAGE
            );
            return;
        }

        DeliveryChallanRegisterFrame frame =
                new DeliveryChallanRegisterFrame();

        frame.setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        frame.setLocationRelativeTo(this);
        frame.setVisible(true);
    }

    // ================= SECTION HEADING =================

    private JPanel sectionHeading(String title, String hint) {

        JPanel p = new JPanel(new BorderLayout());

        p.setOpaque(false);

        JPanel labels = new JPanel();

        labels.setOpaque(false);
        labels.setLayout(new BoxLayout(labels, BoxLayout.Y_AXIS));

        JLabel t = new JLabel(title);

        t.setForeground(TEXT);
        t.setFont(new Font("Segoe UI", Font.BOLD, 17));

        JLabel h = new JLabel(hint);

        h.setForeground(MUTED);
        h.setFont(new Font("Segoe UI", Font.PLAIN, 12));

        labels.add(t);
        labels.add(Box.createVerticalStrut(3));
        labels.add(h);

        p.add(labels, BorderLayout.WEST);

        return p;
    }

    // ================= METRIC CARD =================

    private JPanel metric(
            String title,
            String value,
            String description,
            Color accent,
            String symbol
    ) {

        JPanel card = new RoundedPanel(16, Color.WHITE);

        card.setBorder(new EmptyBorder(18, 18, 17, 18));
        card.setLayout(new BorderLayout(12, 0));

        JPanel icon = new RoundedPanel(
                12,
                new Color(
                        accent.getRed(),
                        accent.getGreen(),
                        accent.getBlue(),
                        22
                )
        );

        icon.setPreferredSize(new Dimension(42, 42));
        icon.setLayout(new BorderLayout());

        JLabel glyph = new JLabel(symbol, SwingConstants.CENTER);

        glyph.setForeground(accent);
        glyph.setFont(new Font("Segoe UI", Font.BOLD, 18));

        icon.add(glyph);

        JPanel texts = new JPanel();

        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));

        JLabel name = new JLabel(title);

        name.setForeground(MUTED);
        name.setFont(new Font("Segoe UI", Font.BOLD, 10));

        JLabel number = new JLabel(value);

        number.setForeground(TEXT);
        number.setFont(new Font("Segoe UI", Font.BOLD, 25));

        JLabel desc = new JLabel(description);

        desc.setForeground(new Color(148, 160, 176));
        desc.setFont(new Font("Segoe UI", Font.PLAIN, 11));

        texts.add(name);
        texts.add(Box.createVerticalStrut(9));
        texts.add(number);
        texts.add(Box.createVerticalStrut(5));
        texts.add(desc);

        card.add(icon, BorderLayout.WEST);
        card.add(texts, BorderLayout.CENTER);

        return card;
    }

    // ================= ACTION CARD =================

    private JPanel actionCard(
            String title,
            String desc,
            String button,
            Color accent,
            String letter,
            Runnable action
    ) {

        JPanel card = new RoundedPanel(16, Color.WHITE);

        card.setBorder(new EmptyBorder(18, 18, 18, 18));
        card.setLayout(new BorderLayout(14, 0));

        JPanel badge = new RoundedPanel(
                13,
                new Color(
                        accent.getRed(),
                        accent.getGreen(),
                        accent.getBlue(),
                        22
                )
        );

        badge.setPreferredSize(new Dimension(46, 46));
        badge.setLayout(new BorderLayout());

        JLabel symbol = new JLabel(letter, SwingConstants.CENTER);

        symbol.setForeground(accent);
        symbol.setFont(new Font("Segoe UI", Font.BOLD, 17));

        badge.add(symbol);

        JPanel detail = new JPanel();

        detail.setOpaque(false);
        detail.setLayout(new BoxLayout(detail, BoxLayout.Y_AXIS));

        JLabel name = new JLabel(title);

        name.setForeground(TEXT);
        name.setFont(new Font("Segoe UI", Font.BOLD, 15));

        JLabel description = new JLabel(
                "<html><div style='width:290px'>" + desc + "</div></html>"
        );

        description.setForeground(MUTED);
        description.setFont(new Font("Segoe UI", Font.PLAIN, 12));

        JButton open = new JButton(button + "  →");

        open.setForeground(accent);

        open.setBackground(
                new Color(
                        accent.getRed(),
                        accent.getGreen(),
                        accent.getBlue(),
                        18
                )
        );

        open.setFont(new Font("Segoe UI", Font.BOLD, 12));
        open.setFocusPainted(false);
        open.setBorder(new EmptyBorder(9, 13, 9, 13));
        open.setOpaque(true);
        open.setBorderPainted(false);
        open.setAlignmentX(LEFT_ALIGNMENT);

        open.addActionListener(e -> action.run());

        detail.add(name);
        detail.add(Box.createVerticalStrut(7));
        detail.add(description);
        detail.add(Box.createVerticalStrut(13));
        detail.add(open);

        card.add(badge, BorderLayout.WEST);
        card.add(detail, BorderLayout.CENTER);

        return card;
    }

    // ================= COMING SOON CARD =================

    private JPanel comingCard(
            String title,
            String desc,
            String status,
            String letter
    ) {

        JPanel card = new RoundedPanel(
                16,
                new Color(250, 251, 253)
        );

        card.setBorder(new EmptyBorder(18, 18, 18, 18));
        card.setLayout(new BorderLayout(14, 0));

        JPanel badge = new RoundedPanel(
                13,
                new Color(232, 237, 244)
        );

        badge.setPreferredSize(new Dimension(46, 46));
        badge.setLayout(new BorderLayout());

        JLabel symbol = new JLabel(letter, SwingConstants.CENTER);

        symbol.setForeground(new Color(122, 140, 160));
        symbol.setFont(new Font("Segoe UI", Font.BOLD, 17));

        badge.add(symbol);

        JPanel detail = new JPanel();

        detail.setOpaque(false);
        detail.setLayout(new BoxLayout(detail, BoxLayout.Y_AXIS));

        JLabel name = new JLabel(title);

        name.setForeground(TEXT);
        name.setFont(new Font("Segoe UI", Font.BOLD, 15));

        JLabel description = new JLabel(
                "<html><div style='width:290px'>" + desc + "</div></html>"
        );

        description.setForeground(MUTED);
        description.setFont(new Font("Segoe UI", Font.PLAIN, 12));

        JLabel label = new JLabel(status);

        label.setForeground(new Color(126, 140, 157));
        label.setFont(new Font("Segoe UI", Font.BOLD, 10));
        label.setBorder(new EmptyBorder(7, 0, 0, 0));

        detail.add(name);
        detail.add(Box.createVerticalStrut(7));
        detail.add(description);
        detail.add(label);

        card.add(badge, BorderLayout.WEST);
        card.add(detail, BorderLayout.CENTER);

        return card;
    }

    // ================= ROUNDED PANEL =================

    private static class RoundedPanel extends JPanel {

        private final int radius;
        private final Color fill;

        RoundedPanel(int radius, Color fill) {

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

            g2.setColor(fill);

            g2.fillRoundRect(
                    0,
                    0,
                    getWidth() - 1,
                    getHeight() - 1,
                    radius,
                    radius
            );

            g2.setColor(new Color(224, 231, 239));

            g2.drawRoundRect(
                    0,
                    0,
                    getWidth() - 1,
                    getHeight() - 1,
                    radius,
                    radius
            );

            g2.dispose();

            super.paintComponent(g);
        }
    }

    // ================= BILLING =================

    private void openBilling() {

        setVisible(false);

        BillingFrame frame = new BillingFrame();

        frame.setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        frame.addWindowListener(new WindowAdapter() {

            @Override
            public void windowClosed(WindowEvent e) {

                if (UserSession.current() != null) {
                    setVisible(true);
                }
            }
        });

        frame.setVisible(true);
    }

    // ================= LOGOUT =================

    private void logout() {

        UserSession.end();

        new LoginFrame().setVisible(true);

        dispose();
    }
}
