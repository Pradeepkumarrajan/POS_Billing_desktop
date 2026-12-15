package com.pos.ui;

import com.pos.dao.MasterDataDao;
import com.pos.dao.MasterDataDao.Entry;
import com.pos.security.UserSession;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.SQLException;
import java.math.BigDecimal;
import java.util.EnumMap;
import java.util.Map;

/** Inventory master maintenance: item groups, brands, sections, racks and tax rates. */
public class MasterManagementFrame extends JFrame {
    private final MasterDataDao dao = new MasterDataDao();
    private final Map<MasterDataDao.Type, DefaultTableModel> models = new EnumMap<>(MasterDataDao.Type.class);
    private final Map<MasterDataDao.Type, JTable> tables = new EnumMap<>(MasterDataDao.Type.class);

    public MasterManagementFrame() {
        super("Prixo Billing | Inventory Masters");
        if (UserSession.current() == null || !UserSession.current().isAdmin()) {
            JOptionPane.showMessageDialog(null, "Administrator access is required.", "Access denied", JOptionPane.WARNING_MESSAGE);
            dispose();
            return;
        }
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(1080, 700);
        setMinimumSize(new Dimension(900, 600));
        setLocationRelativeTo(null);
        getContentPane().setBackground(UITheme.CANVAS);
        getContentPane().setLayout(new BorderLayout(0, 18));
        ((JComponent) getContentPane()).setBorder(new EmptyBorder(24, 26, 20, 26));

        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);
        header.add(UITheme.pageHeader("Inventory Masters",
                "Manage the reusable master data that powers item creation, pricing and stock operations."), BorderLayout.WEST);
        JLabel access = new JLabel("  ADMIN WORKSPACE  ");
        access.setOpaque(true);
        access.setBackground(new Color(225, 243, 240));
        access.setForeground(UITheme.TEAL_DARK);
        access.setFont(access.getFont().deriveFont(Font.BOLD, 10f));
        access.setBorder(new EmptyBorder(8, 10, 8, 10));
        header.add(access, BorderLayout.EAST);
        add(header, BorderLayout.NORTH);

        JPanel body = new JPanel(new BorderLayout(0, 12));
        body.setBackground(UITheme.SURFACE);
        body.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UITheme.BORDER),
                new EmptyBorder(14, 14, 12, 14)));
        JTabbedPane tabs = new JTabbedPane();
        tabs.setFont(tabs.getFont().deriveFont(Font.BOLD, 13f));
        for (MasterDataDao.Type type : MasterDataDao.Type.values()) tabs.addTab(type.label, buildTab(type));
        body.add(tabs, BorderLayout.CENTER);
        add(body, BorderLayout.CENTER);

        JLabel footer = new JLabel("  ⓘ  Inactive records are retained for historical transactions; they are not permanently deleted.");
        footer.setForeground(UITheme.MUTED);
        footer.setFont(footer.getFont().deriveFont(11f));
        add(footer, BorderLayout.SOUTH);
    }

    private JPanel buildTab(MasterDataDao.Type type) {
        JPanel panel = new JPanel(new BorderLayout(0, 14));
        panel.setBackground(UITheme.SURFACE);
        panel.setBorder(new EmptyBorder(16, 4, 4, 4));

        DefaultTableModel model = new DefaultTableModel(
                type.hasRate ? new String[]{"CODE", "NAME", "TAX RATE %"} : new String[]{"CODE", "NAME"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };
        JTable table = new JTable(model);
        UITheme.styleTable(table);
        models.put(type, model);
        tables.put(type, table);

        JPanel toolbar = new JPanel(new BorderLayout());
        toolbar.setOpaque(false);
        JLabel count = new JLabel(type.label + " records");
        count.setForeground(UITheme.MUTED);
        count.setFont(count.getFont().deriveFont(Font.BOLD, 12f));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        actions.setOpaque(false);

        JButton add = new JButton("+  Add " + type.label);
        UITheme.stylePrimary(add);
        JButton deactivate = new JButton("Deactivate selected");
        UITheme.styleDanger(deactivate);
        JButton refresh = new JButton("↻  Refresh");
        UITheme.styleSecondary(refresh);

        add.addActionListener(e -> addEntry(type, null));
        JButton edit = new JButton("Edit selected");
        UITheme.styleSecondary(edit);
        edit.addActionListener(e -> editSelected(type));
        table.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent e) {
                if (e.getClickCount() == 2 && table.rowAtPoint(e.getPoint()) >= 0) editSelected(type);
            }
        });
        deactivate.addActionListener(e -> deactivate(type));
        refresh.addActionListener(e -> load(type));
        actions.add(refresh);
        actions.add(deactivate);
        actions.add(edit);
        actions.add(add);
        toolbar.add(count, BorderLayout.WEST);
        toolbar.add(actions, BorderLayout.EAST);

        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(UITheme.BORDER));
        scroll.getViewport().setBackground(Color.WHITE);
        panel.add(toolbar, BorderLayout.NORTH);
        panel.add(scroll, BorderLayout.CENTER);
        load(type);
        return panel;
    }

    private void load(MasterDataDao.Type type) {
        DefaultTableModel model = models.get(type);
        if (model == null) return;
        model.setRowCount(0);
        java.util.List<Entry> entries = dao.list(type);
        for (Entry e : entries) {
            if (type.hasRate) model.addRow(new Object[]{e.code(), e.name(), e.rate()});
            else model.addRow(new Object[]{e.code(), e.name()});
        }
        tables.get(type).putClientProperty("entryRows", entries);
    }

    @SuppressWarnings("unchecked")
    private void editSelected(MasterDataDao.Type type) {
        JTable table = tables.get(type);
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select a record from the table first.", "No record selected", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        java.util.List<Entry> entries = (java.util.List<Entry>) table.getClientProperty("entryRows");
        addEntry(type, entries.get(table.convertRowIndexToModel(row)));
    }

    /** existing == null creates a new record, otherwise edits it. */
    private void addEntry(MasterDataDao.Type type, Entry existing) {
        JTextField code = new JTextField();
        JTextField name = new JTextField();
        JTextField rate = new JTextField("0");
        styleInput(code); styleInput(name); styleInput(rate);
        if (existing != null) {
            code.setText(existing.code() == null ? "" : existing.code());
            name.setText(existing.name());
            if (type.hasRate) rate.setText(existing.rate());
        }

        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(UITheme.SURFACE);
        form.setBorder(new EmptyBorder(12, 12, 8, 12));
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(7, 7, 7, 7);
        c.fill = GridBagConstraints.HORIZONTAL;
        c.weightx = 0;
        c.gridx = 0; c.gridy = 0;
        form.add(fieldLabel("Code (optional)"), c);
        c.gridx = 1; c.weightx = 1;
        form.add(code, c);
        c.gridx = 0; c.gridy = 1; c.weightx = 0;
        form.add(fieldLabel(type.label + " name"), c);
        c.gridx = 1; c.weightx = 1;
        form.add(name, c);
        if (type.hasRate) {
            c.gridx = 0; c.gridy = 2; c.weightx = 0;
            form.add(fieldLabel("Tax rate (%)"), c);
            c.gridx = 1; c.weightx = 1;
            form.add(rate, c);
        }

        int result = JOptionPane.showConfirmDialog(this, form, (existing == null ? "Create " : "Edit ") + type.label,
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (result != JOptionPane.OK_OPTION) return;
        if (name.getText().isBlank()) {
            JOptionPane.showMessageDialog(this, "Enter a name before saving.", "Required field", JOptionPane.WARNING_MESSAGE);
            name.requestFocusInWindow();
            return;
        }
        try {
            if (type.hasRate) {
                BigDecimal r = new BigDecimal(rate.getText().trim());
                if (r.signum() < 0 || r.compareTo(new BigDecimal("100")) > 0) throw new NumberFormatException();
            }
            if (existing == null) dao.add(type, code.getText(), name.getText(), rate.getText());
            else dao.update(type, existing.id(), code.getText(), name.getText(), rate.getText());
            load(type);
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Enter a valid tax percentage between 0 and 100.", "Invalid tax rate", JOptionPane.WARNING_MESSAGE);
        } catch (SQLException ex) {
            JOptionPane.showMessageDialog(this, "Code or name already exists. Please use a unique value.", "Save failed", JOptionPane.WARNING_MESSAGE);
        }
    }

    private JLabel fieldLabel(String text) {
        JLabel label = new JLabel(text);
        label.setForeground(UITheme.TEXT);
        label.setFont(label.getFont().deriveFont(Font.BOLD, 12f));
        return label;
    }

    private void styleInput(JTextField field) {
        field.setPreferredSize(new Dimension(260, 38));
        field.setFont(field.getFont().deriveFont(13f));
    }

    @SuppressWarnings("unchecked")
    private void deactivate(MasterDataDao.Type type) {
        JTable table = tables.get(type);
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select a record from the table first.", "No record selected", JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        java.util.List<Entry> entries = (java.util.List<Entry>) table.getClientProperty("entryRows");
        if (JOptionPane.showConfirmDialog(this, "Deactivate '" + entries.get(table.convertRowIndexToModel(row)).name() + "'?",
                "Confirm deactivation", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try {
            dao.deactivate(type, entries.get(table.convertRowIndexToModel(row)).id());
            load(type);
        } catch (SQLException ex) {
            JOptionPane.showMessageDialog(this, "Unable to deactivate record: " + ex.getMessage(), "Update failed", JOptionPane.ERROR_MESSAGE);
        }
    }
}
