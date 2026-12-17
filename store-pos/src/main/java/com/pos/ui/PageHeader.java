package com.pos.ui;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

/** Dark navy screen header with the Prixo logo, used by every module screen. */
public final class PageHeader {
    private static final Color NAVY = new Color(15, 29, 49);

    private PageHeader() {}

    /** @param breadcrumb e.g. "PRIXO BILLING / REPORTS"; @param right optional component for the right edge. */
    public static JComponent create(String breadcrumb, String title, String subtitle, JComponent right) {
        JPanel header = new JPanel(new BorderLayout(16, 0));
        header.setBackground(NAVY);
        header.setBorder(new EmptyBorder(14, 24, 14, 24));

        JPanel text = new JPanel();
        text.setOpaque(false);
        text.setLayout(new BoxLayout(text, BoxLayout.Y_AXIS));
        text.add(label(breadcrumb, Font.BOLD, 10, new Color(110, 205, 196)));
        text.add(Box.createVerticalStrut(2));
        text.add(label(title, Font.BOLD, 22, Color.WHITE));
        text.add(Box.createVerticalStrut(2));
        text.add(label(subtitle, Font.PLAIN, 12, new Color(185, 205, 222)));

        JPanel left = new JPanel(new BorderLayout(14, 0));
        left.setOpaque(false);
        JPanel markWrap = new JPanel(new GridBagLayout());
        markWrap.setOpaque(false);
        markWrap.add(LogoMark.create(46));
        left.add(markWrap, BorderLayout.WEST);
        left.add(text, BorderLayout.CENTER);

        header.add(left, BorderLayout.WEST);
        if (right != null) header.add(right, BorderLayout.EAST);
        return header;
    }

    private static JLabel label(String text, int style, int size, Color color) {
        JLabel l = new JLabel(text);
        l.setFont(new Font("Segoe UI", style, size));
        l.setForeground(color);
        return l;
    }

    /** Small rounded chip for the right side of a header (e.g. "ADMIN"). */
    public static JComponent chip(String text) {
        JLabel l = new JLabel(text, SwingConstants.CENTER) {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(0, 150, 143, 70));
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), getHeight(), getHeight());
                g2.dispose();
                super.paintComponent(g);
            }
        };
        l.setForeground(new Color(140, 235, 225));
        l.setFont(new Font("Segoe UI", Font.BOLD, 11));
        l.setBorder(new EmptyBorder(6, 14, 6, 14));
        JPanel wrap = new JPanel(new GridBagLayout());
        wrap.setOpaque(false);
        wrap.add(l);
        return wrap;
    }
}
