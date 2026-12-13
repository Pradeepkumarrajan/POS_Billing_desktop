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
        super("Billing Buddy | Shop Settings");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(850, 860);
        setMinimumSize(new Dimension(760, 700));
        setLocationRelativeTo(null);
        getContentPane().setBackground(UITheme.CANVAS);
        setLayout(new BorderLayout());
        add(header(), BorderLayout.NORTH);
        add(form(), BorderLayout.CENTER);
        add(actions(), BorderLayout.SOUTH);
        load();
    }

    private JComponent header() {
        JPanel p = new JPanel(new BorderLayout());
        p.setBackground(UITheme.CANVAS);
        p.setBorder(new EmptyBorder(22, 26, 12, 26));
        p.add(UITheme.pageHeader("Shop Settings", "Maintain business details and logo used in bills, invoices, delivery challans and reports"), BorderLayout.CENTER);
        return p;
    }

    private JComponent form() {
        JPanel content = new JPanel(new GridBagLayout());
        content.setBackground(Color.WHITE);
        content.setBorder(new EmptyBorder(22, 26, 22, 26));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(7, 8, 7, 8);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.weightx = 1;
        g.gridx = 0; g.gridy = 0; g.gridwidth = 2;
        JLabel hint = new JLabel("These details are shared automatically across all printable POS documents.");
        hint.setForeground(UITheme.MUTED);
        content.add(hint, g);

        g.gridy = 1;
        content.add(logoSection(), g);

        g.gridwidth = 1;
        
        // Business Type
addBusinessTypeField(content, g, 0, 2, 2);
        addField(content, g, "Shop / Business Name *", shopName, 0, 2, 2);
        addField(content, g, "Address Line 1", address1, 0, 3, 2);
        addField(content, g, "Address Line 2", address2, 0, 4, 2);
        addField(content, g, "City", city, 0, 5, 1);
        addField(content, g, "State", state, 1, 5, 1);
        addField(content, g, "PIN Code", pin, 0, 6, 1);
        addField(content, g, "Phone / Mobile", phone, 1, 6, 1);
        addField(content, g, "Email", email, 0, 7, 1);
        addField(content, g, "GSTIN", gstin, 1, 7, 1);
        addField(content, g, "GST State Code", stateCode, 0, 8, 1);
        addField(content, g, "Receipt / Invoice Footer", footer, 0, 9, 2);
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder(0, 26, 8, 26));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

    // =====================================================================
    //  LOGO
    // =====================================================================

    private JComponent logoSection() {
        JPanel box = new JPanel(new BorderLayout(18, 0));
        box.setOpaque(false);
        box.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UITheme.BORDER),
                new EmptyBorder(14, 16, 14, 16)));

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
        GridBagConstraints label = (GridBagConstraints) base.clone();
        label.gridx = col; label.gridy = row; label.gridwidth = span; label.weightx = 1;
        JPanel cell = new JPanel();
        cell.setOpaque(false);
        cell.setLayout(new BoxLayout(cell, BoxLayout.Y_AXIS));
        JLabel l = new JLabel(title);
        l.setForeground(UITheme.TEXT);
        l.setFont(l.getFont().deriveFont(Font.BOLD, 12f));
        field.setPreferredSize(new Dimension(280, 38));
        field.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
        cell.add(l); cell.add(Box.createVerticalStrut(6)); cell.add(field);
        panel.add(cell, label);
    }
    
    private void addBusinessTypeField(
        JPanel panel,
        GridBagConstraints base,
        int col,
        int row,
        int span
) {
    GridBagConstraints g = (GridBagConstraints) base.clone();

    g.gridx = col;
    g.gridy = row;
    g.gridwidth = span;
    g.weightx = 1;

    JPanel cell = new JPanel();
    cell.setOpaque(false);
    cell.setLayout(new BoxLayout(cell, BoxLayout.Y_AXIS));

    JLabel label = new JLabel("Business Type *");
    label.setForeground(UITheme.TEXT);
    label.setFont(label.getFont().deriveFont(Font.BOLD, 12f));

    businessType.setPreferredSize(new Dimension(280, 38));
    businessType.setMaximumSize(new Dimension(Integer.MAX_VALUE, 38));
    businessType.setBackground(Color.WHITE);
    businessType.setForeground(UITheme.TEXT);

    cell.add(label);
    cell.add(Box.createVerticalStrut(6));
    cell.add(businessType);

    panel.add(cell, g);
}

    private JPanel actions() {
        JPanel p = new JPanel(new FlowLayout(FlowLayout.RIGHT, 10, 12));
        p.setBackground(UITheme.CANVAS);
        p.setBorder(new EmptyBorder(0, 20, 12, 20));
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