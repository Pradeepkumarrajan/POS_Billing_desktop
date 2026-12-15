package com.pos.ui;

import com.pos.dao.AccountDao;
import com.pos.dao.ShopLogoDao;
import com.pos.db.Database;
import com.pos.dao.ShopProfileDao;
import com.pos.model.ShopProfile;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.image.BufferedImage;
import java.awt.print.PageFormat;
import java.awt.print.Paper;
import java.awt.print.Printable;
import java.awt.print.PrinterException;
import java.awt.print.PrinterJob;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.prefs.Preferences;

/**
 * Prints one invoice (A4 invoice or 80 mm receipt) for any saved bill, with a
 * preview.
 */
final class InvoicePrinter {

    private static final Color NAVY = new Color(15, 29, 49);
    private static final Color TEAL = new Color(0, 150, 143);
    private static final Color BG = new Color(244, 247, 251);
    private static final Color TEXT = new Color(34, 48, 68);
    private static final Color LINE = new Color(229, 235, 242);

    private static final Preferences PREFS = Preferences.userNodeForPackage(InvoicePrinter.class);
    private static final DateTimeFormatter DT = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");
    private static final double RECEIPT_W = 226.77;   // 80 mm roll

    private InvoicePrinter() {
    }

    private static volatile ShopProfile profile = ShopProfile.empty();

    /**
     * Reads the latest Shop Settings every time an invoice is opened.
     */
    private static volatile ShopLogoDao.Logo logo;

    /** Reads the latest Shop Settings (details + logo) every time an invoice is opened. */
    private static void refreshProfile() {
        try {
            ShopProfile p = new ShopProfileDao().get();
            profile = p == null ? ShopProfile.empty() : p;
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            profile = ShopProfile.empty();
        }
        try {
            logo = new ShopLogoDao().get();
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            logo = null;
        }
    }

    private static BufferedImage invoiceLogo() {
        ShopLogoDao.Logo l = logo;
        return l != null && l.onInvoice() ? l.image() : null;
    }

    private static BufferedImage receiptLogo() {
        ShopLogoDao.Logo l = logo;
        return l != null && l.onReceipt() ? l.image() : null;
    }

    /** Draws the logo scaled to fit inside maxW x maxH; returns the drawn {width, height}. */
    private static double[] drawLogo(Graphics2D g2, BufferedImage img, double x, double y, double maxW, double maxH) {
        double s = Math.min(maxW / img.getWidth(), maxH / img.getHeight());
        double w = img.getWidth() * s, h = img.getHeight() * s;
        Object old = g2.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g2.drawImage(img, (int) Math.round(x), (int) Math.round(y), (int) Math.round(w), (int) Math.round(h), null);
        if (old != null) g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, old);
        return new double[]{w, h};
    }

    /**
     * Shop header lines: name, address, contact, GSTIN (empty lines are
     * skipped).
     */
    private static String[] shopLines() {
        ShopProfile p = profile;
        String name = p.shopName() == null || p.shopName().isBlank()
                ? "Your Shop Name  (set it in Settings > Shop Settings)" : p.shopName().trim();
        return new String[]{name, p.fullAddress(), p.contactLine(), p.gstLine()};
    }

    private static String footerText() {
        String f = profile.footerMessage();
        return f == null || f.isBlank() ? "Thank you for your business!" : f.trim();
    }

    /**
     * GST registered shops print TAX INVOICE, others print INVOICE.
     */
    private static String docTitle() {
        String g = profile.gstin();
        return g == null || g.isBlank() ? "INVOICE" : "TAX INVOICE";
    }

    private static String[] cleanShop() {
        List<String> out = new ArrayList<>();
        for (String s : shopLines()) {
            if (s != null && !s.isBlank()) {
                out.add(s.trim());
            }
        }
        if (out.isEmpty()) {
            out.add("Invoice");
        }
        return out.toArray(new String[0]);
    }

    // =====================================================================
    //  DATA
    // =====================================================================
    private record Item(String name, BigDecimal qty, String unit, BigDecimal rate, BigDecimal discount,
            BigDecimal taxPct, BigDecimal amount) {

    }

    private record Pay(String mode, BigDecimal amount) {

    }

    private record Invoice(String id, String no, long createdAt, String cashier,
            BigDecimal subtotal, BigDecimal discount, BigDecimal tax, BigDecimal roundOff,
            BigDecimal total, BigDecimal paid, String customer, String phone,
            String address, String gstin, List<Item> items, List<Pay> pays) {

        BigDecimal balance() {
            return total.subtract(paid).max(BigDecimal.ZERO);
        }

        String status() {
            return balance().signum() == 0 ? "PAID" : paid.signum() > 0 ? "PARTIAL" : "UNPAID";
        }

        String when() {
            return Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()).format(DT);
        }

        String customerName() {
            return customer == null || customer.isBlank() ? "Walk-in Customer" : customer;
        }

        /**
         * "Items: 3 Qty: 5.5 kg, 2 Nos"
         */
        String qtySummary() {
            Map<String, BigDecimal> byUnit = new LinkedHashMap<>();
            for (Item it : items) {
                byUnit.merge(it.unit(), it.qty(), BigDecimal::add);
            }
            StringBuilder sb = new StringBuilder("Items: " + items.size() + "     Qty: ");
            boolean first = true;
            for (Map.Entry<String, BigDecimal> e : byUnit.entrySet()) {
                sb.append(first ? "" : ", ").append(qty(e.getValue())).append(' ').append(e.getKey());
                first = false;
            }
            return sb.toString();
        }
    }

    private static BigDecimal dec(String s) {
        try {
            return s == null || s.isBlank() ? BigDecimal.ZERO : new BigDecimal(s.trim());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    private static String money(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String qty(BigDecimal v) {
        BigDecimal s = v.stripTrailingZeros();
        return (s.scale() < 0 ? s.setScale(0) : s).toPlainString();
    }

    private static String unitOf(String raw) {
        return raw == null || raw.isBlank() ? "Nos" : raw.trim();
    }

    private static Invoice load(String billId) {
        AccountDao.ensureSchema();
        try ( Connection c = Database.get()) {
            String no = "", cashier = "";
            long at = 0;
            BigDecimal sub = BigDecimal.ZERO, disc = BigDecimal.ZERO, tax = BigDecimal.ZERO,
                    ro = BigDecimal.ZERO, total = BigDecimal.ZERO;

            try ( PreparedStatement ps = c.prepareStatement(
                    "SELECT bill_no, COALESCE(cashier,''), created_at, COALESCE(subtotal,'0'), COALESCE(discount,'0'), "
                    + "COALESCE(tax_total,'0'), COALESCE(round_off,'0'), COALESCE(grand_total,'0') FROM bill WHERE id = ?")) {
                ps.setString(1, billId);
                try ( ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) {
                        throw new IllegalArgumentException("Invoice not found.");
                    }
                    no = rs.getString(1);
                    cashier = rs.getString(2);
                    at = rs.getLong(3);
                    sub = dec(rs.getString(4));
                    disc = dec(rs.getString(5));
                    tax = dec(rs.getString(6));
                    ro = dec(rs.getString(7));
                    total = dec(rs.getString(8));
                }
            }

            List<Item> items = new ArrayList<>();
            try ( PreparedStatement ps = c.prepareStatement(
                    "SELECT COALESCE(bi.product_name,''), COALESCE(bi.qty,'0'), COALESCE(bi.rate,'0'), "
                    + "COALESCE(bi.discount,'0'), COALESCE(bi.tax_percent,'0'), COALESCE(bi.line_total,'0'), "
                    + "CASE WHEN CAST(COALESCE(bi.pack_size,'1') AS DECIMAL(18,3)) > 1 THEN 'BOX' ELSE COALESCE(p.unit,'') END "
                    + "FROM bill_item bi LEFT JOIN product p ON p.id = bi.product_id "
                    + "WHERE bi.bill_id = ? ORDER BY bi.seq")) {
                ps.setString(1, billId);
                try ( ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        items.add(new Item(rs.getString(1), dec(rs.getString(2)), unitOf(rs.getString(7)),
                                dec(rs.getString(3)), dec(rs.getString(4)), dec(rs.getString(5)),
                                dec(rs.getString(6))));
                    }
                }
            }

            List<Pay> pays = new ArrayList<>();
            BigDecimal paid = BigDecimal.ZERO;
            try ( PreparedStatement ps = c.prepareStatement(
                    "SELECT COALESCE(mode,''), COALESCE(amount,'0') FROM payment WHERE bill_id = ? ORDER BY seq")) {
                ps.setString(1, billId);
                try ( ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        BigDecimal a = dec(rs.getString(2));
                        pays.add(new Pay(rs.getString(1), a));
                        paid = paid.add(a);
                    }
                }
            }

            String name = "", phone = "", address = "", gstin = "";
            try ( PreparedStatement ps = c.prepareStatement(
                    "SELECT COALESCE(l.name,''), COALESCE(l.phone,''), COALESCE(l.address,''), COALESCE(l.gstin,'') "
                    + "FROM acct_bill_customer bc JOIN ledger_master l ON l.id = bc.customer_id WHERE bc.bill_id = ?")) {
                ps.setString(1, billId);
                try ( ResultSet rs = ps.executeQuery()) {
                    if (rs.next()) {
                        name = rs.getString(1);
                        phone = rs.getString(2);
                        address = rs.getString(3).replaceAll("\\s*[\\r\\n]+\\s*", ", ");
                        gstin = rs.getString(4);
                    }
                }
            }

            return new Invoice(billId, no, at, cashier, sub, disc, tax, ro, total, paid,
                    name, phone, address, gstin, items, pays);
        } catch (SQLException e) {
            throw new RuntimeException("Could not load the invoice", e);
        }
    }

    // =====================================================================
    //  PREVIEW DIALOG
    // =====================================================================
    private record Layout(Printable printable, PageFormat format, int pages) {

    }

    private static Layout buildLayout(Invoice inv, boolean receipt) {
        String[] shop = cleanShop();
        if (receipt) {
            Receipt r = new Receipt(inv, shop);
            Paper p = new Paper();
            p.setSize(RECEIPT_W, r.height);
            p.setImageableArea(6, 6, RECEIPT_W - 12, r.height - 12);
            PageFormat pf = new PageFormat();
            pf.setPaper(p);
            pf.setOrientation(PageFormat.PORTRAIT);
            return new Layout(r, pf, 1);
        }
        A4 a = new A4(inv, shop);
        Paper p = new Paper();
        double w = 595.28, h = 841.89, m = 36;
        p.setSize(w, h);
        p.setImageableArea(m, m, w - 2 * m, h - 2 * m);
        PageFormat pf = new PageFormat();
        pf.setPaper(p);
        pf.setOrientation(PageFormat.PORTRAIT);
        return new Layout(a, pf, a.pages(pf.getImageableHeight()));
    }

    /**
     * Opens the preview for the saved bill; the user can switch format and
     * print.
     */
    static void print(Component parent, String billId) {
        refreshProfile();
        Invoice inv;

        try {
            inv = load(billId);
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            JOptionPane.showMessageDialog(parent, ex.getMessage(), "Print Invoice", JOptionPane.ERROR_MESSAGE);
            return;
        }

        Window owner = parent instanceof Window w ? w : SwingUtilities.getWindowAncestor(parent);
        JDialog d = new JDialog(owner, "Print Invoice - " + inv.no(), Dialog.ModalityType.APPLICATION_MODAL);
        d.getContentPane().setBackground(BG);
        d.setLayout(new BorderLayout());

        JPanel head = new JPanel();
        head.setBackground(NAVY);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        head.setBorder(new EmptyBorder(14, 24, 14, 24));
        head.add(label("PRINT INVOICE", font(Font.BOLD, 10), new Color(119, 200, 190)));
        head.add(Box.createVerticalStrut(3));
        head.add(label(inv.no(), font(Font.BOLD, 20), Color.WHITE));
        head.add(Box.createVerticalStrut(2));
        head.add(label(inv.customerName() + "     |     " + inv.when() + "     |     Total: Rs. " + money(inv.total()),
                font(Font.PLAIN, 12), new Color(190, 210, 228)));

        JLabel image = new JLabel();
        JPanel holder = new JPanel(new GridBagLayout());
        holder.setBackground(new Color(86, 96, 110));
        holder.setBorder(new EmptyBorder(18, 18, 18, 18));
        holder.add(image);
        JScrollPane sp = new JScrollPane(holder);
        sp.setBorder(null);
        sp.getVerticalScrollBar().setUnitIncrement(24);

        JRadioButton a4 = new JRadioButton("A4 Invoice");
        JRadioButton rec = new JRadioButton("Receipt (80 mm)");
        boolean startReceipt = PREFS.getBoolean("receipt", false);
        a4.setSelected(!startReceipt);
        rec.setSelected(startReceipt);
        ButtonGroup bg = new ButtonGroup();
        bg.add(a4);
        bg.add(rec);
        for (JRadioButton rb : new JRadioButton[]{a4, rec}) {
            rb.setOpaque(false);
            rb.setFocusable(false);
            rb.setFont(font(Font.BOLD, 13));
            rb.setForeground(TEXT);
        }

        Layout[] cur = new Layout[1];
        int[] index = {0};
        JLabel pageInfo = label(" ", font(Font.BOLD, 13), TEXT);
        Btn prev = Btn.soft("◄  Previous");
        Btn next = Btn.soft("Next  ►");
        Btn close = Btn.soft("Close");
        Btn print = Btn.primary("Print");

        Runnable show = () -> {
            Layout l = cur[0];
            double s = rec.isSelected() ? 2.0 : 1.1;
            BufferedImage img = new BufferedImage((int) (l.format().getWidth() * s),
                    (int) (l.format().getHeight() * s), BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, img.getWidth(), img.getHeight());
            g.scale(s, s);
            try {
                l.printable().print(g, l.format(), index[0]);
            } catch (PrinterException ignored) {
                // preview only
            }
            g.dispose();
            image.setIcon(new ImageIcon(img));
            pageInfo.setText("Page " + (index[0] + 1) + " of " + l.pages());
            prev.setEnabled(index[0] > 0);
            next.setEnabled(index[0] < l.pages() - 1);
        };

        Runnable rebuild = () -> {
            cur[0] = buildLayout(inv, rec.isSelected());
            index[0] = 0;
            PREFS.putBoolean("receipt", rec.isSelected());
            show.run();
        };
        a4.addActionListener(e -> rebuild.run());
        rec.addActionListener(e -> rebuild.run());
        prev.addActionListener(e -> {
            index[0]--;
            show.run();
        });
        next.addActionListener(e -> {
            index[0]++;
            show.run();
        });
        close.addActionListener(e -> d.dispose());
        print.addActionListener(e -> {
            try {
                PrinterJob job = PrinterJob.getPrinterJob();
                job.setJobName("Invoice " + inv.no());
                job.setPrintable(cur[0].printable(), job.validatePage(cur[0].format()));
                if (job.printDialog()) {
                    job.print();
                    d.dispose();
                }
            } catch (PrinterException ex) {
                JOptionPane.showMessageDialog(d, "Unable to print: " + ex.getMessage(),
                        "Print Error", JOptionPane.ERROR_MESSAGE);
            }
        });

        JPanel left = new JPanel(new FlowLayout(FlowLayout.LEFT, 10, 0));
        left.setOpaque(false);
        left.add(a4);
        left.add(rec);
        left.add(prev);
        left.add(next);
        left.add(pageInfo);
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 0));
        right.setOpaque(false);
        right.add(close);
        right.add(print);
        JPanel foot = new JPanel(new BorderLayout());
        foot.setBackground(Color.WHITE);
        foot.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createMatteBorder(1, 0, 0, 0, LINE), new EmptyBorder(10, 24, 10, 24)));
        foot.add(left, BorderLayout.WEST);
        foot.add(right, BorderLayout.EAST);

        d.add(head, BorderLayout.NORTH);
        d.add(sp, BorderLayout.CENTER);
        d.add(foot, BorderLayout.SOUTH);
        d.getRootPane().registerKeyboardAction(e -> d.dispose(),
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0), JComponent.WHEN_IN_FOCUSED_WINDOW);

        rebuild.run();
        Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
        d.setSize(Math.min(screen.width - 80, 900), Math.min(screen.height - 80, 940));
        d.setLocationRelativeTo(parent);
        d.setVisible(true);
    }

    private static Font font(int style, int size) {
        return new Font("Segoe UI", style, size);
    }

    private static JLabel label(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        return l;
    }

    private static class Btn extends JButton {

        private final Color bg, hoverBg;
        private boolean hover;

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
            setFont(font(Font.BOLD, 13));
            setBorder(new EmptyBorder(10, 20, 10, 20));
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent e) {
                    hover = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent e) {
                    hover = false;
                    repaint();
                }
            });
        }

        static Btn primary(String t) {
            return new Btn(t, TEAL, new Color(0, 128, 122), Color.WHITE);
        }

        static Btn soft(String t) {
            return new Btn(t, new Color(240, 244, 249), new Color(225, 243, 241), TEXT);
        }

        @Override
        protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(hover ? hoverBg : bg);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 12, 12);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // =====================================================================
    //  DRAWING HELPERS
    // =====================================================================
    private static String fit(String s, FontMetrics fm, double max) {
        if (s == null) {
            return "";
        }
        if (fm.stringWidth(s) <= max) {
            return s;
        }
        String e = "...";
        while (s.length() > 1 && fm.stringWidth(s + e) > max) {
            s = s.substring(0, s.length() - 1);
        }
        return s + e;
    }

    private static void left(Graphics2D g, String s, double x, double y, Font f, Color c, double maxW) {
        g.setFont(f);
        g.setColor(c);
        g.drawString(fit(s, g.getFontMetrics(), maxW), (float) x, (float) y);
    }

    private static void right(Graphics2D g, String s, double xRight, double y, Font f, Color c) {
        g.setFont(f);
        g.setColor(c);
        g.drawString(s, (float) (xRight - g.getFontMetrics().stringWidth(s)), (float) y);
    }

    private static void center(Graphics2D g, String s, double w, double y, Font f, Color c) {
        g.setFont(f);
        g.setColor(c);
        String t = fit(s, g.getFontMetrics(), w);
        g.drawString(t, (float) ((w - g.getFontMetrics().stringWidth(t)) / 2), (float) y);
    }

    private static Color statusColor(String st) {
        return "PAID".equals(st) ? new Color(30, 120, 80)
                : "UNPAID".equals(st) ? new Color(190, 55, 55) : new Color(190, 120, 20);
    }

    private static void hints(Graphics2D g2) {
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
    }

    // =====================================================================
    //  A4 INVOICE
    // =====================================================================
    private static final class A4 implements Printable {

        private static final double ROW = 22, HEAD = 24, FOOT = 28, TOP0 = 205, TOP1 = 44, TOT = 215;
        private static final Color P_TEAL = new Color(0, 130, 124);
        private static final Color P_GRAY = new Color(110, 120, 135);
        private static final Color P_LINE = new Color(205, 212, 222);
        private static final Color P_DARK = new Color(25, 35, 50);

        private static final int LEFT = 0, CENTER = 1, RIGHT = 2;

        private final Invoice inv;
        private final String[] shop;
        private final String[] heads = {"S.NO", "ITEM", "QTY", "UNIT", "RATE", "DISC", "TAX %", "AMOUNT"};
        private final double[] weights = {0.55, 4.0, 0.95, 0.8, 1.2, 1.0, 0.9, 1.5};
        private final int[] align = {CENTER, LEFT, RIGHT, CENTER, RIGHT, RIGHT, RIGHT, RIGHT};

        A4(Invoice inv, String[] shop) {
            this.inv = inv;
            this.shop = shop;
        }

        private int c0(double h) {
            return Math.max(1, (int) ((h - TOP0 - HEAD - FOOT) / ROW));
        }

        private int c1(double h) {
            return Math.max(1, (int) ((h - TOP1 - HEAD - FOOT) / ROW));
        }

        int pages(double h) {
            int n = inv.items().size(), a = c0(h), b = c1(h), p;
            double remaining;
            if (n <= a) {
                p = 1;
                remaining = h - TOP0 - HEAD - n * ROW - FOOT;
            } else {
                int rest = n - a;
                p = 1 + (int) Math.ceil(rest / (double) b);
                int last = rest - (p - 2) * b;
                remaining = h - TOP1 - HEAD - last * ROW - FOOT;
            }
            if (remaining < TOT) {
                p++;
            }
            return p;
        }

        @Override
        public int print(Graphics g, PageFormat pf, int page) {
            double w = pf.getImageableWidth(), h = pf.getImageableHeight();
            int pages = pages(h);
            if (page >= pages) {
                return NO_SUCH_PAGE;
            }

            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(pf.getImageableX(), pf.getImageableY());
            hints(g2);

            int n = inv.items().size(), a = c0(h), b = c1(h);
            int start, end;
            double top;
            if (page == 0) {
                start = 0;
                end = Math.min(n, a);
                top = TOP0;
                header(g2, w);
            } else {
                start = Math.min(n, a + (page - 1) * b);
                end = Math.min(n, start + b);
                top = TOP1;
                left(g2, shop[0] + "  -  Invoice " + inv.no() + " (continued)", 0, 16,
                        new Font("SansSerif", Font.BOLD, 10), P_DARK, w);
                g2.setColor(P_LINE);
                g2.drawLine(0, 26, (int) w, 26);
            }

            double sumW = 0;
            for (double x : weights) {
                sumW += x;
            }
            double[] colX = new double[weights.length + 1];
            for (int i = 0; i < weights.length; i++) {
                colX[i + 1] = colX[i] + w * weights[i] / sumW;
            }

            double y = top;
            if (end > start) {
                // header row
                g2.setColor(new Color(236, 240, 245));
                g2.fillRect(0, (int) y, (int) w, (int) HEAD);
                g2.setColor(new Color(150, 160, 175));
                g2.drawLine(0, (int) (y + HEAD), (int) w, (int) (y + HEAD));
                Font hf = new Font("SansSerif", Font.BOLD, 8);
                for (int c = 0; c < heads.length; c++) {
                    cell(g2, heads[c], colX[c], colX[c + 1], y, HEAD, align[c], hf, new Color(70, 82, 100));
                }
                y += HEAD;

                Font plain = new Font("SansSerif", Font.PLAIN, 9);
                Font bold = new Font("SansSerif", Font.BOLD, 9);
                for (int i = start; i < end; i++) {
                    Item it = inv.items().get(i);
                    double ry = y + (i - start) * ROW;
                    if (i % 2 == 1) {
                        g2.setColor(new Color(248, 250, 252));
                        g2.fillRect(0, (int) ry, (int) w, (int) ROW);
                    }
                    g2.setColor(new Color(232, 236, 242));
                    g2.drawLine(0, (int) (ry + ROW), (int) w, (int) (ry + ROW));
                    String[] cells = {String.valueOf(i + 1), it.name(), qty(it.qty()), it.unit(),
                        money(it.rate()),
                        it.discount().signum() == 0 ? "-" : money(it.discount()),
                        qty(it.taxPct()), money(it.amount())};
                    for (int c = 0; c < cells.length; c++) {
                        cell(g2, cells[c], colX[c], colX[c + 1], ry, ROW, align[c],
                                c == 1 || c == 7 ? bold : plain, new Color(30, 40, 55));
                    }
                }
                y += (end - start) * ROW;

                // light vertical column lines + closing line
                g2.setColor(new Color(225, 230, 238));
                for (int c = 1; c < heads.length; c++) {
                    g2.drawLine((int) colX[c], (int) top, (int) colX[c], (int) y);
                }
                g2.setColor(new Color(150, 160, 175));
                g2.drawLine(0, (int) y, (int) w, (int) y);
            }

            if (page == pages - 1) {
                totals(g2, w, y + 14);
            }

            g2.setColor(P_LINE);
            g2.drawLine(0, (int) (h - FOOT + 6), (int) w, (int) (h - FOOT + 6));
            center(g2, footerText(), w, h - 8, new Font("SansSerif", Font.PLAIN, 9), P_GRAY);
            left(g2, "Invoice " + inv.no(), 0, h - 8, new Font("SansSerif", Font.PLAIN, 8), P_GRAY, w / 3);
            right(g2, "Page " + (page + 1) + " of " + pages, w, h - 8, new Font("SansSerif", Font.PLAIN, 8), P_GRAY);

            g2.dispose();
            return PAGE_EXISTS;
        }

        private void header(Graphics2D g2, double w) {
                       double tx = 0;
            BufferedImage lg = invoiceLogo();
            if (lg != null) {
                double[] d = drawLogo(g2, lg, 0, 0, 110, 62);
                tx = d[0] + 14;
            }
            left(g2, shop[0], tx, 22, new Font("SansSerif", Font.BOLD, 18), P_DARK, w * 0.55 - tx);
            for (int i = 1; i < shop.length && i < 4; i++) {
                left(g2, shop[i], tx, 22 + 14 * i, new Font("SansSerif", Font.PLAIN, 9), P_GRAY, w * 0.55 - tx);
            }

            right(g2, docTitle(), w, 22, new Font("SansSerif", Font.BOLD, 20), P_TEAL);
            right(g2, "Invoice No: " + inv.no(), w, 44, new Font("SansSerif", Font.BOLD, 10), P_DARK);
            right(g2, "Date: " + inv.when(), w, 58, new Font("SansSerif", Font.PLAIN, 9), P_GRAY);
            right(g2, "Cashier: " + (inv.cashier() == null || inv.cashier().isBlank() ? "-" : inv.cashier()),
                    w, 72, new Font("SansSerif", Font.PLAIN, 9), P_GRAY);

            g2.setColor(P_LINE);
            g2.drawLine(0, 88, (int) w, 88);

            // bill-to box
            double by = 102, bh = 88;
            g2.setColor(new Color(247, 249, 252));
            g2.fillRoundRect(0, (int) by, (int) w, (int) bh, 10, 10);
            g2.setColor(P_LINE);
            g2.drawRoundRect(0, (int) by, (int) w, (int) bh, 10, 10);
            g2.setColor(P_TEAL);
            g2.fillRect(0, (int) by + 10, 3, (int) bh - 20);

            left(g2, "BILL TO", 14, by + 18, new Font("SansSerif", Font.BOLD, 8), P_GRAY, w);
            left(g2, inv.customerName(), 14, by + 38, new Font("SansSerif", Font.BOLD, 13), P_DARK, w * 0.55);
            String contact = (inv.phone() == null || inv.phone().isBlank() ? "" : "Mobile: " + inv.phone())
                    + (inv.gstin() == null || inv.gstin().isBlank() ? "" : "     GSTIN: " + inv.gstin());
            if (!contact.isBlank()) {
                left(g2, contact.trim(), 14, by + 55, new Font("SansSerif", Font.PLAIN, 9), P_GRAY, w * 0.55);
            }
            if (inv.address() != null && !inv.address().isBlank()) {
                left(g2, inv.address(), 14, by + 70, new Font("SansSerif", Font.PLAIN, 9), P_GRAY, w * 0.55);
            }

            String st = inv.status();
            right(g2, st, w - 16, by + 38, new Font("SansSerif", Font.BOLD, 18), statusColor(st));
            StringBuilder modes = new StringBuilder();
            for (Pay p : inv.pays()) {
                modes.append(modes.length() == 0 ? "" : ", ").append(p.mode());
            }
            right(g2, "Payment: " + (modes.length() == 0 ? "-" : modes), w - 16, by + 55,
                    new Font("SansSerif", Font.PLAIN, 9), P_GRAY);
            if (inv.balance().signum() > 0) {
                right(g2, "Balance due: Rs. " + money(inv.balance()), w - 16, by + 70,
                        new Font("SansSerif", Font.BOLD, 10), new Color(190, 55, 55));
            }
        }

        private void totals(Graphics2D g2, double w, double ty) {
            // items / quantity summary
            left(g2, inv.qtySummary(), 0, ty + 12, new Font("SansSerif", Font.BOLD, 9), P_DARK, w * 0.48);

            // payments (left)
            left(g2, "PAYMENTS", 0, ty + 36, new Font("SansSerif", Font.BOLD, 8), P_GRAY, w * 0.4);
            int k = 0;
            for (Pay p : inv.pays()) {
                if (k >= 5) {
                    break;
                }
                left(g2, p.mode() + ":  Rs. " + money(p.amount()), 0, ty + 52 + k * 14,
                        new Font("SansSerif", Font.PLAIN, 9), P_DARK, w * 0.45);
                k++;
            }
            if (inv.pays().isEmpty()) {
                left(g2, "No payment received", 0, ty + 52, new Font("SansSerif", Font.PLAIN, 9), P_GRAY, w * 0.45);
            }

            // amounts (right)
            List<String[]> rows = new ArrayList<>();
            rows.add(new String[]{"Subtotal", money(inv.subtotal()), "0"});
            if (inv.discount().signum() != 0) {
                rows.add(new String[]{"Discount", "- " + money(inv.discount()), "0"});
            }
            rows.add(new String[]{"Tax", money(inv.tax()), "0"});
            if (inv.roundOff().signum() != 0) {
                rows.add(new String[]{"Round off", money(inv.roundOff()), "0"});
            }
            rows.add(new String[]{"GRAND TOTAL", "Rs. " + money(inv.total()), "1"});
            rows.add(new String[]{"Paid", money(inv.paid()), "0"});
            rows.add(new String[]{"Balance", money(inv.balance()), inv.balance().signum() > 0 ? "2" : "0"});

            double x0 = w * 0.5, y = ty;
            for (String[] r : rows) {
                boolean grand = "1".equals(r[2]);
                double rh = grand ? 26 : 20;
                if (grand) {
                    g2.setColor(new Color(225, 243, 241));
                    g2.fillRect((int) x0, (int) y, (int) (w - x0), (int) rh);
                }
                Font f = new Font("SansSerif", grand ? Font.BOLD : Font.PLAIN, grand ? 11 : 10);
                Color c = "2".equals(r[2]) ? new Color(190, 55, 55) : P_DARK;
                double base = y + (rh + 8) / 2;
                left(g2, r[0], x0 + 10, base, f, c, w - x0);
                right(g2, r[1], w - 10, base, new Font("SansSerif", Font.BOLD, grand ? 11 : 10), c);
                y += rh;
            }

            // signatures
            double sy = ty + 172;
            g2.setColor(P_GRAY);
            g2.drawLine(0, (int) sy, (int) (w * 0.3), (int) sy);
            g2.drawLine((int) (w * 0.7), (int) sy, (int) w, (int) sy);
            left(g2, "Customer signature", 0, sy + 12, new Font("SansSerif", Font.PLAIN, 8), P_GRAY, w * 0.3);
            right(g2, "Authorised signatory", w, sy + 12, new Font("SansSerif", Font.PLAIN, 8), P_GRAY);
        }

        private void cell(Graphics2D g2, String s, double x1, double x2, double y, double rowH,
                int alignment, Font f, Color c) {
            g2.setFont(f);
            g2.setColor(c);
            FontMetrics fm = g2.getFontMetrics();
            double pad = 6;
            String text = fit(s, fm, x2 - x1 - pad * 2);
            float base = (float) (y + (rowH + fm.getAscent() - fm.getDescent()) / 2.0);
            float x;
            if (alignment == RIGHT) {
                x = (float) (x2 - pad - fm.stringWidth(text));
            } else if (alignment == CENTER) {
                x = (float) (x1 + (x2 - x1 - fm.stringWidth(text)) / 2);
            } else {
                x = (float) (x1 + pad);
            }
            g2.drawString(text, x, base);
        }
    }

    // =====================================================================
    //  80 mm RECEIPT
    // =====================================================================
    private static final class Receipt implements Printable {

        private record Ln(String l, String r, int size, boolean bold, int align, boolean rule) {

        }

        private final List<Ln> lines = new ArrayList<>();
        final double height;
                private final BufferedImage logoImg = receiptLogo();
        private double logoW, logoH;

        Receipt(Invoice inv, String[] shop) {
            
                        if (logoImg != null) {
                double s = Math.min(130.0 / logoImg.getWidth(), 58.0 / logoImg.getHeight());
                logoW = logoImg.getWidth() * s;
                logoH = logoImg.getHeight() * s;
            }
            lines.add(new Ln(shop[0], null, 13, true, 1, false));
            for (int i = 1; i < shop.length; i++) {
                lines.add(new Ln(shop[i], null, 8, false, 1, false));
            }
            lines.add(new Ln(null, null, 0, false, 0, true));
            lines.add(new Ln(docTitle(), null, 10, true, 1, false));
            lines.add(new Ln("Inv: " + inv.no(), null, 9, true, 0, false));
            lines.add(new Ln("Date: " + inv.when(), null, 8, false, 0, false));
            lines.add(new Ln("Cashier: " + (inv.cashier() == null || inv.cashier().isBlank() ? "-" : inv.cashier()),
                    null, 8, false, 0, false));
            lines.add(new Ln("Customer: " + inv.customerName(), null, 8, false, 0, false));
            if (inv.phone() != null && !inv.phone().isBlank()) {
                lines.add(new Ln("Mobile: " + inv.phone(), null, 8, false, 0, false));
            }
            lines.add(new Ln(null, null, 0, false, 0, true));
            lines.add(new Ln("S.NO  ITEM", "AMOUNT", 8, true, 0, false));
            lines.add(new Ln("      QTY  UNIT  x  RATE", null, 7, false, 0, false));
            lines.add(new Ln(null, null, 0, false, 0, true));
            int no = 1;
            for (Item it : inv.items()) {
                lines.add(new Ln(no + ". " + it.name(), null, 9, true, 0, false));
                String detail = "     " + qty(it.qty()) + " " + it.unit() + "  x  " + money(it.rate())
                        + (it.discount().signum() == 0 ? "" : "  (disc " + money(it.discount()) + ")");
                lines.add(new Ln(detail, money(it.amount()), 8, false, 0, false));
                no++;
            }
            lines.add(new Ln(null, null, 0, false, 0, true));
            lines.add(new Ln(inv.qtySummary(), null, 8, true, 0, false));
            lines.add(new Ln("Subtotal", money(inv.subtotal()), 9, false, 0, false));
            if (inv.discount().signum() != 0) {
                lines.add(new Ln("Discount", "- " + money(inv.discount()), 9, false, 0, false));
            }
            lines.add(new Ln("Tax", money(inv.tax()), 9, false, 0, false));
            if (inv.roundOff().signum() != 0) {
                lines.add(new Ln("Round off", money(inv.roundOff()), 9, false, 0, false));
            }
            lines.add(new Ln("TOTAL", "Rs. " + money(inv.total()), 12, true, 0, false));
            lines.add(new Ln("Paid", money(inv.paid()), 9, false, 0, false));
            if (inv.balance().signum() > 0) {
                lines.add(new Ln("Balance due", money(inv.balance()), 10, true, 0, false));
            }
            lines.add(new Ln(null, null, 0, false, 0, true));
            for (Pay p : inv.pays()) {
                lines.add(new Ln(p.mode(), money(p.amount()), 8, false, 0, false));
            }
            lines.add(new Ln(null, null, 0, false, 0, true));
            lines.add(new Ln(footerText(), null, 9, true, 1, false));

            double hh = 0;
            for (Ln ln : lines) {
                hh += ln.rule() ? 8 : ln.size() + 5;
            }
                        height = Math.max(180, hh + 28 + (logoImg == null ? 0 : logoH + 8));
        }

        @Override
        public int print(Graphics g, PageFormat pf, int page) {
            if (page > 0) {
                return NO_SUCH_PAGE;
            }
            double w = pf.getImageableWidth();
            Graphics2D g2 = (Graphics2D) g.create();
            g2.translate(pf.getImageableX(), pf.getImageableY());
            hints(g2);

                        double y = 4;
            if (logoImg != null) {
                drawLogo(g2, logoImg, (w - logoW) / 2, y, 130, 58);
                y += logoH + 8;
            }
            
            for (Ln ln : lines) {
                if (ln.rule()) {
                    g2.setColor(new Color(150, 160, 175));
                    float[] dash = {2f, 2f};
                    g2.setStroke(new BasicStroke(0.6f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, dash, 0f));
                    g2.drawLine(0, (int) (y + 3), (int) w, (int) (y + 3));
                    g2.setStroke(new BasicStroke(1f));
                    y += 8;
                    continue;
                }
                Font f = new Font("SansSerif", ln.bold() ? Font.BOLD : Font.PLAIN, ln.size());
                double base = y + ln.size();
                Color c = new Color(20, 28, 40);
                if (ln.r() != null) {
                    right(g2, ln.r(), w, base, f, c);
                    left(g2, ln.l(), 0, base, f, c, w - g2.getFontMetrics().stringWidth(ln.r()) - 6);
                } else if (ln.align() == 1) {
                    center(g2, ln.l(), w, base, f, c);
                } else {
                    left(g2, ln.l(), 0, base, f, c, w);
                }
                y += ln.size() + 5;
            }
            g2.dispose();
            return PAGE_EXISTS;
        }
    }
}
