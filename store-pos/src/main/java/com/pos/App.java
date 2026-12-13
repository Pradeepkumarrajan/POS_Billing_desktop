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
                    "Billing Buddy", JOptionPane.ERROR_MESSAGE);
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
