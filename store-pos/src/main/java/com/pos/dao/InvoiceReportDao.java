package com.pos.dao;

import com.pos.db.Database;

import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

public class InvoiceReportDao {

    public record InvoiceRow(String id, String invoiceNo, long createdAt, String cashier,
                             BigDecimal subtotal, BigDecimal discount, BigDecimal tax,
                             BigDecimal grandTotal, BigDecimal paid, BigDecimal balance,
                             String paymentModes, String status,
                             String customer, String customerPhone, int items) {}

    public record Summary(int count, BigDecimal sales, BigDecimal paid, BigDecimal balance) {}

    public InvoiceReportDao() {
        AccountDao.ensureSchema();   // customer link table must exist for the customer columns
    }

    private static BigDecimal decimal(String s) {
        try { return s == null || s.isBlank() ? BigDecimal.ZERO : new BigDecimal(s); }
        catch (NumberFormatException ex) { return BigDecimal.ZERO; }
    }

    public List<InvoiceRow> search(LocalDate from, LocalDate to, String billNo, String cashier, String paymentStatus) {
        long start = from.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long end = to.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1;
        String status = paymentStatus == null ? "ALL" : paymentStatus;
        String sql = """
            SELECT b.id, b.bill_no, b.created_at, COALESCE(b.cashier,''),
                   COALESCE(b.subtotal,'0'), COALESCE(b.discount,'0'), COALESCE(b.tax_total,'0'),
                   COALESCE(b.grand_total,'0'),
                   COALESCE((SELECT SUM(CAST(p.amount AS DECIMAL(18,2))) FROM payment p WHERE p.bill_id=b.id),0),
                   COALESCE((SELECT GROUP_CONCAT(DISTINCT p.mode) FROM payment p WHERE p.bill_id=b.id),''),
                   COALESCE((SELECT l.name FROM acct_bill_customer bc
                             JOIN ledger_master l ON l.id = bc.customer_id
                             WHERE bc.bill_id = b.id),''),
                   COALESCE((SELECT COALESCE(l.phone,'') FROM acct_bill_customer bc
                             JOIN ledger_master l ON l.id = bc.customer_id
                             WHERE bc.bill_id = b.id),''),
                   COALESCE((SELECT COUNT(*) FROM bill_item bi WHERE bi.bill_id = b.id),0)
            FROM bill b
            WHERE b.created_at BETWEEN ? AND ?
              AND (? = '' OR b.bill_no LIKE ?)
              AND (? = '' OR b.cashier LIKE ?)
            ORDER BY b.created_at DESC
            """;
        String no = billNo == null ? "" : billNo;
        String cash = cashier == null ? "" : cashier;
        List<InvoiceRow> rows = new ArrayList<>();
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, start); ps.setLong(2, end);
            ps.setString(3, no); ps.setString(4, "%" + no + "%");
            ps.setString(5, cash); ps.setString(6, "%" + cash + "%");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    BigDecimal total = decimal(rs.getString(8));
                    BigDecimal paid = decimal(rs.getString(9));
                    BigDecimal balance = total.subtract(paid).max(BigDecimal.ZERO);
                    String st = balance.compareTo(BigDecimal.ZERO) == 0 ? "PAID"
                            : paid.compareTo(BigDecimal.ZERO) > 0 ? "PARTIAL" : "UNPAID";
                    if (!status.equals("ALL") && !status.equals(st)) continue;
                    rows.add(new InvoiceRow(rs.getString(1), rs.getString(2), rs.getLong(3), rs.getString(4),
                            decimal(rs.getString(5)), decimal(rs.getString(6)), decimal(rs.getString(7)),
                            total, paid, balance, rs.getString(10), st,
                            rs.getString(11), rs.getString(12), rs.getInt(13)));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Invoice report query failed", e);
        }
        return rows;
    }
    
    
public InvoiceRow findByInvoiceNo(String invoiceNo) {

    if (invoiceNo == null || invoiceNo.isBlank()) {
        return null;
    }

    String sql = """
        SELECT b.id, b.bill_no, b.created_at, COALESCE(b.cashier,''),
               COALESCE(b.subtotal,'0'),
               COALESCE(b.discount,'0'),
               COALESCE(b.tax_total,'0'),
               COALESCE(b.grand_total,'0'),

               COALESCE((
                   SELECT SUM(CAST(p.amount AS DECIMAL(18,2)))
                   FROM payment p
                   WHERE p.bill_id = b.id
               ),0),

               COALESCE((
                   SELECT GROUP_CONCAT(DISTINCT p.mode)
                   FROM payment p
                   WHERE p.bill_id = b.id
               ),''),

               COALESCE((
                   SELECT l.name
                   FROM acct_bill_customer bc
                   JOIN ledger_master l ON l.id = bc.customer_id
                   WHERE bc.bill_id = b.id
               ),''),

               COALESCE((
                   SELECT COALESCE(l.phone,'')
                   FROM acct_bill_customer bc
                   JOIN ledger_master l ON l.id = bc.customer_id
                   WHERE bc.bill_id = b.id
               ),''),

               COALESCE((
                   SELECT COUNT(*)
                   FROM bill_item bi
                   WHERE bi.bill_id = b.id
               ),0)

        FROM bill b
        WHERE LOWER(TRIM(b.bill_no)) = LOWER(TRIM(?))
        LIMIT 1
        """;

    try (Connection c = Database.get();
         PreparedStatement ps = c.prepareStatement(sql)) {

        ps.setString(1, invoiceNo.trim());

        try (ResultSet rs = ps.executeQuery()) {

            if (!rs.next()) {
                return null;
            }

            BigDecimal total = decimal(rs.getString(8));
            BigDecimal paid = decimal(rs.getString(9));

            BigDecimal balance =
                    total.subtract(paid).max(BigDecimal.ZERO);

            String status =
                    balance.compareTo(BigDecimal.ZERO) == 0
                            ? "PAID"
                            : paid.compareTo(BigDecimal.ZERO) > 0
                                ? "PARTIAL"
                                : "UNPAID";

            return new InvoiceRow(
                    rs.getString(1),
                    rs.getString(2),
                    rs.getLong(3),
                    rs.getString(4),
                    decimal(rs.getString(5)),
                    decimal(rs.getString(6)),
                    decimal(rs.getString(7)),
                    total,
                    paid,
                    balance,
                    rs.getString(10),
                    status,
                    rs.getString(11),
                    rs.getString(12),
                    rs.getInt(13)
            );
        }

    } catch (SQLException e) {
        throw new RuntimeException(
                "Invoice lookup failed", e
        );
    }
}


    public Summary summarize(List<InvoiceRow> rows) {
        BigDecimal sales = BigDecimal.ZERO, paid = BigDecimal.ZERO, balance = BigDecimal.ZERO;
        for (InvoiceRow r : rows) {
            sales = sales.add(r.grandTotal());
            paid = paid.add(r.paid());
            balance = balance.add(r.balance());
        }
        return new Summary(rows.size(), sales, paid, balance);
    }
}