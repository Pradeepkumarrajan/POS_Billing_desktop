package com.pos.ui;

import com.pos.db.Database;
import com.pos.db.DbConfig;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/**
 * MySQL connection settings. Shown automatically when the app cannot connect
 * (first run, wrong password, MySQL service stopped, server PC changed...).
 */
public class DbSettingsDialog extends JDialog {

    private final JTextField host = new JTextField();
    private final JTextField port = new JTextField();
    private final JTextField database = new JTextField();
    private final JTextField user = new JTextField();
    private final JPasswordField password = new JPasswordField();
    private final JLabel result = new JLabel(" ");
    private boolean saved;

    public DbSettingsDialog(Window owner, String problem) {
        super(owner, "Billing Buddy | MySQL Database Connection", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        DbConfig c = Database.config();
        host.setText(c.host());
        port.setText(String.valueOf(c.port()));
        database.setText(c.database());
        user.setText(c.user());
        password.setText(c.password());

        JPanel root = new JPanel(new BorderLayout(0, 12));
        root.setBorder(new EmptyBorder(18, 20, 16, 20));
        root.setBackground(UITheme.CANVAS);
        root.add(UITheme.pageHeader("MySQL Database Connection",
                "Billing Buddy stores all data in MySQL. Enter the server details."), BorderLayout.NORTH);

        JPanel form = new JPanel(new GridBagLayout());
        form.setBackground(Color.WHITE);
        form.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UITheme.BORDER), new EmptyBorder(14, 14, 14, 14)));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 6, 6, 6);
        g.fill = GridBagConstraints.HORIZONTAL;
        String[] labels = {"Server (host / IP)", "Port", "Database name", "MySQL user", "MySQL password"};
        JComponent[] fields = {host, port, database, user, password};
        for (int i = 0; i < labels.length; i++) {
            g.gridx = 0; g.gridy = i; g.weightx = 0;
            form.add(new JLabel(labels[i]), g);
            g.gridx = 1; g.weightx = 1;
            fields[i].setPreferredSize(new Dimension(300, 34));
            form.add(fields[i], g);
        }
        g.gridx = 0; g.gridy = labels.length; g.gridwidth = 2;
        JLabel hint = new JLabel("<html><span style='color:#707E91'>Same PC: use <b>localhost</b>. "
                + "Other billing counters: use the IP of the PC that runs MySQL (e.g. 192.168.1.10).<br>"
                + "The database is created automatically if it does not exist.</span></html>");
        form.add(hint, g);
        g.gridy++;
        result.setForeground(UITheme.DANGER);
        if (problem != null && !problem.isBlank()) result.setText(wrap("Cannot connect: " + problem));
        form.add(result, g);
        root.add(form, BorderLayout.CENTER);

        JButton test = new JButton("Test Connection");
        UITheme.styleSecondary(test);
        test.addActionListener(e -> test());
        JButton save = new JButton("Save & Connect");
        UITheme.stylePrimary(save);
        save.addActionListener(e -> save());
        JButton cancel = new JButton("Exit");
        UITheme.styleSecondary(cancel);
        cancel.addActionListener(e -> dispose());

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(test);
        buttons.add(cancel);
        buttons.add(save);
        root.add(buttons, BorderLayout.SOUTH);

        setContentPane(root);
        getRootPane().setDefaultButton(save);
        pack();
        setMinimumSize(new Dimension(560, getHeight()));
        setLocationRelativeTo(owner);
    }

    private static String wrap(String s) {
        String safe = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<html><div style='width:420px'>" + safe + "</div></html>";
    }

    private DbConfig read() {
        int p;
        try {
            p = Integer.parseInt(port.getText().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException("Port must be a number (normally 3306).");
        }
        String db = database.getText().trim();
        if (!DbConfig.validDatabaseName(db)) {
            throw new IllegalArgumentException("Database name may only use letters, numbers and _ .");
        }
        if (host.getText().isBlank() || user.getText().isBlank()) {
            throw new IllegalArgumentException("Enter the server and MySQL user.");
        }
        return new DbConfig(host.getText().trim(), p, db, user.getText().trim(),
                new String(password.getPassword()), Database.config().extraUrl());
    }

    private boolean test() {
        try {
            DbConfig cfg = read();
            setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
            String err = Database.testConnection(cfg);
            setCursor(Cursor.getDefaultCursor());
            if (err == null) {
                result.setForeground(UITheme.SUCCESS);
                result.setText("Connected successfully.");
                return true;
            }
            result.setForeground(UITheme.DANGER);
            result.setText(wrap("Cannot connect: " + err));
        } catch (IllegalArgumentException ex) {
            result.setForeground(UITheme.DANGER);
            result.setText(ex.getMessage());
        }
        pack();
        return false;
    }

    private void save() {
        if (!test()) return;
        try {
            DbConfig cfg = read();
            cfg.save();
            Database.reconfigure(cfg);
            saved = true;
            dispose();
        } catch (Exception ex) {
            result.setForeground(UITheme.DANGER);
            result.setText(wrap("Could not save settings: " + ex.getMessage()));
        }
    }

    /** Shows the dialog; returns true when new working settings were saved. */
    public static boolean showDialog(Window owner, String problem) {
        DbSettingsDialog d = new DbSettingsDialog(owner, problem);
        d.setVisible(true);
        return d.saved;
    }
}
