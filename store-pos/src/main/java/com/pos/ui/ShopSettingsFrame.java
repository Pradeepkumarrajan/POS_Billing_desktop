package com.pos.ui;

import com.pos.dao.ShopProfileDao;
import com.pos.model.ShopProfile;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** Admin screen for maintaining the shop identity printed across POS documents. */
public class ShopSettingsFrame extends JFrame {
    private final ShopProfileDao dao = new ShopProfileDao();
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

    public ShopSettingsFrame() {
        super("SmartPOS | Shop Settings");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(850, 760);
        setMinimumSize(new Dimension(760, 650));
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
        p.add(UITheme.pageHeader("Shop Settings", "Maintain business details used in bills, invoices, delivery challans and reports"), BorderLayout.CENTER);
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
        g.gridwidth = 1;
        addField(content, g, "Shop / Business Name *", shopName, 0, 1, 2);
        addField(content, g, "Address Line 1", address1, 0, 2, 2);
        addField(content, g, "Address Line 2", address2, 0, 3, 2);
        addField(content, g, "City", city, 0, 4, 1);
        addField(content, g, "State", state, 1, 4, 1);
        addField(content, g, "PIN Code", pin, 0, 5, 1);
        addField(content, g, "Phone / Mobile", phone, 1, 5, 1);
        addField(content, g, "Email", email, 0, 6, 1);
        addField(content, g, "GSTIN", gstin, 1, 6, 1);
        addField(content, g, "GST State Code", stateCode, 0, 7, 1);
        addField(content, g, "Receipt / Invoice Footer", footer, 0, 8, 2);
        JScrollPane scroll = new JScrollPane(content);
        scroll.setBorder(BorderFactory.createEmptyBorder(0, 26, 8, 26));
        scroll.getVerticalScrollBar().setUnitIncrement(16);
        return scroll;
    }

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
            dao.save(new ShopProfile(shopName.getText(), address1.getText(), address2.getText(), city.getText(),
                    state.getText(), pin.getText(), phone.getText(), email.getText(), gst, stateCode.getText(), footer.getText()));
            JOptionPane.showMessageDialog(this, "Shop details saved successfully. New prints and reports will use these details.",
                    "Saved", JOptionPane.INFORMATION_MESSAGE);
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Save Failed", JOptionPane.ERROR_MESSAGE);
        }
    }

    private static JTextField field() { return new JTextField(); }
}
