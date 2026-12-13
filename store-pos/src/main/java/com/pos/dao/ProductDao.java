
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

    private static final String COLS =
            "id,name,barcode,sale_price,tax_percent,stock,unit";
    
    
public record StockAlert(
        String productName,
        String barcode,
        BigDecimal stock,
        BigDecimal minStock,
        String unit
) {}


    private Product map(ResultSet rs) throws SQLException {

        return new Product(
                rs.getString("id"),
                rs.getString("name"),
                rs.getString("barcode"),
                new BigDecimal(rs.getString("sale_price")),
                new BigDecimal(rs.getString("tax_percent")),
                new BigDecimal(rs.getString("stock")),
                rs.getString("unit")
        );
    }

    public Optional<Product> findByBarcode(String barcode) {

        String sql = "SELECT " + COLS
                + " FROM product WHERE barcode = ? AND active = 1";

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, barcode);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? Optional.of(map(rs))
                        : Optional.empty();
            }

        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public Optional<Product> findById(String id) {

        String sql = "SELECT " + COLS
                + " FROM product WHERE id = ?";

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, id);

            try (ResultSet rs = ps.executeQuery()) {
                return rs.next()
                        ? Optional.of(map(rs))
                        : Optional.empty();
            }

        } catch (SQLException e) {
            throw new RuntimeException(e);
        }
    }

    public List<Product> search(String text) {

        String sql = "SELECT " + COLS
                + " FROM product "
                + "WHERE active = 1 "
                + "AND (name LIKE ? OR barcode LIKE ?) "
                + "ORDER BY name LIMIT 30";

        List<Product> list = new ArrayList<>();

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, "%" + text + "%");
            ps.setString(2, text + "%");

            try (ResultSet rs = ps.executeQuery()) {

                while (rs.next()) {
                    list.add(map(rs));
                }
            }

        } catch (SQLException e) {
            throw new RuntimeException(e);
        }

        return list;
    }

    public List<Product> all() {

        List<Product> list = new ArrayList<>();

        try (Connection c = Database.get();
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                     "SELECT " + COLS
                             + " FROM product "
                             + "WHERE active = 1 ORDER BY name"
             )) {

            while (rs.next()) {
                list.add(map(rs));
            }

        } catch (SQLException e) {
            throw new RuntimeException(e);
        }

        return list;
    }

    // Old method retained for existing modules
    public void insert(
            String name,
            String barcode,
            BigDecimal price,
            BigDecimal tax,
            BigDecimal stock
    ) throws SQLException {

        insert(name, barcode, price, tax, stock, "PCS");
    }

    // New method with unit
    public void insert(
            String name,
            String barcode,
            BigDecimal price,
            BigDecimal tax,
            BigDecimal stock,
            String unit
    ) throws SQLException {

        String sql = """
                INSERT INTO product
                (id,name,barcode,sale_price,tax_percent,stock,unit,updated_at)
                VALUES(?,?,?,?,?,?,?,?)
                """;

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, name);
            ps.setString(3,
                    barcode == null || barcode.isBlank()
                            ? null : barcode.trim());
            ps.setString(4, price.toPlainString());
            ps.setString(5, tax.toPlainString());
            ps.setString(6, stock.toPlainString());
            ps.setString(7,
                    unit == null || unit.isBlank() ? "PCS" : unit);
            ps.setLong(8, System.currentTimeMillis());

            ps.executeUpdate();
        }
    }
    
    // =====================================================
    // LOW STOCK PRODUCTS
    // =====================================================

    public List<StockAlert> lowStockProducts() {

        String sql = """
            SELECT name, barcode,
                   CAST(COALESCE(stock, '0') AS DECIMAL(18,3)) AS current_stock,
                   CAST(COALESCE(min_stock, '0') AS DECIMAL(18,3)) AS minimum_stock,
                   COALESCE(unit, 'PCS') AS unit
            FROM product
            WHERE active = 1
              AND CAST(COALESCE(min_stock, '0') AS DECIMAL(18,3)) > 0
              AND CAST(COALESCE(stock, '0') AS DECIMAL(18,3)) > 0
              AND CAST(COALESCE(stock, '0') AS DECIMAL(18,3))
                    <= CAST(COALESCE(min_stock, '0') AS DECIMAL(18,3))
            ORDER BY current_stock ASC, name
        """;

        return getStockAlerts(sql);
    }

    // =====================================================
    // OUT OF STOCK PRODUCTS
    // =====================================================

    public List<StockAlert> outOfStockProducts() {

        String sql = """
            SELECT name, barcode,
                   CAST(COALESCE(stock, '0') AS DECIMAL(18,3)) AS current_stock,
                   CAST(COALESCE(min_stock, '0') AS DECIMAL(18,3)) AS minimum_stock,
                   COALESCE(unit, 'PCS') AS unit
            FROM product
            WHERE active = 1
              AND CAST(COALESCE(stock, '0') AS DECIMAL(18,3)) <= 0
            ORDER BY name
        """;

        return getStockAlerts(sql);
    }

    // =====================================================
    // ALL STOCK ALERTS
    // =====================================================

    public List<StockAlert> allStockAlerts() {

        String sql = """
            SELECT name, barcode,
                   CAST(COALESCE(stock, '0') AS DECIMAL(18,3)) AS current_stock,
                   CAST(COALESCE(min_stock, '0') AS DECIMAL(18,3)) AS minimum_stock,
                   COALESCE(unit, 'PCS') AS unit
            FROM product
            WHERE active = 1
              AND (
                    CAST(COALESCE(stock, '0') AS DECIMAL(18,3)) <= 0
                    OR (
                        CAST(COALESCE(min_stock, '0') AS DECIMAL(18,3)) > 0
                        AND CAST(COALESCE(stock, '0') AS DECIMAL(18,3))
                            <= CAST(COALESCE(min_stock, '0') AS DECIMAL(18,3))
                    )
              )
            ORDER BY current_stock ASC, name
        """;

        return getStockAlerts(sql);
    }

    // =====================================================
    // COMMON STOCK ALERT QUERY
    // =====================================================

    private List<StockAlert> getStockAlerts(String sql) {

        List<StockAlert> list = new ArrayList<>();

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {

            while (rs.next()) {

                list.add(new StockAlert(
                        rs.getString("name"),
                        rs.getString("barcode"),
                        new BigDecimal(rs.getString("current_stock")),
                        new BigDecimal(rs.getString("minimum_stock")),
                        rs.getString("unit")
                ));
            }

        } catch (SQLException e) {
            throw new RuntimeException(
                    "Stock alert query failed", e
            );
        }

        return list;
    }

}
