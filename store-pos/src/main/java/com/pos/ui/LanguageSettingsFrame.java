package com.pos.ui;

import com.pos.i18n.LanguageManager;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** Language preference dialog. Applying a language refreshes the active screen. */
public final class LanguageSettingsFrame extends JDialog {
    public LanguageSettingsFrame(Window owner, Runnable afterApply) {
        super(owner, "Language Settings", ModalityType.APPLICATION_MODAL);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setSize(430, 260);
        setResizable(false);
        setLocationRelativeTo(owner);
        JPanel root = new JPanel(new BorderLayout(12, 18));
        root.setBorder(new EmptyBorder(22, 24, 22, 24));
        JLabel heading = new JLabel("Choose application language");
        heading.setFont(new Font("Segoe UI", Font.BOLD, 19));
        root.add(heading, BorderLayout.NORTH);
        JPanel center = new JPanel(new GridLayout(2, 1, 0, 8));
        center.add(new JLabel("Language / மொழி / ಭಾಷೆ / ഭാഷ / भाषा"));
        JComboBox<LanguageManager.Language> languages = new JComboBox<>(LanguageManager.languages().toArray(LanguageManager.Language[]::new));
        for (int i = 0; i < languages.getItemCount(); i++) {
            if (languages.getItemAt(i).code().equals(LanguageManager.languageCode())) { languages.setSelectedIndex(i); break; }
        }
        center.add(languages);
        root.add(center, BorderLayout.CENTER);
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton cancel = new JButton("Cancel");
        JButton apply = new JButton("Apply & Refresh");
        apply.addActionListener(e -> {
            LanguageManager.Language selected = (LanguageManager.Language) languages.getSelectedItem();
            if (selected == null) return;
            try {
                LanguageManager.setLanguage(selected.code());
                dispose();
                if (afterApply != null) afterApply.run();
            } catch (RuntimeException ex) {
                JOptionPane.showMessageDialog(this, ex.getMessage(), "Language Settings", JOptionPane.ERROR_MESSAGE);
            }
        });
        cancel.addActionListener(e -> dispose());
        buttons.add(cancel); buttons.add(apply);
        root.add(buttons, BorderLayout.SOUTH);
        setContentPane(root);
    }
}
