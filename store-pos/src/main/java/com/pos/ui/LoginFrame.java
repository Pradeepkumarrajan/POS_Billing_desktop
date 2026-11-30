package com.pos.ui;

import com.pos.dao.UserDao;
import com.pos.dao.UserDao.AuthUser;
import com.pos.security.UserSession;

import javax.swing.*;
import javax.swing.border.EmptyBorder;
import java.awt.*;
import java.util.Optional;

public class LoginFrame extends JFrame {
    private final UserDao userDao = new UserDao();
    private final JTextField username = new JTextField("admin");
    private final JPasswordField password = new JPasswordField();
    private final JLabel message = new JLabel(" ");
    private JButton signInButton;
    private final Color navy = new Color(18, 29, 48);
    private final Color teal = new Color(16, 150, 145);

    public LoginFrame() {
        super("SmartPOS | Sign in");
        setDefaultCloseOperation(EXIT_ON_CLOSE);
        setSize(900, 570);
        setMinimumSize(new Dimension(760, 500));
        setLocationRelativeTo(null);
        setLayout(new GridLayout(1, 2));
        add(buildBrandPanel());
        add(buildFormPanel());
        getRootPane().setDefaultButton(signInButton);
    }

    private JPanel buildBrandPanel() {
        JPanel p = new JPanel();
        p.setBackground(navy); p.setLayout(new BoxLayout(p, BoxLayout.Y_AXIS));
        p.setBorder(new EmptyBorder(55, 48, 45, 42));
        JLabel logo = new JLabel("S"); logo.setOpaque(true); logo.setBackground(teal); logo.setForeground(Color.WHITE);
        logo.setFont(new Font("Segoe UI", Font.BOLD, 34)); logo.setHorizontalAlignment(SwingConstants.CENTER);
        logo.setPreferredSize(new Dimension(64,64)); logo.setMaximumSize(new Dimension(64,64));
        JLabel brand = new JLabel("SmartPOS"); brand.setForeground(Color.WHITE);
        brand.setFont(new Font("Segoe UI", Font.BOLD, 34)); brand.setBorder(new EmptyBorder(25,0,8,0));
        JLabel tagline = new JLabel("Retail, billing & business management"); tagline.setForeground(new Color(190,205,220));
        tagline.setFont(new Font("Segoe UI", Font.PLAIN, 15));
        JLabel footer = new JLabel("OFFLINE-FIRST  •  FAST  •  RELIABLE"); footer.setForeground(new Color(125,155,175));
        footer.setFont(new Font("Segoe UI", Font.BOLD, 11));
        p.add(logo); p.add(brand); p.add(tagline); p.add(Box.createVerticalGlue()); p.add(footer);
        return p;
    }

    private JPanel buildFormPanel() {
        JPanel p = new JPanel(new GridBagLayout()); p.setBackground(new Color(248,250,252));
        JPanel form = new JPanel(); form.setOpaque(false); form.setLayout(new BoxLayout(form, BoxLayout.Y_AXIS));
        form.setBorder(new EmptyBorder(25,35,25,35)); form.setPreferredSize(new Dimension(360,360));
        JLabel title = new JLabel("Welcome back"); title.setFont(new Font("Segoe UI",Font.BOLD,27)); title.setForeground(navy);
        JLabel sub = new JLabel("Sign in to continue to your workspace"); sub.setForeground(new Color(105,115,130));
        form.add(title); form.add(Box.createVerticalStrut(7)); form.add(sub); form.add(Box.createVerticalStrut(30));
        form.add(label("USERNAME")); styleField(username); form.add(username); form.add(Box.createVerticalStrut(18));
        form.add(label("PASSWORD")); styleField(password); form.add(password); form.add(Box.createVerticalStrut(12));
        message.setForeground(new Color(190,55,55)); form.add(message); form.add(Box.createVerticalStrut(8));
        JButton login = loginButton(); signInButton = login; login.setAlignmentX(Component.LEFT_ALIGNMENT); form.add(login);
        JLabel hint = new JLabel("First login: admin  /  Admin@123"); hint.setForeground(new Color(115,125,140));
        hint.setFont(new Font("Segoe UI",Font.PLAIN,11)); hint.setBorder(new EmptyBorder(18,0,0,0)); form.add(hint);
        p.add(form); return p;
    }

    private JButton loginButton() {
        JButton b = new JButton("Sign in  →"); b.setFont(new Font("Segoe UI",Font.BOLD,15));
        b.setForeground(Color.WHITE); b.setBackground(teal); b.setFocusPainted(false); b.setBorderPainted(false);
        b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR)); b.setPreferredSize(new Dimension(300,46));
        b.addActionListener(e -> login()); return b;
    }

    private JLabel label(String text) { JLabel l = new JLabel(text); l.setFont(new Font("Segoe UI",Font.BOLD,11)); l.setForeground(new Color(85,100,120)); l.setBorder(new EmptyBorder(0,0,7,0)); return l; }
    private void styleField(JTextField f) { f.setFont(new Font("Segoe UI",Font.PLAIN,15)); f.setMaximumSize(new Dimension(Integer.MAX_VALUE,44)); f.setPreferredSize(new Dimension(300,44)); }

    private void login() {
        char[] secret = password.getPassword();
        try {
            if (username.getText().isBlank() || secret.length == 0) { message.setText("Enter username and password."); return; }
            Optional<AuthUser> result = userDao.authenticate(username.getText(), secret);
            if (result.isEmpty()) { message.setText("Invalid username or password."); password.setText(""); password.requestFocusInWindow(); return; }
            AuthUser u = result.get();
            UserSession.start(new UserSession(u.id(),u.username(),u.fullName(),u.role()));
            new DashboardFrame().setVisible(true); dispose();
        } catch (RuntimeException ex) {
            message.setText("Unable to sign in. Check database and try again.");
        } finally { java.util.Arrays.fill(secret, '\0'); }
    }
}
