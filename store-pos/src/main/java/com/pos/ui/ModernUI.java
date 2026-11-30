/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package com.pos.ui;

/**
 *
 * @author user
 */

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTextField;
import javax.swing.border.EmptyBorder;

import java.awt.Color;

import java.awt.Color;

public class ModernUI {

    public static final Color NAVY = new Color(22, 35, 62);
    public static final Color NAVY_LIGHT = new Color(36, 54, 87);
    public static final Color TEAL = new Color(0, 160, 145);
    public static final Color BG = new Color(244, 247, 251);
    public static final Color WHITE = Color.WHITE;
    public static final Color TEXT = new Color(40, 50, 65);
    public static final Color MUTED = new Color(120, 132, 148);
    public static final Color BORDER = new Color(228, 233, 240);

    public static JPanel card() {
        JPanel panel = new JPanel();
        panel.setBackground(WHITE);
        panel.setBorder(new EmptyBorder(20, 22, 20, 22));
        return panel;
    }

    public static JPanel roundedPanel(Color color) {
        return new JPanel() {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON
                );

                g2.setColor(color);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 22, 22);
                g2.dispose();
            }
        };
    }

    public static JButton button(String text, Color color, Color textColor) {

        JButton button = new JButton(text) {
            @Override
            protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();

                g2.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON
                );

                Color bg = getModel().isPressed()
                        ? color.darker()
                        : getModel().isRollover()
                        ? color.brighter()
                        : color;

                g2.setColor(bg);
                g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);

                g2.dispose();

                super.paintComponent(g);
            }
        };

        button.setFont(new Font("Segoe UI", Font.BOLD, 14));
        button.setForeground(textColor);
        button.setBackground(color);
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        button.setFocusPainted(false);
        button.setBorder(new EmptyBorder(12, 20, 12, 20));
        button.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));

        return button;
    }

    public static JTextField textField(String placeholder) {

        JTextField field = new JTextField();

        field.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        field.setForeground(TEXT);
        field.setBackground(WHITE);

        field.setPreferredSize(new Dimension(180, 44));

        field.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(BORDER, 1),
                new EmptyBorder(10, 12, 10, 12)
        ));

        field.setToolTipText(placeholder);

        return field;
    }

    public static JLabel label(String text) {

        JLabel label = new JLabel(text);

        label.setFont(new Font("Segoe UI", Font.BOLD, 13));
        label.setForeground(TEXT);

        return label;
    }

    public static JLabel muted(String text) {

        JLabel label = new JLabel(text);

        label.setFont(new Font("Segoe UI", Font.PLAIN, 13));
        label.setForeground(MUTED);

        return label;
    }

    public static JPanel header() {

        JPanel panel = new JPanel() {

            @Override
            protected void paintComponent(Graphics g) {

                Graphics2D g2 = (Graphics2D) g.create();

                g2.setRenderingHint(
                        RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON
                );

                GradientPaint gradient = new GradientPaint(
                        0, 0, NAVY,
                        getWidth(), getHeight(), NAVY_LIGHT
                );

                g2.setPaint(gradient);
                g2.fillRect(0, 0, getWidth(), getHeight());

                // Decorative accent
                g2.setColor(new Color(255, 255, 255, 18));
                g2.fillOval(getWidth() - 180, -90, 240, 240);
                g2.fillOval(getWidth() - 90, 40, 140, 140);

                g2.dispose();
            }
        };

        panel.setLayout(new BorderLayout());
        panel.setBorder(new EmptyBorder(24, 30, 24, 30));
        panel.setPreferredSize(new Dimension(0, 115));

        return panel;
    }
}
