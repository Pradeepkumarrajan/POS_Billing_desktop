package com.pos.dao;

import com.pos.db.Database;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/** Stores the shop logo (one image) and where it should be printed. */
public class ShopLogoDao {

    public record Logo(BufferedImage image, boolean onInvoice, boolean onReceipt) {}

    private static volatile boolean ready;

    public ShopLogoDao() {
        ensureSchema();
    }

    private static void ensureSchema() {
        if (ready) return;
        synchronized (ShopLogoDao.class) {
            if (ready) return;
            try (Connection c = Database.get(); Statement s = c.createStatement()) {
                s.execute("CREATE TABLE IF NOT EXISTS shop_logo("
                        + "id INT NOT NULL PRIMARY KEY, image LONGBLOB NOT NULL, "
                        + "on_invoice TINYINT NOT NULL DEFAULT 1, on_receipt TINYINT NOT NULL DEFAULT 1, "
                        + "updated_at BIGINT NOT NULL)" + Database.TABLE_OPTS);
                ready = true;
            } catch (SQLException e) {
                throw new RuntimeException("Could not prepare the logo table", e);
            }
        }
    }

    /** The saved logo, or null when none has been set. */
    public Logo get() {
        String sql = "SELECT image, on_invoice, on_receipt FROM shop_logo WHERE id = 1";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            if (!rs.next()) return null;
            byte[] bytes = rs.getBytes(1);
            if (bytes == null || bytes.length == 0) return null;
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(bytes));
            if (img == null) return null;
            return new Logo(img, rs.getInt(2) == 1, rs.getInt(3) == 1);
        } catch (SQLException | IOException e) {
            throw new RuntimeException("Could not load the shop logo", e);
        }
    }

    public void save(BufferedImage image, boolean onInvoice, boolean onReceipt) {
        byte[] png;
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            ImageIO.write(prepare(image), "png", out);
            png = out.toByteArray();
        } catch (IOException e) {
            throw new RuntimeException("Could not read the logo image", e);
        }
        String sql = "INSERT INTO shop_logo(id,image,on_invoice,on_receipt,updated_at) VALUES(1,?,?,?,?) "
                + "ON DUPLICATE KEY UPDATE image=VALUES(image), on_invoice=VALUES(on_invoice), "
                + "on_receipt=VALUES(on_receipt), updated_at=VALUES(updated_at)";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBytes(1, png);
            ps.setInt(2, onInvoice ? 1 : 0);
            ps.setInt(3, onReceipt ? 1 : 0);
            ps.setLong(4, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Could not save the shop logo", e);
        }
    }

    /** Changes only the print options of the logo that is already saved. */
    public void saveOptions(boolean onInvoice, boolean onReceipt) {
        String sql = "UPDATE shop_logo SET on_invoice = ?, on_receipt = ?, updated_at = ? WHERE id = 1";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, onInvoice ? 1 : 0);
            ps.setInt(2, onReceipt ? 1 : 0);
            ps.setLong(3, System.currentTimeMillis());
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Could not save the logo options", e);
        }
    }

    public void clear() {
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement("DELETE FROM shop_logo WHERE id = 1")) {
            ps.executeUpdate();
        } catch (SQLException e) {
            throw new RuntimeException("Could not remove the shop logo", e);
        }
    }

    /** Keeps the database small: shrinks big pictures (max 600 x 300) and keeps transparency. */
    private static BufferedImage prepare(BufferedImage src) {
        int maxW = 600, maxH = 300;
        double s = Math.min(1.0, Math.min((double) maxW / src.getWidth(), (double) maxH / src.getHeight()));
        int w = Math.max(1, (int) Math.round(src.getWidth() * s));
        int h = Math.max(1, (int) Math.round(src.getHeight() * s));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        Image scaled = s < 1.0 ? src.getScaledInstance(w, h, Image.SCALE_AREA_AVERAGING) : src;
        g.drawImage(scaled, 0, 0, w, h, null);
        g.dispose();
        return out;
    }
}