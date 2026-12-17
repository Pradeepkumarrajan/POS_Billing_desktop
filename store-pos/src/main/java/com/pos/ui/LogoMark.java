package com.pos.ui;

import javax.imageio.ImageIO;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.InputStream;

/** The Prixo "P" logo tile used in every screen header. */
public final class LogoMark {
    private static BufferedImage source;

    private LogoMark() {}

    private static synchronized BufferedImage source() {
        if (source == null) {
            try (InputStream in = LogoMark.class.getResourceAsStream("/images/prixo-logo.png")) {
                if (in != null) source = ImageIO.read(in);
            } catch (Exception ignored) { }
        }
        return source;
    }

    /** A square label showing the logo, scaled smoothly. Falls back to a teal "P" if the image is missing. */
    public static JLabel create(int size) {
        JLabel label = new JLabel();
        label.setPreferredSize(new Dimension(size, size));
        label.setMinimumSize(new Dimension(size, size));
        BufferedImage src = source();
        if (src == null) {
            label.setText("P");
            label.setHorizontalAlignment(SwingConstants.CENTER);
            label.setForeground(Color.WHITE);
            label.setOpaque(true);
            label.setBackground(UITheme.TEAL);
            return label;
        }
        int scale = size * 2;      // draw at 2x for crisp edges on HiDPI screens
        BufferedImage img = src;
        while (img.getWidth() / 2 >= scale) img = resize(img, img.getWidth() / 2);
        img = resize(img, scale);
        label.setIcon(new ImageIcon(img.getScaledInstance(size, size, Image.SCALE_SMOOTH)));
        return label;
    }

    private static BufferedImage resize(BufferedImage in, int w) {
        BufferedImage out = new BufferedImage(w, w, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(in, 0, 0, w, w, null);
        g.dispose();
        return out;
    }
}
