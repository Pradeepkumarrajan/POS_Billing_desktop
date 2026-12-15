package com.pos.ui;

import com.pos.security.UserSession;
import com.pos.service.BackupService;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.SimpleDateFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.function.BiConsumer;

/** Admin screen: back up the MySQL database, restore a backup, and set up the automatic daily backup. */
public class BackupFrame extends JDialog {

    private final JTextField folderField = new JTextField();
    private final JCheckBox autoBox = new JCheckBox("Take an automatic backup every day (when the app starts)");
    private final JSpinner keepSpinner = new JSpinner(new SpinnerNumberModel(30, 1, 365, 1));
    private final DefaultTableModel model = new DefaultTableModel(new String[]{"Backup file", "Size", "Created"}, 0) {
        @Override
        public boolean isCellEditable(int r, int c) {
            return false;
        }
    };
    private final JTable table = new JTable(model);
    private final JProgressBar progress = new JProgressBar(0, 100);
    private final JLabel status = new JLabel("Ready");
    private List<Path> files = List.of();
    private final JButton[] actionButtons;

    public BackupFrame(Window owner) {
        super(owner, "Backup & Restore", ModalityType.APPLICATION_MODAL);
        if (UserSession.current() == null || !UserSession.current().isAdmin()) {
            throw new SecurityException("Only an administrator can use Backup & Restore.");
        }
        setSize(860, 620);
        setLocationRelativeTo(owner);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);

        JPanel root = new JPanel(new BorderLayout(0, 14));
        root.setBackground(UITheme.CANVAS);
        root.setBorder(new EmptyBorder(18, 20, 18, 20));
        root.add(UITheme.pageHeader("Backup & Restore",
                "Keep a copy of all billing data safe. Save backups to a pen drive or another disk too."), BorderLayout.NORTH);

        // ---------- settings card ----------
        JPanel settings = card();
        settings.setLayout(new GridBagLayout());
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(5, 6, 5, 6);
        g.fill = GridBagConstraints.HORIZONTAL;

        g.gridx = 0; g.gridy = 0;
        settings.add(new JLabel("Backup folder"), g);
        g.gridx = 1; g.weightx = 1;
        settings.add(folderField, g);
        g.gridx = 2; g.weightx = 0;
        JButton browse = new JButton("Browse...");
        UITheme.styleSecondary(browse);
        browse.addActionListener(e -> chooseFolder());
        settings.add(browse, g);
        g.gridx = 3;
        JButton openFolder = new JButton("Open folder");
        UITheme.styleSecondary(openFolder);
        openFolder.addActionListener(e -> openFolder());
        settings.add(openFolder, g);

        g.gridx = 0; g.gridy = 1; g.gridwidth = 2;
        autoBox.setOpaque(false);
        settings.add(autoBox, g);
        g.gridwidth = 1;
        g.gridx = 2;
        settings.add(new JLabel("Keep last (days)"), g);
        g.gridx = 3;
        settings.add(keepSpinner, g);

        g.gridx = 3; g.gridy = 2;
        JButton saveSettings = new JButton("Save settings");
        UITheme.styleSecondary(saveSettings);
        saveSettings.addActionListener(e -> saveSettings(true));
        settings.add(saveSettings, g);

        // ---------- backups list ----------
        UITheme.styleTable(table);
        table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
        table.getColumnModel().getColumn(0).setPreferredWidth(420);
        JScrollPane scroll = new JScrollPane(table);
        scroll.setBorder(BorderFactory.createLineBorder(UITheme.BORDER));

        JPanel center = new JPanel(new BorderLayout(0, 12));
        center.setOpaque(false);
        center.add(settings, BorderLayout.NORTH);
        center.add(scroll, BorderLayout.CENTER);
        root.add(center, BorderLayout.CENTER);

        // ---------- actions ----------
        JButton backupNow = new JButton("Backup Now");
        UITheme.stylePrimary(backupNow);
        backupNow.addActionListener(e -> backupNow(null));

        JButton backupTo = new JButton("Backup to Pen Drive / Other...");
        UITheme.styleSecondary(backupTo);
        backupTo.addActionListener(e -> backupToChosenFile());

        JButton restoreSel = new JButton("Restore Selected");
        UITheme.styleDanger(restoreSel);
        restoreSel.addActionListener(e -> restoreSelected());

        JButton restoreFile = new JButton("Restore from File...");
        UITheme.styleDanger(restoreFile);
        restoreFile.addActionListener(e -> restoreFromFile());

        actionButtons = new JButton[]{backupNow, backupTo, restoreSel, restoreFile, browse, saveSettings};

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.LEFT, 8, 0));
        buttons.setOpaque(false);
        buttons.add(backupNow);
        buttons.add(backupTo);
        buttons.add(Box.createHorizontalStrut(20));
        buttons.add(restoreSel);
        buttons.add(restoreFile);

        progress.setStringPainted(true);
        status.setForeground(UITheme.MUTED);
        JPanel bottom = new JPanel(new BorderLayout(0, 8));
        bottom.setOpaque(false);
        bottom.add(buttons, BorderLayout.NORTH);
        bottom.add(progress, BorderLayout.CENTER);
        bottom.add(status, BorderLayout.SOUTH);
        root.add(bottom, BorderLayout.SOUTH);

        setContentPane(root);
        loadSettings();
        refreshList();
    }

    private static JPanel card() {
        JPanel p = new JPanel();
        p.setBackground(Color.WHITE);
        p.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(UITheme.BORDER), new EmptyBorder(10, 10, 10, 10)));
        return p;
    }

    // ---------------- settings ----------------

    private void loadSettings() {
        BackupService.Settings s = BackupService.settings();
        folderField.setText(s.folder().toString());
        autoBox.setSelected(s.autoDaily());
        keepSpinner.setValue(s.keep());
    }

    private boolean saveSettings(boolean showMessage) {
        String f = folderField.getText().trim();
        if (f.isEmpty()) {
            JOptionPane.showMessageDialog(this, "Choose a backup folder.", "Backup", JOptionPane.WARNING_MESSAGE);
            return false;
        }
        try {
            Files.createDirectories(Path.of(f));
            BackupService.saveSettings(new BackupService.Settings(Path.of(f), autoBox.isSelected(),
                    (Integer) keepSpinner.getValue()));
            refreshList();
            if (showMessage) status.setText("Settings saved.");
            return true;
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Could not use this folder:\n" + ex.getMessage(),
                    "Backup", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }

    private void chooseFolder() {
        JFileChooser fc = new JFileChooser(folderField.getText());
        fc.setFileSelectionMode(JFileChooser.DIRECTORIES_ONLY);
        fc.setDialogTitle("Choose backup folder");
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) {
            folderField.setText(fc.getSelectedFile().getAbsolutePath());
            saveSettings(true);
        }
    }

    private void openFolder() {
        try {
            Path p = Path.of(folderField.getText().trim());
            Files.createDirectories(p);
            Desktop.getDesktop().open(p.toFile());
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Could not open the folder.\n" + ex.getMessage());
        }
    }

    private void refreshList() {
        model.setRowCount(0);
        files = BackupService.list(Path.of(folderField.getText().trim()));
        SimpleDateFormat f = new SimpleDateFormat("dd-MM-yyyy  hh:mm a");
        for (Path p : files) {
            long size = 0, time = 0;
            try {
                size = Files.size(p);
                time = Files.getLastModifiedTime(p).toMillis();
            } catch (IOException ignored) {
                // show what we can
            }
            model.addRow(new Object[]{p.getFileName().toString(), humanSize(size), f.format(new Date(time))});
        }
        status.setText(files.isEmpty() ? "No backups in this folder yet." : files.size() + " backup(s) found.");
    }

    private static String humanSize(long b) {
        if (b < 1024) return b + " B";
        if (b < 1024 * 1024) return String.format("%.1f KB", b / 1024.0);
        return String.format("%.1f MB", b / (1024.0 * 1024));
    }

    // ---------------- backup ----------------

    private void backupNow(Path target) {
        if (target == null && !saveSettings(false)) return;
        runTask("Backup", (report) -> {
            Path made;
            if (target == null) {
                made = BackupService.backupToFolder(Path.of(folderField.getText().trim()), "Backup", report);
            } else {
                BackupService.backup(target, report);
                made = target;
            }
            return "Backup saved:\n" + made;
        });
    }

    private void backupToChosenFile() {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Save backup to (pen drive, D: drive, Google Drive folder...)");
        fc.setSelectedFile(new java.io.File("PrixoBilling_Backup_"
                + LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmm")) + ".zip"));
        if (fc.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) return;
        Path p = fc.getSelectedFile().toPath();
        if (!p.getFileName().toString().toLowerCase().endsWith(".zip")) p = p.resolveSibling(p.getFileName() + ".zip");
        backupNow(p);
    }

    // ---------------- restore ----------------

    private void restoreSelected() {
        int row = table.getSelectedRow();
        if (row < 0) {
            JOptionPane.showMessageDialog(this, "Select a backup in the list first.", "Restore",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        restore(files.get(table.convertRowIndexToModel(row)));
    }

    private void restoreFromFile() {
        JFileChooser fc = new JFileChooser(folderField.getText());
        fc.setDialogTitle("Choose a Prixo Billing backup (.zip)");
        fc.setFileFilter(new javax.swing.filechooser.FileNameExtensionFilter("Prixo Billing backup", "zip", "sql"));
        if (fc.showOpenDialog(this) == JFileChooser.APPROVE_OPTION) restore(fc.getSelectedFile().toPath());
    }

    private void restore(Path file) {
        List<String> info;
        try {
            info = BackupService.inspect(file);
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, ex.getMessage(), "Restore", JOptionPane.ERROR_MESSAGE);
            return;
        }
        String created = info.size() > 1 ? info.get(1) : "";
        String typed = JOptionPane.showInputDialog(this,
                "<html><b>Restore will REPLACE all current data</b> with this backup:<br><br>"
                        + file.getFileName() + "<br>" + created + "<br><br>"
                        + "A safety backup of the current data is taken first.<br>"
                        + "Make sure no other counter is billing right now.<br><br>"
                        + "Type <b>RESTORE</b> to continue:</html>",
                "Confirm restore", JOptionPane.WARNING_MESSAGE);
        if (typed == null || !"RESTORE".equals(typed.trim())) return;

        runTask("Restore", (report) -> {
            Path safety = BackupService.restore(file, report);
            return "Restore completed.\n\nSafety backup of the old data:\n" + safety
                    + "\n\nPlease sign in again so every screen loads the restored data.";
        }, true);
    }

    // ---------------- worker ----------------

    private interface Task {
        String run(BiConsumer<String, Integer> report) throws Exception;
    }

    private void runTask(String title, Task task) {
        runTask(title, task, false);
    }

    private void runTask(String title, Task task, boolean logoutAfter) {
        for (JButton b : actionButtons) b.setEnabled(false);
        progress.setValue(0);
        setCursor(Cursor.getPredefinedCursor(Cursor.WAIT_CURSOR));
        new SwingWorker<String, Object[]>() {
            @Override
            protected String doInBackground() throws Exception {
                return task.run((msg, pct) -> publish(new Object[]{msg, pct}));
            }

            @Override
            protected void process(List<Object[]> chunks) {
                Object[] last = chunks.get(chunks.size() - 1);
                status.setText((String) last[0]);
                progress.setValue((Integer) last[1]);
            }

            @Override
            protected void done() {
                setCursor(Cursor.getDefaultCursor());
                for (JButton b : actionButtons) b.setEnabled(true);
                try {
                    String msg = get();
                    progress.setValue(100);
                    refreshList();
                    JOptionPane.showMessageDialog(BackupFrame.this, msg, title, JOptionPane.INFORMATION_MESSAGE);
                    if (logoutAfter) {
                        dispose();
                        for (Window w : Window.getWindows()) {
                            if (w.isDisplayable()) w.dispose();
                        }
                        UserSession.end();
                        new LoginFrame().setVisible(true);
                    }
                } catch (Exception ex) {
                    Throwable cause = ex.getCause() == null ? ex : ex.getCause();
                    status.setText(title + " failed.");
                    JOptionPane.showMessageDialog(BackupFrame.this, title + " failed:\n" + cause.getMessage(),
                            title, JOptionPane.ERROR_MESSAGE);
                }
            }
        }.execute();
    }
}
