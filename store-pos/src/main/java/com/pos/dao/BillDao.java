package com.pos.dao;

import com.pos.db.Database;
import com.pos.model.BillItem;
import com.pos.service.BillCalculator;
import com.pos.service.BillCalculator.Totals;

import java.math.BigDecimal;
import java.sql.*;
import java.util.List;
import java.util.UUID;

public class BillDao {

    public record SavedBill(String id, String billNo, long createdAt) {}

    /** Normal (fully paid) bill. Same behaviour as before. */
    public SavedBill save(List<BillItem> items, Totals t, String paymentMode, String cashier, boolean taxInclusive) {
        return save(items, t, paymentMode, cashier, taxInclusive, null, t.grandTotal());
    }

    /**
     * Saves bill + items + payment + stock movement + stock update in ONE transaction (power-cut safe).
     * For a credit sale pass the customer id and the amount paid now (0 or partial); the rest stays as the customer's due.
     */
    public SavedBill save(List<BillItem> items, Totals t, String paymentMode, String cashier, boolean taxInclusive,
                          String customerId, BigDecimal amountPaid) {

        BigDecimal paidNow = amountPaid == null ? t.grandTotal() : amountPaid;
        if (paidNow.signum() < 0 || paidNow.compareTo(t.grandTotal()) > 0) {
            throw new IllegalArgumentException("Paid amount must be between 0 and the bill total.");
        }
        boolean hasCustomer = customerId != null && !customerId.isBlank();
        if (paidNow.compareTo(t.grandTotal()) < 0 && !hasCustomer) {
            throw new IllegalArgumentException("Select a customer for a credit sale.");
        }
        if (hasCustomer) AccountDao.ensureSchema();

        String billId = UUID.randomUUID().toString();
        long now = System.currentTimeMillis();
        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                int next = 1;
                try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM bill")) {
                    if (rs.next()) next = rs.getInt(1) + 1;
                }
                String billNo = String.format("BR1-C1-%06d", next);

                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO bill(id,bill_no,cashier,subtotal,discount,tax_total,round_off,grand_total,created_at) VALUES(?,?,?,?,?,?,?,?,?)")) {
                    ps.setString(1, billId); ps.setString(2, billNo); ps.setString(3, cashier);
                    ps.setString(4, t.subtotal().toPlainString()); ps.setString(5, t.discount().toPlainString());
                    ps.setString(6, t.tax().toPlainString()); ps.setString(7, t.roundOff().toPlainString());
                    ps.setString(8, t.grandTotal().toPlainString()); ps.setLong(9, now);
                    ps.executeUpdate();
                }

                try (PreparedStatement psItem = c.prepareStatement(
                        "INSERT INTO bill_item(id,bill_id,product_id,product_name,qty,rate,discount,tax_percent,line_total,pack_size) VALUES(?,?,?,?,?,?,?,?,?,?)");
                     PreparedStatement psMove = c.prepareStatement(
                        "INSERT INTO stock_movement(id,product_id,type,qty,ref_id,created_at) VALUES(?,?,?,?,?,?)");
                     PreparedStatement psStock = c.prepareStatement(
                        "SELECT stock FROM product WHERE id = ?");
                     PreparedStatement psUpd = c.prepareStatement(
                        "UPDATE product SET stock = ?, updated_at = ? WHERE id = ?")) {

                    for (BillItem it : items) {
                        psItem.setString(1, UUID.randomUUID().toString());
                        psItem.setString(2, billId);
                        psItem.setString(3, it.getProduct().id());
                        psItem.setString(4, it.getName());
                        psItem.setString(5, it.getQty().toPlainString());
                        psItem.setString(6, it.getRate().toPlainString());
                        psItem.setString(7, it.getDiscount().toPlainString());
                        psItem.setString(8, it.getTaxPercent().toPlainString());
                        psItem.setString(9, BillCalculator.lineTotal(it, taxInclusive).toPlainString());
                        psItem.setString(10, it.getPackSize().toPlainString());
                        psItem.executeUpdate();

                        psMove.setString(1, UUID.randomUUID().toString());
                        psMove.setString(2, it.getProduct().id());
                        psMove.setString(3, "SALE");
                        psMove.setString(4, it.getStockQty().negate().toPlainString());
                        psMove.setString(5, billId);
                        psMove.setLong(6, now);
                        psMove.executeUpdate();

                        psStock.setString(1, it.getProduct().id());
                        BigDecimal current = BigDecimal.ZERO;
                        try (ResultSet rs = psStock.executeQuery()) {
                            if (rs.next()) current = new BigDecimal(rs.getString(1));
                        }
                        psUpd.setString(1, current.subtract(it.getStockQty()).toPlainString());
                        psUpd.setLong(2, now);
                        psUpd.setString(3, it.getProduct().id());
                        psUpd.executeUpdate();
                    }
                }

                if (paidNow.signum() > 0) {
                    try (PreparedStatement ps = c.prepareStatement("INSERT INTO payment(id,bill_id,mode,amount) VALUES(?,?,?,?)")) {
                        ps.setString(1, UUID.randomUUID().toString());
                        ps.setString(2, billId);
                        ps.setString(3, paymentMode);
                        ps.setString(4, paidNow.toPlainString());
                        ps.executeUpdate();
                    }
                }

                if (hasCustomer) {
                    try (PreparedStatement ps = c.prepareStatement("INSERT INTO acct_bill_customer(bill_id,customer_id) VALUES(?,?)")) {
                        ps.setString(1, billId);
                        ps.setString(2, customerId);
                        ps.executeUpdate();
                    }
                }

                c.commit();
                return new SavedBill(billId, billNo, now);
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not save bill", e);
        }
    }
}