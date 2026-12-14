package com.pos.dao;

import com.pos.db.Database;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/** Transaction-level data used by the dashboard drill-down windows. */
public final class DashboardDrilldownDao {
    public DashboardDrilldownDao() { AccountDao.ensureSchema(); }

    public record SaleBill(String id, String invoiceNo, long createdAt, String customer,
                           String phone, String address, String gstin, String cashier, BigDecimal subtotal,
                           BigDecimal discount, BigDecimal tax, BigDecimal roundOff, BigDecimal grandTotal,
                           BigDecimal paid, BigDecimal balance, String paymentModes, String status) {}
    public record SaleItem(String product, String unit, BigDecimal quantity, BigDecimal rate,
                           BigDecimal discount, BigDecimal taxPercent, BigDecimal lineTotal) {}
    public record PurchaseBill(String id, String grnNo, String poNo, String supplier,
                               String supplierPhone, String supplierInvoiceNo,
                               String supplierInvoiceDate, long receivedAt, String receivedBy,
                               BigDecimal total, String notes) {}
    public record PurchaseItem(String product, String unit, BigDecimal quantity, BigDecimal unitCost,
                               BigDecimal lineTotal) {}

    public List<SaleBill> salesBills(LocalDate from, LocalDate to) {
        long[] range = range(from, to);
        String sql = """
            SELECT b.id, b.bill_no, b.created_at,
                   COALESCE(NULLIF(l.name,''), NULLIF(b.customer_name,''), 'Walk-in Customer'),
                   COALESCE(NULLIF(l.phone,''), COALESCE(b.customer_phone,'')),
                   COALESCE(b.customer_address,''), COALESCE(b.customer_gstin,''), COALESCE(b.cashier,''),
                   COALESCE(b.subtotal,'0'), COALESCE(b.discount,'0'), COALESCE(b.tax_total,'0'),
                   COALESCE(b.round_off,'0'), COALESCE(b.grand_total,'0'),
                   (COALESCE((SELECT SUM(CAST(p.amount AS DECIMAL(18,2))) FROM payment p WHERE p.bill_id=b.id),0)
                    + COALESCE((SELECT SUM(CAST(a.amount AS DECIMAL(18,2))) FROM acct_receipt_allocation a
                                WHERE a.bill_id=b.id AND a.target_type='BILL'),0)),
                   COALESCE((SELECT GROUP_CONCAT(DISTINCT p.mode ORDER BY p.mode SEPARATOR ', ')
                             FROM payment p WHERE p.bill_id=b.id), ''), COALESCE(b.status,'COMPLETED')
            FROM bill b
            LEFT JOIN acct_bill_customer bc ON bc.bill_id=b.id
            LEFT JOIN ledger_master l ON l.id=bc.customer_id
            WHERE b.created_at >= ? AND b.created_at < ?
              AND UPPER(COALESCE(b.status,'COMPLETED')) NOT IN ('CANCELLED','CANCELED','VOID')
            ORDER BY b.created_at DESC, b.bill_no
            """;
        List<SaleBill> rows = new ArrayList<>();
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, range[0]); ps.setLong(2, range[1]);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BigDecimal total = decimal(rs.getString(13));
                    BigDecimal paid = decimal(rs.getString(14));
                    BigDecimal balance = total.subtract(paid).max(BigDecimal.ZERO);
                    String status = balance.signum() == 0 ? "PAID" : paid.signum() > 0 ? "PARTIAL" : "UNPAID";
                    rows.add(new SaleBill(rs.getString(1), rs.getString(2), rs.getLong(3),
                            rs.getString(4), rs.getString(5), rs.getString(6), rs.getString(7),
                            rs.getString(8), decimal(rs.getString(9)), decimal(rs.getString(10)),
                            decimal(rs.getString(11)), decimal(rs.getString(12)),
                            total, paid, balance, rs.getString(15), status));
                }
            }
        } catch (SQLException e) { throw new RuntimeException("Unable to load sales invoices", e); }
        return rows;
    }

    public List<SaleItem> saleItems(String billId) {
        String sql = "SELECT bi.product_name, COALESCE(p.unit,'PCS'), bi.qty, bi.rate, bi.discount, bi.tax_percent, bi.line_total " +
                "FROM bill_item bi LEFT JOIN product p ON p.id=bi.product_id WHERE bi.bill_id=? ORDER BY bi.seq";
        List<SaleItem> rows = new ArrayList<>();
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, billId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) rows.add(new SaleItem(rs.getString(1), rs.getString(2), decimal(rs.getString(3)),
                        decimal(rs.getString(4)), decimal(rs.getString(5)), decimal(rs.getString(6)),
                        decimal(rs.getString(7))));
            }
        } catch (SQLException e) { throw new RuntimeException("Unable to load invoice items", e); }
        return rows;
    }

    public List<PurchaseBill> purchaseBills(LocalDate from, LocalDate to) {
        long[] range = range(from, to);
        String sql = """
            SELECT g.id, g.grn_no, COALESCE(po.po_no,''), COALESCE(s.name,''),
                   COALESCE(s.phone,''), COALESCE(g.supplier_invoice_no,''),
                   COALESCE(g.supplier_invoice_date,''), g.received_at,
                   COALESCE(g.received_by,''), COALESCE(g.total,'0'), COALESCE(g.notes,'')
            FROM goods_receipt g
            JOIN supplier s ON s.id=g.supplier_id
            LEFT JOIN purchase_order po ON po.id=g.purchase_order_id
            WHERE g.received_at >= ? AND g.received_at < ?
            ORDER BY g.received_at DESC, g.grn_no
            """;
        List<PurchaseBill> rows = new ArrayList<>();
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, range[0]); ps.setLong(2, range[1]);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) rows.add(new PurchaseBill(rs.getString(1), rs.getString(2),
                        rs.getString(3), rs.getString(4), rs.getString(5), rs.getString(6),
                        rs.getString(7), rs.getLong(8), rs.getString(9), decimal(rs.getString(10)),
                        rs.getString(11)));
            }
        } catch (SQLException e) { throw new RuntimeException("Unable to load purchase receipts", e); }
        return rows;
    }

    public List<PurchaseItem> purchaseItems(String grnId) {
        String sql = "SELECT gi.product_name, COALESCE(p.unit,'PCS'), gi.received_qty, gi.unit_cost, gi.line_total " +
                "FROM goods_receipt_item gi LEFT JOIN product p ON p.id=gi.product_id " +
                "WHERE gi.goods_receipt_id=? ORDER BY gi.seq";
        List<PurchaseItem> rows = new ArrayList<>();
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, grnId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) rows.add(new PurchaseItem(rs.getString(1), rs.getString(2), decimal(rs.getString(3)),
                        decimal(rs.getString(4)), decimal(rs.getString(5))));
            }
        } catch (SQLException e) { throw new RuntimeException("Unable to load received items", e); }
        return rows;
    }

    private static long[] range(LocalDate from, LocalDate to) {
        return new long[]{from.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                to.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()};
    }
    private static BigDecimal decimal(String value) {
        try { return value == null || value.isBlank() ? BigDecimal.ZERO : new BigDecimal(value); }
        catch (NumberFormatException ex) { return BigDecimal.ZERO; }
    }
}
