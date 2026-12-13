package com.pos.ui;

import com.pos.security.AmcService;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Date;

/**
 * Developer-only AMC screen, opened from the login page (AMC link or Ctrl+Shift+A).
 * Needs the developer password. Shop admins do not have it, so they cannot change the AMC date.
 */
public final class AmcDialog {

    private AmcDialog() {
    }

    /** Asks for the developer password and, if correct, opens the AMC editor. Returns true if the date was changed. */
    public static boolean open(Window owner) {
        JPasswordField pw = new JPasswordField(20);
        JPanel p = new JPanel(new BorderLayout(0, 8));
        p.add(new JLabel("Developer password"), BorderLayout.NORTH);
        p.add(pw, BorderLayout.CENTER);
        JOptionPane pane = new JOptionPane(p, JOptionPane.PLAIN_MESSAGE, JOptionPane.OK_CANCEL_OPTION);
        JDialog d = pane.createDialog(owner, "AMC - Service access");
        d.addWindowFocusListener(new java.awt.event.WindowAdapter() {
            @Override
            public void windowGainedFocus(java.awt.event.WindowEvent e) {
                pw.requestFocusInWindow();
            }
        });
        d.setVisible(true);
        Object v = pane.getValue();
        char[] secret = pw.getPassword();
        try {
            if (!(v instanceof Integer i) || i != JOptionPane.OK_OPTION) return false;
            if (!AmcService.verifyDeveloper(secret)) {
                JOptionPane.showMessageDialog(owner, "Wrong developer password.", "AMC", JOptionPane.ERROR_MESSAGE);
                return false;
            }
            return editor(owner, new char[][]{secret.clone()});
        } finally {
            java.util.Arrays.fill(secret, '\0');
        }
    }

    private static boolean editor(Window owner, char[][] devPassword) {
        AmcService.Status st = AmcService.status();
        JDialog dlg = new JDialog(owner, "AMC Settings (Developer)", Dialog.ModalityType.APPLICATION_MODAL);
        boolean[] changed = {false};

        LocalDate start = st.endDate() != null ? st.endDate() : LocalDate.now().plusYears(1);
        SpinnerDateModel model = new SpinnerDateModel(toDate(start), null, null, java.util.Calendar.DAY_OF_MONTH);
        JSpinner spinner = new JSpinner(model);
        spinner.setEditor(new JSpinner.DateEditor(spinner, "dd-MM-yyyy"));
        JTextField note = new JTextField(AmcService.note(), 28);
        JLabel current = new JLabel("<html><b>Current status:</b> " + esc(st.message()) + "</html>");

        JButton plus1 = new JButton("+1 year from today");
        plus1.addActionListener(e -> model.setValue(toDate(LocalDate.now().plusYears(1))));
        JButton plusEnd = new JButton("+1 year from current end");
        plusEnd.setEnabled(st.endDate() != null);
        plusEnd.addActionListener(e -> model.setValue(toDate(st.endDate().plusYears(1))));

        JButton save = new JButton("Save AMC Date");
        UITheme.stylePrimary(save);
        save.addActionListener(e -> {
            LocalDate chosen = ((Date) model.getValue()).toInstant().atZone(ZoneId.systemDefault()).toLocalDate();
            try {
                AmcService.setAmcDate(devPassword[0], chosen, note.getText().trim());
                changed[0] = true;
                JOptionPane.showMessageDialog(dlg, "AMC end date saved: " + chosen.format(AmcService.DISPLAY),
                        "AMC", JOptionPane.INFORMATION_MESSAGE);
                dlg.dispose();
            } catch (RuntimeException ex) {
                JOptionPane.showMessageDialog(dlg, ex.getMessage(), "AMC", JOptionPane.ERROR_MESSAGE);
            }
        });

        JButton changePw = new JButton("Change developer password");
        changePw.addActionListener(e -> changePassword(dlg, devPassword));

        JPanel form = new JPanel(new GridBagLayout());
        form.setBorder(new EmptyBorder(16, 18, 8, 18));
        GridBagConstraints g = new GridBagConstraints();
        g.insets = new Insets(6, 4, 6, 4);
        g.fill = GridBagConstraints.HORIZONTAL;
        g.gridx = 0; g.gridy = 0; g.gridwidth = 3;
        form.add(current, g);
        g.gridy = 1; g.gridwidth = 1;
        form.add(new JLabel("AMC end date"), g);
        g.gridx = 1;
        form.add(spinner, g);
        g.gridx = 2;
        form.add(plus1, g);
        g.gridx = 1; g.gridy = 2; g.gridwidth = 2;
        form.add(plusEnd, g);
        g.gridx = 0; g.gridy = 3; g.gridwidth = 1;
        form.add(new JLabel("Note (optional)"), g);
        g.gridx = 1; g.gridwidth = 2;
        form.add(note, g);
        g.gridx = 0; g.gridy = 4; g.gridwidth = 3;
        form.add(new JLabel("<html><span style='color:gray'>After this date the app will not allow sign-in.<br>"
                + "Only the developer password can change it; shop admins cannot.</span></html>"), g);

        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT, 8, 8));
        buttons.add(changePw);
        JButton close = new JButton("Close");
        close.addActionListener(e -> dlg.dispose());
        buttons.add(close);
        buttons.add(save);

        dlg.setLayout(new BorderLayout());
        dlg.add(form, BorderLayout.CENTER);
        dlg.add(buttons, BorderLayout.SOUTH);
        dlg.pack();
        dlg.setLocationRelativeTo(owner);
        dlg.setVisible(true);
        return changed[0];
    }

    private static void changePassword(Component parent, char[][] current) {
        JPasswordField a = new JPasswordField(18);
        JPasswordField b = new JPasswordField(18);
        JPanel p = new JPanel(new GridLayout(0, 1, 0, 6));
        p.add(new JLabel("New developer password (min 8 characters)"));
        p.add(a);
        p.add(new JLabel("Repeat new password"));
        p.add(b);
        int r = JOptionPane.showConfirmDialog(parent, p, "Change developer password",
                JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE);
        if (r != JOptionPane.OK_OPTION) return;
        char[] n1 = a.getPassword();
        char[] n2 = b.getPassword();
        try {
            if (!java.util.Arrays.equals(n1, n2)) {
                JOptionPane.showMessageDialog(parent, "The two passwords do not match.");
                return;
            }
            AmcService.changeDeveloperPassword(current[0], n1);
            current[0] = n1.clone(); // keep using the new password for this session
            JOptionPane.showMessageDialog(parent, "Developer password changed.\nRemember it - it cannot be recovered.");
        } catch (RuntimeException ex) {
            JOptionPane.showMessageDialog(parent, ex.getMessage(), "AMC", JOptionPane.ERROR_MESSAGE);
        } finally {
            java.util.Arrays.fill(n1, '\0');
            java.util.Arrays.fill(n2, '\0');
        }
    }

    private static Date toDate(LocalDate d) {
        return Date.from(d.atStartOfDay(ZoneId.systemDefault()).toInstant());
    }

    private static String esc(String s) {
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }
}
