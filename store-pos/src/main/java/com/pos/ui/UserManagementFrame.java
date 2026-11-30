package com.pos.ui;

import com.pos.dao.UserDao;
import com.pos.dao.UserDao.UserRecord;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.sql.SQLException;
import java.text.SimpleDateFormat;
import java.util.Date;

/** Admin-only screen for creating and maintaining SmartPOS users. */
public class UserManagementFrame extends JFrame {
    private final UserDao dao = new UserDao();
    private final DefaultTableModel model = new DefaultTableModel(
            new Object[]{"ID", "Username", "Full name", "Role", "Status", "Created"}, 0) {
        @Override public boolean isCellEditable(int row, int column) { return false; }
    };
    private final JTable table = new JTable(model);
    private final JLabel status = new JLabel(" ");
    private final Color navy = new Color(18, 29, 48), teal = new Color(16, 150, 145);

    public UserManagementFrame() {
        super("SmartPOS | User Management");
        if (UserSession.current() == null || !UserSession.current().isAdmin())
            throw new SecurityException("Administrator access required");
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(980, 620); setMinimumSize(new Dimension(820, 520)); setLocationRelativeTo(null);
        setLayout(new BorderLayout(16, 16));
        ((JComponent) getContentPane()).setBorder(new EmptyBorder(22, 24, 18, 24));
        add(header(), BorderLayout.NORTH);
        configureTable(); add(new JScrollPane(table), BorderLayout.CENTER);
        add(footer(), BorderLayout.SOUTH);
        loadUsers();
    }

    private JPanel header() {
        JPanel p = new JPanel(new BorderLayout()); p.setOpaque(false);
        JPanel titles = new JPanel(); titles.setOpaque(false); titles.setLayout(new BoxLayout(titles, BoxLayout.Y_AXIS));
        JLabel title = new JLabel("User Management"); title.setFont(new Font("Segoe UI", Font.BOLD, 26)); title.setForeground(navy);
        JLabel sub = new JLabel("Create staff accounts and manage access to SmartPOS"); sub.setForeground(new Color(110, 120, 135));
        titles.add(title); titles.add(Box.createVerticalStrut(5)); titles.add(sub);
        JButton add = actionButton("+  Create User", teal); add.addActionListener(e -> createUser());
        p.add(titles, BorderLayout.WEST); p.add(add, BorderLayout.EAST); return p;
    }

    private void configureTable() {
        table.setRowHeight(38); table.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        table.getTableHeader().setFont(new Font("Segoe UI", Font.BOLD, 12));
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION); table.setFillsViewportHeight(true);
        table.getColumnModel().getColumn(0).setMinWidth(0); table.getColumnModel().getColumn(0).setMaxWidth(0);
        table.getColumnModel().getColumn(0).setWidth(0);
        table.getColumnModel().getColumn(1).setPreferredWidth(130);
        table.getColumnModel().getColumn(2).setPreferredWidth(220);
    }

    private JPanel footer() {
        JPanel p = new JPanel(new BorderLayout(10, 8)); p.setOpaque(false);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0)); actions.setOpaque(false);
        JButton edit = actionButton("Edit Details", navy); edit.addActionListener(e -> editUser());
        JButton reset = actionButton("Reset Password", new Color(75, 95, 120)); reset.addActionListener(e -> resetPassword());
        JButton toggle = actionButton("Activate / Deactivate", new Color(170, 105, 35)); toggle.addActionListener(e -> toggleStatus());
        JButton refresh = actionButton("Refresh", new Color(95, 105, 120)); refresh.addActionListener(e -> loadUsers());
        actions.add(edit); actions.add(reset); actions.add(toggle); actions.add(refresh);
        status.setForeground(new Color(90, 105, 120));
        p.add(actions, BorderLayout.NORTH); p.add(status, BorderLayout.SOUTH); return p;
    }

    private JButton actionButton(String text, Color color) {
        JButton b = new JButton(text); b.setFont(new Font("Segoe UI", Font.BOLD, 12));
        b.setForeground(Color.WHITE); b.setBackground(color); b.setFocusPainted(false);
        b.setBorder(new EmptyBorder(10, 15, 10, 15)); b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        return b;
    }

    private void loadUsers() {
        model.setRowCount(0);
        try {
            for (UserRecord u : dao.findAll()) model.addRow(new Object[]{u.id(), u.username(), u.fullName(), u.role(),
                    u.active() ? "ACTIVE" : "INACTIVE", new SimpleDateFormat("dd-MMM-yyyy").format(new Date(u.createdAt()))});
            status.setText("  " + model.getRowCount() + " user account(s)");
        } catch (SQLException ex) { showError("Unable to load users", ex); }
    }

    private UserRecord selectedUser() {
        int row = table.getSelectedRow();
        if (row < 0) { JOptionPane.showMessageDialog(this, "Select a user first."); return null; }
        String id = String.valueOf(model.getValueAt(row, 0));
        try { return dao.findAll().stream().filter(u -> u.id().equals(id)).findFirst().orElse(null); }
        catch (SQLException ex) { showError("Unable to read selected user", ex); return null; }
    }

    private void createUser() {
        JTextField username = new JTextField(); JTextField fullName = new JTextField();
        JPasswordField password = new JPasswordField(); JComboBox<String> role = new JComboBox<>(new String[]{"CASHIER", "ADMIN"});
        JPanel form = formPanel(new String[]{"Username", "Full name", "Temporary password", "Role"}, new JComponent[]{username, fullName, password, role});
        int choice = JOptionPane.showConfirmDialog(this, form, "Create SmartPOS user", JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (choice != JOptionPane.OK_OPTION) return;
        char[] secret = password.getPassword();
        try {
            dao.createUser(username.getText(), fullName.getText(), secret, String.valueOf(role.getSelectedItem()));
            status.setText("User created successfully."); loadUsers();
        } catch (IllegalArgumentException ex) { JOptionPane.showMessageDialog(this, ex.getMessage(), "Validation", JOptionPane.WARNING_MESSAGE); }
        catch (SQLException ex) { JOptionPane.showMessageDialog(this, "Could not create user. Username may already exist.\n" + ex.getMessage(), "Create user failed", JOptionPane.ERROR_MESSAGE); }
        finally { java.util.Arrays.fill(secret, '\0'); }
    }

    private void editUser() {
        UserRecord u = selectedUser(); if (u == null) return;
        JTextField fullName = new JTextField(u.fullName()); JComboBox<String> role = new JComboBox<>(new String[]{"ADMIN", "CASHIER"}); role.setSelectedItem(u.role());
        JPanel form = formPanel(new String[]{"Username (cannot change here)", "Full name", "Role"},
                new JComponent[]{readOnly(u.username()), fullName, role});
        if (JOptionPane.showConfirmDialog(this, form, "Edit user", JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        try { dao.updateUser(u.id(), fullName.getText(), String.valueOf(role.getSelectedItem())); status.setText("User details updated."); loadUsers(); }
        catch (Exception ex) { JOptionPane.showMessageDialog(this, ex.getMessage(), "Update failed", JOptionPane.WARNING_MESSAGE); }
    }

    private void resetPassword() {
        UserRecord u = selectedUser(); if (u == null) return;
        JPasswordField pass = new JPasswordField(); JPasswordField confirm = new JPasswordField();
        JPanel form = formPanel(new String[]{"New password", "Confirm password"}, new JComponent[]{pass, confirm});
        if (JOptionPane.showConfirmDialog(this, form, "Reset password – " + u.username(), JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return;
        char[] a = pass.getPassword(), b = confirm.getPassword();
        try {
            if (!java.util.Arrays.equals(a, b)) throw new IllegalArgumentException("Passwords do not match");
            dao.resetPassword(u.id(), a); status.setText("Password reset successfully for " + u.username());
        } catch (Exception ex) { JOptionPane.showMessageDialog(this, ex.getMessage(), "Password reset failed", JOptionPane.WARNING_MESSAGE); }
        finally { java.util.Arrays.fill(a, '\0'); java.util.Arrays.fill(b, '\0'); }
    }

    private void toggleStatus() {
        UserRecord u = selectedUser(); if (u == null) return;
        boolean activate = !u.active();
        if (JOptionPane.showConfirmDialog(this, (activate ? "Activate " : "Deactivate ") + u.username() + "?",
                "Confirm status change", JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION) return;
        try { dao.setActive(u.id(), activate, UserSession.current().userId()); status.setText("User status updated."); loadUsers(); }
        catch (Exception ex) { JOptionPane.showMessageDialog(this, ex.getMessage(), "Status update failed", JOptionPane.WARNING_MESSAGE); }
    }

    private JPanel formPanel(String[] labels, JComponent[] fields) {
        JPanel p = new JPanel(new GridBagLayout()); GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(7, 7, 7, 7); g.fill = GridBagConstraints.HORIZONTAL;
        for (int i = 0; i < labels.length; i++) {
            g.gridx = 0; g.gridy = i; g.weightx = 0; p.add(new JLabel(labels[i]), g);
            g.gridx = 1; g.weightx = 1; fields[i].setPreferredSize(new Dimension(240, 32)); p.add(fields[i], g);
        }
        return p;
    }
    private JTextField readOnly(String value) { JTextField f = new JTextField(value); f.setEditable(false); return f; }
    private void showError(String message, Exception ex) { JOptionPane.showMessageDialog(this, message + ": " + ex.getMessage(), "SmartPOS", JOptionPane.ERROR_MESSAGE); }
}
