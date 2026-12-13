package com.pos.ui;

import com.pos.dao.UserDao;
import com.pos.dao.UserDao.AuthUser;
import com.pos.security.AmcService;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import javax.swing.text.JTextComponent;
import java.awt.*;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.util.Optional;

public class LoginFrame extends JFrame {

    static {
        // crisp, smooth text (must run before any Swing component is created)
        System.setProperty("awt.useSystemAAFontSettings", "on");
        System.setProperty("swing.aatext", "true");
    }

    // ---------- Billing Buddy brand theme ----------
    private static final Color NAVY  = new Color(15, 29, 49);
    private static final Color TEAL  = new Color(0, 150, 143);
    private static final Color BG    = new Color(244, 247, 251);
    private static final Color TEXT  = new Color(20, 32, 50);
    private static final Color MUTED = new Color(80, 96, 118);
    private static final Color LABEL = new Color(55, 70, 92);
    private static final Color LINE  = new Color(205, 214, 226);
    private static final Color RED   = new Color(195, 45, 45);
    private static final Color AMBER = new Color(190, 110, 10);

    private final UserDao userDao = new UserDao();

    private final HintField username = new HintField("admin", "Enter your username");
    private final HintPassword password = new HintPassword("Enter your password");
    private final JLabel message = new JLabel(" ");
    private final JLabel capsLbl = new JLabel(" ");
    private final AppButton signInButton = new AppButton("Sign in  →");
    private final JLabel amcLbl = new JLabel(" ");

    public LoginFrame() {
        super("Billing Buddy | Sign in");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(1020, 660);
        setMinimumSize(new Dimension(860, 600));
        setLocationRelativeTo(null);

        // Use the Billing Buddy mascot as the desktop window icon too.
        ImageIcon appIcon = createMascotIcon(128, 128);
        if (appIcon != null) {
            setIconImage(appIcon.getImage());
        }

        setLayout(new GridLayout(1, 2));
        add(buildBrandPanel());
        add(buildFormPanel());
        getRootPane().setDefaultButton(signInButton);

        // Developer-only AMC access: Ctrl+Shift+A (also the small "AMC" link on the form)
        getRootPane().registerKeyboardAction(e -> openAmc(),
                KeyStroke.getKeyStroke(KeyEvent.VK_A, java.awt.event.InputEvent.CTRL_DOWN_MASK
                        | java.awt.event.InputEvent.SHIFT_DOWN_MASK),
                JComponent.WHEN_IN_FOCUSED_WINDOW);
        refreshAmcStatus();

        SwingUtilities.invokeLater(() -> password.requestFocusInWindow());
    }

    // =====================================================================
    //  AMC (Annual Maintenance Contract) - developer password protected
    // =====================================================================

    private void openAmc() {
        AmcDialog.open(this);
        refreshAmcStatus();
    }

    /** Shows the AMC state under the form and blocks sign-in when the AMC is not valid. */
    private AmcService.Status refreshAmcStatus() {
        AmcService.Status st;
        try {
            st = AmcService.status();
        } catch (RuntimeException ex) {
            st = new AmcService.Status(AmcService.State.TAMPERED, null, 0, "AMC could not be verified.");
        }
        amcLbl.setText("<html>" + st.message().replace("&", "&amp;").replace("<", "&lt;") + "</html>");
        amcLbl.setForeground(st.loginAllowed()
                ? (st.state() == AmcService.State.EXPIRING_SOON ? AMBER : MUTED) : RED);
        signInButton.setEnabled(st.loginAllowed());
        username.setEnabled(st.loginAllowed());
        password.setEnabled(st.loginAllowed());
        return st;
    }

    // =====================================================================
    //  SMALL COMPONENTS
    // =====================================================================

    private static Font ui(int style, int size) {
        return new Font("Segoe UI", style, size);
    }

    private static JLabel lbl(String text, Font f, Color c) {
        JLabel l = new JLabel(text);
        l.setFont(f);
        l.setForeground(c);
        l.setAlignmentX(Component.LEFT_ALIGNMENT);
        return l;
    }

    private static void paintHint(Graphics g, JTextComponent c, String hint) {
        Graphics2D h = (Graphics2D) g.create();
        h.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_LCD_HRGB);
        h.setColor(new Color(125, 138, 156));
        h.setFont(ui(Font.PLAIN, 15));
        FontMetrics fm = h.getFontMetrics();
        h.drawString(hint, c.getInsets().left, (c.getHeight() + fm.getAscent() - fm.getDescent()) / 2);
        h.dispose();
    }

    private static class HintField extends JTextField {
        private final String hint;

        HintField(String text, String hint) {
            super(text);
            this.hint = hint;
            setOpaque(false);
            setBorder(null);
            setFont(ui(Font.PLAIN, 17));
            setForeground(TEXT);
            setCaretColor(TEAL);
        }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getDocument().getLength() == 0) paintHint(g, this, hint);
        }
    }

    private static class HintPassword extends JPasswordField {
        private final String hint;

        HintPassword(String hint) {
            this.hint = hint;
            setOpaque(false);
            setBorder(null);
            setFont(ui(Font.PLAIN, 17));
            setForeground(TEXT);
            setCaretColor(TEAL);
        }

        @Override protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            if (getDocument().getLength() == 0) paintHint(g, this, hint);
        }
    }

    /** Rounded box around a text field with a teal focus ring and optional trailing component. */
    private static class FieldBox extends JPanel {
        private boolean focused;

        FieldBox(JTextComponent field, JComponent trailing) {
            super(new BorderLayout(8, 0));
            setOpaque(false);
            setBorder(new EmptyBorder(0, 16, 0, 14));
            setAlignmentX(LEFT_ALIGNMENT);
            setPreferredSize(new Dimension(300, 52));
            add(field, BorderLayout.CENTER);
            if (trailing != null) add(trailing, BorderLayout.EAST);
            field.addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) { focused = true; repaint(); }
                @Override public void focusLost(FocusEvent e) { focused = false; repaint(); }
            });
        }

        @Override public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, 52);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(Color.WHITE);
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            g2.setStroke(new BasicStroke(focused ? 2f : 1.2f));
            g2.setColor(focused ? TEAL : LINE);
            g2.drawRoundRect(1, 1, getWidth() - 3, getHeight() - 3, 14, 14);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static class AppButton extends JButton {
        private boolean hover;

        AppButton(String text) {
            super(text);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setOpaque(false);
            setFont(ui(Font.BOLD, 17));
            setForeground(Color.WHITE);
            setBorder(new EmptyBorder(15, 20, 15, 20));
            setAlignmentX(LEFT_ALIGNMENT);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override public void mouseEntered(MouseEvent e) { hover = true; repaint(); }
                @Override public void mouseExited(MouseEvent e) { hover = false; repaint(); }
            });
        }

        @Override public Dimension getMaximumSize() {
            return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setPaint(hover
                    ? new GradientPaint(0, 0, new Color(0, 120, 114), getWidth(), 0, new Color(0, 100, 110))
                    : new GradientPaint(0, 0, new Color(0, 140, 134), getWidth(), 0, new Color(0, 115, 125)));
            g2.fillRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 14, 14);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    private static class RoundedPanel extends JPanel {
        private final int radius;

        RoundedPanel(int radius) {
            this.radius = radius;
            setOpaque(false);
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth() - 7, h = getHeight() - 9;
            g2.setColor(new Color(15, 29, 49, 8));
            g2.fillRoundRect(3, 6, w, h, radius, radius);
            g2.setColor(new Color(15, 29, 49, 10));
            g2.fillRoundRect(2, 4, w, h, radius, radius);
            g2.setColor(Color.WHITE);
            g2.fillRoundRect(0, 0, w, h, radius, radius);
            g2.setColor(new Color(215, 223, 234));
            g2.drawRoundRect(0, 0, w, h, radius, radius);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    // =====================================================================
    //  BRAND PANEL (left)
    // =====================================================================

    private static class BrandPanel extends JPanel {

        BrandPanel() {
            setOpaque(false);          // fixes the missing navy background
        }

        @Override protected void paintComponent(Graphics g) {
            Graphics2D g2 = (Graphics2D) g.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            int w = getWidth(), h = getHeight();
            g2.setPaint(new GradientPaint(0, 0, new Color(11, 22, 38), w, h, new Color(0, 96, 104)));
            g2.fillRect(0, 0, w, h);
            g2.setColor(new Color(255, 255, 255, 12));
            g2.fillOval(w - 220, -90, 330, 330);
            g2.setColor(new Color(255, 255, 255, 8));
            g2.fillOval(-120, h - 230, 330, 330);
            g2.dispose();
            super.paintComponent(g);
        }
    }

    /**
     * Loads /images/billing-buddy.png from src/main/resources and scales it smoothly.
     * Returns null when the resource is missing so the login screen can still open.
     */
    private ImageIcon createMascotIcon(int width, int height) {
        java.net.URL imageUrl = getClass().getResource("/images/billing-buddy.png");
        if (imageUrl == null) {
            return null;
        }

        ImageIcon original = new ImageIcon(imageUrl);
        Image scaled = original.getImage().getScaledInstance(width, height, Image.SCALE_SMOOTH);
        return new ImageIcon(scaled);
    }

    private JPanel buildBrandPanel() {
        BrandPanel p = new BrandPanel();
        p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(56, 52, 40, 46));

        // Billing Buddy rabbit mascot. Keep the image at the resource path noted below.
        ImageIcon mascotIcon = createMascotIcon(116, 116);
        JLabel logo;
        if (mascotIcon != null) {
            logo = new JLabel(mascotIcon);
        } else {
            // Friendly fallback if the image has not yet been copied into resources.
            logo = new JLabel("BB", SwingConstants.CENTER);
            logo.setOpaque(true);
            logo.setBackground(TEAL);
            logo.setForeground(Color.WHITE);
            logo.setFont(ui(Font.BOLD, 30));
            logo.setBorder(BorderFactory.createLineBorder(new Color(255, 255, 255, 70), 2));
        }
        logo.setPreferredSize(new Dimension(116, 116));
        logo.setMinimumSize(new Dimension(116, 116));
        logo.setMaximumSize(new Dimension(116, 116));
        logo.setAlignmentX(Component.LEFT_ALIGNMENT);

        p.add(logo);
        p.add(Box.createVerticalStrut(18));
        p.add(lbl("Billing Buddy", ui(Font.BOLD, 40), Color.WHITE));
        p.add(Box.createVerticalStrut(8));
        p.add(lbl("Retail, billing & business management", ui(Font.PLAIN, 17), new Color(225, 238, 248)));
        p.add(Box.createVerticalStrut(44));

        p.add(feature("Fast barcode billing", "Scan, hold, resume and print in seconds"));
        p.add(Box.createVerticalStrut(22));
        p.add(feature("Stock, purchases & ledgers", "Everything for your shop in one place"));
        p.add(Box.createVerticalStrut(22));
        p.add(feature("Reports that make sense", "Sales, GST, outstanding and more"));

        p.add(Box.createVerticalGlue());
        p.add(lbl("OFFLINE-FIRST  |  FAST  |  RELIABLE", ui(Font.BOLD, 12), new Color(170, 215, 225)));
        return p;
    }

    private JPanel feature(String title, String sub) {
        JComponent dot = new JComponent() {
            @Override protected void paintComponent(Graphics g) {
                Graphics2D g2 = (Graphics2D) g.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(new Color(0, 200, 185, 70));
                g2.fillOval(0, 0, 28, 28);
                g2.setColor(new Color(110, 235, 220));
                g2.fillOval(10, 10, 8, 8);
                g2.dispose();
            }
        };
        dot.setPreferredSize(new Dimension(28, 28));

        JPanel dotWrap = new JPanel(new BorderLayout());
        dotWrap.setOpaque(false);
        dotWrap.add(dot, BorderLayout.NORTH);

        JPanel texts = new JPanel();
        texts.setOpaque(false);
        texts.setLayout(new BoxLayout(texts, BoxLayout.Y_AXIS));
        texts.add(lbl(title, ui(Font.BOLD, 16), Color.WHITE));
        texts.add(Box.createVerticalStrut(3));
        texts.add(lbl(sub, ui(Font.PLAIN, 14), new Color(215, 230, 242)));

        JPanel row = new JPanel(new BorderLayout(14, 0)) {
            @Override public Dimension getMaximumSize() {
                return new Dimension(Integer.MAX_VALUE, getPreferredSize().height);
            }
        };
        row.setOpaque(false);
        row.setAlignmentX(Component.LEFT_ALIGNMENT);
        row.add(dotWrap, BorderLayout.WEST);
        row.add(texts, BorderLayout.CENTER);
        return row;
    }

    // =====================================================================
    //  FORM PANEL (right)
    // =====================================================================

    private JPanel buildFormPanel() {

        JPanel p = new JPanel(new GridBagLayout());
        p.setBackground(BG);

        RoundedPanel card = new RoundedPanel(22);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(new EmptyBorder(36, 38, 42, 38));
        card.setPreferredSize(new Dimension(430, 500));

        card.add(lbl("Welcome back", ui(Font.BOLD, 32), NAVY));
        card.add(Box.createVerticalStrut(8));
        card.add(lbl("Sign in to continue to your workspace", ui(Font.PLAIN, 15), MUTED));
        card.add(Box.createVerticalStrut(30));

        // username
        card.add(lbl("USERNAME", ui(Font.BOLD, 12), LABEL));
        card.add(Box.createVerticalStrut(8));
        card.add(new FieldBox(username, null));
        card.add(Box.createVerticalStrut(20));

        // password + show/hide
        card.add(lbl("PASSWORD", ui(Font.BOLD, 12), LABEL));
        card.add(Box.createVerticalStrut(8));

        final char defaultEcho = password.getEchoChar();
        JLabel toggle = new JLabel("Show");
        toggle.setFont(ui(Font.BOLD, 13));
        toggle.setForeground(new Color(0, 120, 114));
        toggle.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        toggle.addMouseListener(new MouseAdapter() {
            private boolean shown;
            @Override public void mouseClicked(MouseEvent e) {
                shown = !shown;
                password.setEchoChar(shown ? (char) 0 : defaultEcho);
                toggle.setText(shown ? "Hide" : "Show");
                password.requestFocusInWindow();
            }
        });
        card.add(new FieldBox(password, toggle));
        card.add(Box.createVerticalStrut(10));

        // caps lock + message
        capsLbl.setFont(ui(Font.BOLD, 13));
        capsLbl.setForeground(AMBER);
        capsLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(capsLbl);
        card.add(Box.createVerticalStrut(4));

        message.setFont(ui(Font.BOLD, 14));
        message.setForeground(RED);
        message.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(message);
        card.add(Box.createVerticalStrut(8));

        signInButton.addActionListener(e -> login());
        card.add(signInButton);

        card.add(Box.createVerticalStrut(20));
        card.add(lbl("First login: admin  /  Admin@123", ui(Font.PLAIN, 12), MUTED));
        card.add(Box.createVerticalStrut(14));
        amcLbl.setFont(ui(Font.PLAIN, 12));
        amcLbl.setAlignmentX(Component.LEFT_ALIGNMENT);
        card.add(amcLbl);
        card.add(Box.createVerticalStrut(4));
        JLabel amcLink = lbl("AMC (service access)", ui(Font.PLAIN, 11), MUTED);
        amcLink.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
        amcLink.addMouseListener(new MouseAdapter() {
            @Override public void mouseClicked(MouseEvent e) { openAmc(); }
        });
        card.add(amcLink);

        // caps lock detection
        password.addKeyListener(new KeyAdapter() {
            @Override public void keyPressed(KeyEvent e) { checkCaps(); }
            @Override public void keyReleased(KeyEvent e) { checkCaps(); }
        });
        password.addFocusListener(new FocusAdapter() {
            @Override public void focusGained(FocusEvent e) { checkCaps(); }
            @Override public void focusLost(FocusEvent e) { capsLbl.setText(" "); }
        });

        // Enter in username jumps to password
        username.addActionListener(e -> password.requestFocusInWindow());

        p.add(card);
        return p;
    }

    private void checkCaps() {
        boolean on;
        try {
            on = Toolkit.getDefaultToolkit().getLockingKeyState(KeyEvent.VK_CAPS_LOCK);
        } catch (Exception ex) {
            on = false;
        }
        capsLbl.setText(on ? "Caps Lock is ON" : " ");
    }

    // =====================================================================
    //  LOGIN (logic unchanged)
    // =====================================================================

    private void login() {
        AmcService.Status amc = refreshAmcStatus();
        if (!amc.loginAllowed()) {
            message.setText("Sign-in is locked. " + amc.message());
            return;
        }
        char[] secret = password.getPassword();
        try {
            if (username.getText().isBlank() || secret.length == 0) {
                message.setText("Enter username and password.");
                return;
            }
            Optional<AuthUser> result = userDao.authenticate(username.getText(), secret);
            if (result.isEmpty()) {
                message.setText("Invalid username or password.");
                password.setText("");
                password.requestFocusInWindow();
                return;
            }
            AuthUser u = result.get();
            UserSession.start(new UserSession(u.id(), u.username(), u.fullName(), u.role()));
            if (amc.state() == AmcService.State.EXPIRING_SOON) {
                JOptionPane.showMessageDialog(this, amc.message(), "AMC reminder", JOptionPane.WARNING_MESSAGE);
            }
            new DashboardFrame().setVisible(true);
            dispose();
        } catch (RuntimeException ex) {
            message.setText("Unable to sign in. Check the MySQL connection and try again.");
        } finally {
            java.util.Arrays.fill(secret, '\0');
        }
    }
}