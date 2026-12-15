package com.pos.dao;

import com.pos.db.Database;
import com.pos.model.BillItem;
import com.pos.model.Product;

import java.math.BigDecimal;
import java.sql.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Parked (held) bills. Only product id + qty + discount are stored; price is read fresh on resume. */
public class HeldBillDao {

    public record HeldSummary(String id, String label, long createdAt, int itemCount) {
        @Override public String toString() {
            String time = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                    .withZone(java.time.ZoneId.systemDefault()).format(java.time.Instant.ofEpochMilli(createdAt));
            return label + "   |   " + itemCount + " item(s)   |   held at " + time;
        }
    }

    public record HeldBill(String label, BigDecimal discount, List<BillItem> items, List<String> missing) {}

    public void hold(String label, List<BillItem> items, BigDecimal billDiscount) {
        String id = UUID.randomUUID().toString();
        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO held_bill(id,label,discount,created_at) VALUES(?,?,?,?)")) {
                    ps.setString(1, id);
                    ps.setString(2, label);
                    ps.setString(3, billDiscount.toPlainString());
                    ps.setLong(4, System.currentTimeMillis());
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO held_bill_item(id,held_id,product_id,qty,discount,is_box) VALUES(?,?,?,?,?,?)")) {
                    for (BillItem it : items) {
                        ps.setString(1, UUID.randomUUID().toString());
                        ps.setString(2, id);
                        ps.setString(3, it.getProduct().id());
                        ps.setString(4, it.getQty().toPlainString());
                        ps.setString(5, it.getDiscount().toPlainString());
                        ps.setBoolean(6, it.isBox());
                        ps.executeUpdate();
                    }
                }
                c.commit();
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not hold bill", e);
        }
    }

    public List<HeldSummary> list() {
        String sql = "SELECT h.id, h.label, h.created_at, COUNT(i.id) FROM held_bill h "
                   + "LEFT JOIN held_bill_item i ON i.held_id = h.id GROUP BY h.id ORDER BY h.created_at";
        List<HeldSummary> out = new ArrayList<>();
        try (Connection c = Database.get(); Statement s = c.createStatement(); ResultSet rs = s.executeQuery(sql)) {
            while (rs.next()) out.add(new HeldSummary(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getInt(4)));
        } catch (SQLException e) { throw new RuntimeException(e); }
        return out;
    }

    public int count() {
        try (Connection c = Database.get(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM held_bill")) {
            return rs.next() ? rs.getInt(1) : 0;
        } catch (SQLException e) { throw new RuntimeException(e); }
    }

    /** Loads the held bill and removes it from the held list. Products deleted since then are reported in 'missing'. */
    public Optional<HeldBill> resume(String heldId, ProductDao productDao) {
        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                String label; BigDecimal discount;
                try (PreparedStatement ps = c.prepareStatement("SELECT label, discount FROM held_bill WHERE id = ?")) {
                    ps.setString(1, heldId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) return Optional.empty();
                        label = rs.getString(1);
                        discount = new BigDecimal(rs.getString(2));
                    }
                }
                List<BillItem> items = new ArrayList<>();
                List<String> missing = new ArrayList<>();
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT product_id, qty, discount, is_box FROM held_bill_item WHERE held_id = ? ORDER BY seq")) {
                    ps.setString(1, heldId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            Optional<Product> p = productDao.findById(rs.getString(1));
                            if (p.isPresent() && p.get().id() != null) {
                                BillItem it = new BillItem(p.get(), new BigDecimal(rs.getString(2)), rs.getBoolean(4));
                                it.setDiscount(new BigDecimal(rs.getString(3)));
                                items.add(it);
                            } else missing.add(rs.getString(1));
                        }
                    }
                }
                deleteInternal(c, heldId);
                c.commit();
                return Optional.of(new HeldBill(label, discount, items, missing));
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not resume bill", e);
        }
    }

    public void delete(String heldId) {
        try (Connection c = Database.get()) {
            deleteInternal(c, heldId);
        } catch (SQLException e) { throw new RuntimeException(e); }
    }

    private void deleteInternal(Connection c, String heldId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM held_bill_item WHERE held_id = ?")) {
            ps.setString(1, heldId); ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM held_bill WHERE id = ?")) {
            ps.setString(1, heldId); ps.executeUpdate();
        }
    }
}
