package com.pos.ui;

import com.pos.dao.ShopLogoDao;
import com.pos.dao.ShopProfileDao;
import com.pos.model.ShopProfile;

import javax.imageio.ImageIO;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.filechooser.FileNameExtensionFilter;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;

/** Admin screen for maintaining the shop identity (details + logo) printed across POS documents. */
public class ShopSettingsFrame extends JFrame {
    private final ShopProfileDao dao = new ShopProfileDao();
    private final ShopLogoDao logoDao = new ShopLogoDao();

    private final JTextField shopName = field();
    private final JTextField address1 = field();
    private final JTextField address2 = field();
    private final JTextField city = field();
    private final JTextField state = field();
    private final JTextField pin = field();
    private final JTextField phone = field();
    private final JTextField email = field();
    private final JTextField gstin = field();
    private final JTextField stateCode = field();
    private final JTextField footer = field();
    private final JComboBox<BusinessTypeOption> businessType =
        new JComboBox<>(new BusinessTypeOption[]{
                new BusinessTypeOption("Textiles", "TEXTILES"),
                new BusinessTypeOption("Medical / Pharmacy", "MEDICAL"),
                new BusinessTypeOption("Hardware", "HARDWARE"),
                new BusinessTypeOption("Departmental Store", "DEPARTMENTAL"),
                new BusinessTypeOption("General Retail", "GENERAL_RETAIL")
        });

private record BusinessTypeOption(String label, String code) {
    @Override
    public String toString() {
        return label;
    }
}

    // ---------- logo ----------
    private final LogoPreview preview = new LogoPreview();
    private final JCheckBox onInvoice = new JCheckBox("Print on A4 invoice", true);
    private final JCheckBox onReceipt = new JCheckBox("Print on 80 mm receipt", true);
    private final JButton removeBtn = new JButton("Remove");
    private BufferedImage logoImage;
    private boolean logoChanged;
    private boolean logoRemoved;

    public ShopSettingsFrame() {
        super("Prixo Billing | Shop Settings");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(960, 820);
        setMinimumSize(new Dimension(820, 640));
        setLocationRelativeTo(null);
        getContentPane().setBackground(UITheme.CANVAS);
        setLayout(new BorderLayout());
        add(header(), BorderLayout.NORTH);
        add(form(), BorderLayout.CENTER);
        add(actions(), BorderLayout.SOUTH);
        load();
    }

    private JComponent header() {
        return PageHeader.create("PRIXO BILLING / SETTINGS", "Shop Settings",
                "Business details and logo printed on bills, invoices, delivery challans and reports",
                PageHeader.chip("ADMIN"));
    }

    private JComponent form() {
        JPanel page = new WidthPanel();
        page.setLayout(new BoxLayout(page, BoxLayout.Y_AXIS));
        page.setBackground(UITheme.CANVAS);
        page.setBorder(new EmptyBorder(18, 24, 8, 24));

        page.add(card("Shop logo", "Printed at the top of invoices and receipts", logoSection()));
        page.add(Box.createVerticalStrut(14));

        JPanel business = grid();
        GridBagConstraints g = cell();
        addField(business, g, "Shop / Business Name *", shopName, 0, 0, 2);
        addBusinessTypeField(business, g, 2, 0, 1);
        addField(business, g, "Phone / Mobile", phone, 3, 0, 1);
        addField(business, g, "Address Line 1", address1, 0, 1, 2);
        addField(business, g, "Address Line 2", address2, 2, 1, 2);
        addField(business, g, "City", city, 0, 2, 1);
        addField(business, g, "State", state, 1, 2, 1);
        addField(business, g, "PIN Code", pin, 2, 2, 1);
        addField(business, g, "Email", email, 3, 2, 1);
        page.add(card("Business details", "Shown in the header of every printed document", business));
        page.add(Box.createVerticalStrut(14));

        JPanel tax = grid();
        addField(tax, g, "GSTIN", gstin, 0, 0, 1);
        addField(tax, g, "GST State Code", stateCode, 1, 0, 1);
        addField(tax, g, "Receipt / Invoice Footer", footer, 2, 0, 2);
        page.add(card("Tax & footer", "GSTIN is validated (15 characters) before saving", tax));
        page.add(Box.createVerticalGlue());

        JScrollPane scroll = new JScrollPane(page, ScrollPaneConstants.VERTICAL_SCROLLBAR_AS_NEEDED,
                ScrollPaneConstants.HORIZONTAL_SCROLLBAR_NEVER);
        scroll.setBorder(BorderFactory.createEmptyBorder());
        scroll.getViewport().setBackground(UITheme.CANVAS);
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    private static JPanel grid() {
        JPanel p = new JPanel(new GridBagLayout());
        p.setOpaque(false);
        return p;
    }

    private static GridBagConstraints cell() {
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(0, 0, 14, 14);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.anchor = GridBagConstraints.NORTHWEST;
        g.weightx = 1;
        return g;
    }

    /** White rounded section card with a title and a one-line hint. */
    private static JComponent card(String title, String hint, JComponent body) {
        JPanel card = new JPanel(new BorderLayout(0, 14)) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(Color.WHITE);
                g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                g2.setColor(UITheme.BORDER);
                g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 16, 16);
                g2.dispose();
            }
        };
        card.setOpaque(false);
        card.setBorder(new EmptyBorder(16, 20, 6, 6));
        JPanel head = new JPanel();
        head.setOpaque(false);
        head.setLayout(new BoxLayout(head, BoxLayout.Y_AXIS));
        JLabel t = new JLabel(title);
        t.setForeground(UITheme.NAVY);
        t.setFont(t.getFont().deriveFont(Font.BOLD, 15f));
        JLabel h = new JLabel(hint);
        h.setForeground(UITheme.MUTED);
        h.setFont(h.getFont().deriveFont(12f));
        t.setAlignmentX(Component.LEFT_ALIGNMENT);
        h.setAlignmentX(Component.LEFT_ALIGNMENT);
        head.add(t);
        head.add(Box.createVerticalStrut(2));
        head.add(h);
        card.add(head, BorderLayout.NORTH);
        card.add(body, BorderLayout.CENTER);
        card.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.setMaximumSize(new Dimension(Integer.MAX_VALUE, card.getPreferredSize().height + 400));
        return card;
    }

    /** Scroll content that always matches the window width, so there is never a sideways scrollbar. */
    private static final class WidthPanel extends JPanel implements Scrollable {
        @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
        @Override public int getScrollableUnitIncrement(Rectangle r, int o, int d) { return 16; }
        @Override public int getScrollableBlockIncrement(Rectangle r, int o, int d) { return 80; }
        @Override public boolean getScrollableTracksViewportWidth() { return true; }
        @Override public boolean getScrollableTracksViewportHeight() { return false; }
    }

    // =====================================================================
    //  LOGO
    // =====================================================================

    private JComponent logoSection() {
        JPanel box = new JPanel(new BorderLayout(18, 0));
        box.setOpaque(false);
        box.setBorder(new EmptyBorder(0, 0, 12, 0));

        JPanel info = new JPanel();
        info.setOpaque(false);
        info.setLayout(new BoxLayout(info, BoxLayout.Y_AXIS));

        JLabel title = new JLabel("Shop Logo");
        title.setForeground(UITheme.TEXT);
        title.setFont(title.getFont().deriveFont(Font.BOLD, 13f));
        JLabel sub = new JLabel("<html>Printed at the top of invoices and receipts. "
                + "Use a PNG with a transparent background. Wide logos work best.</html>");
        sub.setForeground(UITheme.MUTED);
        sub.setFont(sub.getFont().deriveFont(11f));

        JButton choose = new JButton("Choose Logo...");
        UITheme.stylePrimary(choose);
        choose.addActionListener(e -> chooseLogo());
        UITheme.styleSecondary(removeBtn);
        removeBtn.addActionListener(e -> removeLogo());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(choose);
        buttons.add(removeBtn);

        for (JCheckBox cb : new JCheckBox[]{onInvoice, onReceipt}) {
            cb.setOpaque(false);
            cb.setFocusable(false);
            cb.setForeground(UITheme.TEXT);
        }

        for (JComponent c : new JComponent[]{title, sub, buttons, onInvoice, onReceipt}) {
            c.setAlignmentX(Component.LEFT_ALIGNMENT);
        }
        info.add(title);
        info.add(Box.createVerticalStrut(4));
        info.add(sub);
        info.add(Box.createVerticalStrut(10));
        info.add(buttons);
        info.add(Box.createVerticalStrut(8));
        info.add(onInvoice);
        info.add(onReceipt);

        box.add(preview, BorderLayout.WEST);
        box.add(info, BorderLayout.CENTER);
        return box;
    }

    private void chooseLogo() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Choose shop logo");
        fc.setFileFilter(new FileNameExtensionFilter("Images (png, jpg, gif, bmp)", "png", "jpg", "jpeg", "gif", "bmp"));
        if (fc.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if (f.length() > 8L * 1024 * 1024) {
            JOptionPane.showMessageDialog(this, "That picture is too large (maximum 8 MB).",
                    "Logo", JOptionPane.WARNING_MESSAGE);
            return;
        }
        try {
            BufferedImage img = ImageIO.read(f);
            if (img == null) {
                JOptionPane.showMessageDialog(this, "This file is not a picture that can be used as a logo.",
                        "Logo", JOptionPane.WARNING_MESSAGE);
                return;
            }
            logoImage = img;
            logoChanged = true;
            logoRemoved = false;
            preview.setImage(img);
            updateLogoControls();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Could not read the picture:\n" + ex.getMessage(),
                    "Logo", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void removeLogo() {
        logoImage = null;
        logoChanged = false;
        logoRemoved = true;
        preview.setImage(null);
        updateLogoControls();
    }

    private void updateLogoControls() {
        boolean has = logoImage != null;
        onInvoice.setEnabled(has);
        onReceipt.setEnabled(has);
        removeBtn.setEnabled(has);
    }

    /** Shows the logo scaled to fit, on a white card. */
    private static class LogoPreview extends JComponent {
        private BufferedImage img;

        LogoPreview() {
            setPreferredSize(new Dimension(230, 120));
        }

        void setImage(BufferedImage i) {
            img = i;
            repaint();
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            g2.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            g2.setColor(new Color(250, 251, 253));
            g2.fillRoundRect(0, 0, w - 1, h - 1, 12, 12);
            g2.setColor(new Color(215, 223, 234));
            g2.drawRoundRect(0, 0, w - 1, h - 1, 12, 12);
            if (img == null) {
                g2.setColor(new Color(150, 162, 178));
                g2.setFont(new Font("Segoe UI", Font.BOLD, 12));
                String t = "No logo";
                g2.drawString(t, (w - g2.getFontMetrics().stringWidth(t)) / 2, h / 2);
            } else {
                double s = Math.min((w - 24.0) / img.getWidth(), (h - 24.0) / img.getHeight());
                int iw = (int) (img.getWidth() * s), ih = (int) (img.getHeight() * s);
                g2.drawImage(img, (w - iw) / 2, (h - ih) / 2, iw, ih, null);
            }
            g2.dispose();
        }
    }

    // =====================================================================
    //  FORM
    // =====================================================================

    private void addField(JPanel panel, GridBagConstraints base, String title, JTextField field, int col, int row, int span) {
        place(panel, base, title, field, col, row, span);
    }

    private void addBusinessTypeField(JPanel panel, GridBagConstraints base, int col, int row, int span) {
        businessType.setBackground(Color.WHITE);
        businessType.setForeground(UITheme.TEXT);
        place(panel, base, "Business Type *", businessType, col, row, span);
    }

    private static void place(JPanel panel, GridBagConstraints base, String title, JComponent field,
                              int col, int row, int span) {
        GridBagConstraints g = (GridBagConstraints) base.clone();
        g.gridx = col; g.gridy = row; g.gridwidth = span; g.weightx = span;
        JPanel cell = new JPanel();
        cell.setOpaque(false);
        cell.setLayout(new BoxLayout(cell, BoxLayout.Y_AXIS));
        JLabel l = new JLabel(title);
        l.setForeground(UITheme.TEXT);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 12f));
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setAlignmentX(Component.LEFT_ALIGNMENT);
        field.setPreferredSize(new Dimension(120, 40));
        field.setMinimumSize(new Dimension(60, 40));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 40));
        cell.add(l);
        cell.add(Box.createVerticalStrut(6));
        cell.add(field);
        panel.add(cell, g);
    }

    private JPanel actions() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 12));
        p.setBackground(Color.WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(BorderFactory.createMatteBorder(1, 0, 0, 0, UITheme.BORDER), new EmptyBorder(0, 20, 0, 14)));
        JButton reload = new JButton("Reload"); UITheme.styleSecondary(reload);
        reload.addActionListener(e -> load());
        JButton save = new JButton("Save Shop Details"); UITheme.stylePrimary(save);
        save.addActionListener(e -> save());
        p.add(reload); p.add(save);
        return p;
    }

    private void load() {
        ShopProfile p = dao.get();
        shopName.setText(p.shopName()); address1.setText(p.addressLine1()); address2.setText(p.addressLine2());
        city.setText(p.city()); state.setText(p.state()); pin.setText(p.pinCode()); phone.setText(p.phone());
        email.setText(p.email()); gstin.setText(p.gstin()); stateCode.setText(p.stateCode()); footer.setText(p.footerMessage());
String savedType = p.businessType();

for (int i = 0; i < businessType.getItemCount(); i++) {
    BusinessTypeOption option = businessType.getItemAt(i);

    if (option.code().equalsIgnoreCase(savedType)) {
        businessType.setSelectedIndex(i);
        break;
    }
}
        try {
            ShopLogoDao.Logo l = logoDao.get();
            if (l == null) {
                logoImage = null;
                onInvoice.setSelected(true);
                onReceipt.setSelected(true);
            } else {
                logoImage = l.image();
                onInvoice.setSelected(l.onInvoice());
                onReceipt.setSelected(l.onReceipt());
            }
        } catch (RuntimeException ex) {
            ex.printStackTrace();
            logoImage = null;
        }
        logoChanged = false;
        logoRemoved = false;
        preview.setImage(logoImage);
        updateLogoControls();
    }

    private void save() {
        if (shopName.getText().trim().isEmpty()) {
            JOptionPane.showMessageDialog(this, "Shop / Business Name is required.", "Validation", JOptionPane.WARNING_MESSAGE);
            shopName.requestFocus(); return;
        }
        String gst = gstin.getText().trim().toUpperCase();
        if (!gst.isEmpty() && !gst.matches("[0-9A-Z]{15}")) {
            JOptionPane.showMessageDialog(this, "GSTIN should contain 15 alphanumeric characters.", "Validation", JOptionPane.WARNING_MESSAGE);
            gstin.requestFocus(); return;
        }
        try {
            BusinessTypeOption selected =
        (BusinessTypeOption) businessType.getSelectedItem();

String selectedBusinessType = selected == null
        ? "GENERAL_RETAIL"
        : selected.code();

dao.save(new ShopProfile(
        shopName.getText(),
        address1.getText(),
        address2.getText(),
        city.getText(),
        state.getText(),
        pin.getText(),
        phone.getText(),
        email.getText(),
        gst,
        stateCode.getText(),
        footer.getText(),
        selectedBusinessType
));
            if (logoImage != null) {
                if (logoChanged) logoDao.save(logoImage, onInvoice.isSelected(), onReceipt.isSelected());
                else logoDao.saveOptions(onInvoice.isSelected(), onReceipt.isSelected());
            } else if (logoRemoved) {
                logoDao.clear();
            }
            logoChanged = false;
            logoRemoved = false;

            JOptionPane.showMessageDialog(this, "Shop details saved successfully. New prints and reports will use these details.",
                    "Saved", JOptionPane.INFORMATION_MESSAGE);
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Save Failed", JOptionPane.ERROR_MESSAGE);
        }
    }

    private static JTextField field() { return new JTextField(); }
}