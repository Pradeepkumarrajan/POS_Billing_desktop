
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
            "id,name,barcode,sale_price,tax_percent,stock,unit,pcs_per_box,box_price";
    
    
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
                rs.getString("unit"),
                new BigDecimal(rs.getString("pcs_per_box")),
                new BigDecimal(rs.getString("box_price"))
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

        insert(name, barcode, price, tax, stock, unit, BigDecimal.ZERO, BigDecimal.ZERO);
    }

    // With box details: price = Nos rate, stock = total Nos
    public String insert(
            String name,
            String barcode,
            BigDecimal price,
            BigDecimal tax,
            BigDecimal stock,
            String unit,
            BigDecimal pcsPerBox,
            BigDecimal boxPrice
    ) throws SQLException {

        String id = UUID.randomUUID().toString();
        String sql = """
                INSERT INTO product
                (id,name,barcode,sale_price,tax_percent,stock,unit,updated_at,pcs_per_box,box_price)
                VALUES(?,?,?,?,?,?,?,?,?,?)
                """;

        try (Connection c = Database.get();
             PreparedStatement ps = c.prepareStatement(sql)) {

            ps.setString(1, id);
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
            ps.setString(9, pcsPerBox.toPlainString());
            ps.setString(10, boxPrice.toPlainString());

            ps.executeUpdate();
        }
        return id;
    }
    
    /** Updates a product. newStock = null keeps the current stock (so running sales are not overwritten). */
    public void update(String id, String name, String barcode, BigDecimal price, BigDecimal tax,
                       BigDecimal newStock, String unit, BigDecimal pcsPerBox, BigDecimal boxPrice)
            throws SQLException {
        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                if (pcsPerBox.signum() == 0) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "SELECT COUNT(*) FROM held_bill_item WHERE product_id = ? AND is_box = 1")) {
                        ps.setString(1, id);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next() && rs.getInt(1) > 0)
                                throw new IllegalStateException(
                                        "This product is in a held bill as BOX. Finish or delete that bill first.");
                        }
                    }
                }
                long now = System.currentTimeMillis();
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE product SET name=?,barcode=?,sale_price=?,tax_percent=?,unit=?,"
                        + "pcs_per_box=?,box_price=?,updated_at=? WHERE id=?")) {
                    ps.setString(1, name);
                    ps.setString(2, barcode == null || barcode.isBlank() ? null : barcode.trim());
                    ps.setString(3, price.toPlainString());
                    ps.setString(4, tax.toPlainString());
                    ps.setString(5, unit);
                    ps.setString(6, pcsPerBox.toPlainString());
                    ps.setString(7, boxPrice.toPlainString());
                    ps.setLong(8, now);
                    ps.setString(9, id);
                    ps.executeUpdate();
                }
                if (newStock != null) {
                    BigDecimal old = BigDecimal.ZERO;
                    try (PreparedStatement ps = c.prepareStatement("SELECT stock FROM product WHERE id=? FOR UPDATE")) {
                        ps.setString(1, id);
                        try (ResultSet rs = ps.executeQuery()) {
                            if (rs.next()) old = new BigDecimal(rs.getString(1));
                        }
                    }
                    try (PreparedStatement ps = c.prepareStatement("UPDATE product SET stock=? WHERE id=?")) {
                        ps.setString(1, newStock.toPlainString());
                        ps.setString(2, id);
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO stock_movement(id,product_id,type,qty,ref_id,created_at) VALUES(?,?,?,?,?,?)")) {
                        ps.setString(1, UUID.randomUUID().toString());
                        ps.setString(2, id);
                        ps.setString(3, "ADJUSTMENT");
                        ps.setString(4, newStock.subtract(old).toPlainString());
                        ps.setString(5, id);
                        ps.setLong(6, now);
                        ps.executeUpdate();
                    }
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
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
