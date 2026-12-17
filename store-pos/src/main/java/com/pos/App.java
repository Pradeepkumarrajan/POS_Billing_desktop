package com.pos;

import com.pos.db.Database;
import com.pos.dao.UserDao;
import com.pos.service.BackupService;
import com.pos.ui.DbSettingsDialog;
import com.pos.ui.LoginFrame;
import com.pos.ui.UITheme;

import javax.swing.*;

public class App {
    public static void main(String[] args) {
        // Prixo Billing icon on every window and dialog (title bar + taskbar)
        java.net.URL iconUrl = App.class.getResource("/images/prixo-logo.png");
        if (iconUrl != null) {
            java.awt.Image icon = new javax.swing.ImageIcon(iconUrl).getImage();
            java.awt.Toolkit.getDefaultToolkit().addAWTEventListener(e -> {
                if (e.getID() == java.awt.event.WindowEvent.WINDOW_OPENED
                        && e.getSource() instanceof java.awt.Window w) {
                    w.setIconImage(icon);
                    javax.swing.SwingUtilities.invokeLater(() -> com.pos.ui.TablePolish.polishAll(w));
                }
            }, java.awt.AWTEvent.WINDOW_EVENT_MASK);
        }

        UITheme.install();

        // Connect to MySQL; if that fails (first run, wrong password, server off) ask for the settings.
        String problem = Database.testConnection(Database.config());
        while (problem != null) {
            if (!DbSettingsDialog.showDialog(null, problem)) {
                System.exit(1);
            }
            problem = Database.testConnection(Database.config());
        }

        try {
            Database.init();
            new UserDao().initializeUsers();
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(null,
                    "Could not prepare the MySQL database:\n" + ex.getMessage(),
                    "Prixo Billing", JOptionPane.ERROR_MESSAGE);
            System.exit(1);
        }

        // One automatic backup per day, in the background (does not delay start-up).
        Thread t = new Thread(BackupService::autoBackupIfDue, "auto-backup");
        t.setDaemon(true);
        t.start();

        Runtime.getRuntime().addShutdownHook(new Thread(Database::closePool));
        SwingUtilities.invokeLater(() -> new LoginFrame().setVisible(true));
    }
}
