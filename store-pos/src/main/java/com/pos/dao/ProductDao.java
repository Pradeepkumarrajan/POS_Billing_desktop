package com.pos.dao;

import com.pos.db.Database;
import com.pos.model.Product;

import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public class ProductDao {
    private static final String COLS = "id,name,barcode,sale_price,tax_percent,stock";

    private Product map(ResultSet rs) throws SQLException {
        return new Product(rs.getString(1), rs.getString(2), rs.getString(3),
                new BigDecimal(rs.getString(4)), new BigDecimal(rs.getString(5)), new BigDecimal(rs.getString(6)));
    }

    public Optional<Product> findByBarcode(String barcode) {
        String sql = "SELECT " + COLS + " FROM product WHERE barcode = ? AND active = 1";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, barcode);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) { throw new RuntimeException(e); }
    }

    public Optional<Product> findById(String id) {
        String sql = "SELECT " + COLS + " FROM product WHERE id = ?";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(map(rs)) : Optional.empty();
            }
        } catch (SQLException e) { throw new RuntimeException(e); }
    }

    public List<Product> search(String text) {
        String sql = "SELECT " + COLS + " FROM product WHERE active = 1 AND (name LIKE ? OR barcode LIKE ?) ORDER BY name LIMIT 30";
        List<Product> list = new ArrayList<>();
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, "%" + text + "%");
            ps.setString(2, text + "%");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) list.add(map(rs));
            }
        } catch (SQLException e) { throw new RuntimeException(e); }
        return list;
    }

    public List<Product> all() {
        List<Product> list = new ArrayList<>();
        try (Connection c = Database.get(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT " + COLS + " FROM product WHERE active = 1 ORDER BY name")) {
            while (rs.next()) list.add(map(rs));
        } catch (SQLException e) { throw new RuntimeException(e); }
        return list;
    }

    /** @throws SQLException if the barcode already exists */
    public void insert(String name, String barcode, BigDecimal price, BigDecimal tax, BigDecimal stock) throws SQLException {
        String sql = "INSERT INTO product(id,name,barcode,sale_price,tax_percent,stock,updated_at) VALUES(?,?,?,?,?,?,?)";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, name);
            ps.setString(3, barcode.isBlank() ? null : barcode);
            ps.setString(4, price.toPlainString());
            ps.setString(5, tax.toPlainString());
            ps.setString(6, stock.toPlainString());
            ps.setLong(7, System.currentTimeMillis());
            ps.executeUpdate();
        }
    }
}
