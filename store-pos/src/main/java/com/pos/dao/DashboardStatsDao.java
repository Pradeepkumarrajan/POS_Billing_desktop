package com.pos.dao;

import com.pos.db.Database;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.time.DayOfWeek;
import java.util.ArrayList;
import java.util.List;

/** Reads live dashboard figures from the existing SmartPOS database. */
public class DashboardStatsDao {

    public record PeriodStats(BigDecimal sales, int billCount, BigDecimal paid) {}
    public record InventoryStats(int productCount, int lowStockCount, int outOfStockCount) {}
    public record LowStockRow(String productName, BigDecimal stock,
                              BigDecimal minimumStock, String unit) {}
    public record RecentInvoice(String invoiceNo, long createdAt, BigDecimal total) {}
    public record TopProduct(String productName, BigDecimal quantity, BigDecimal sales) {}

    public record Snapshot(PeriodStats today, PeriodStats week, PeriodStats month,
                           BigDecimal purchaseToday, InventoryStats inventory,
                           List<LowStockRow> lowStock,
                           List<RecentInvoice> recentInvoices,
                           List<TopProduct> topProducts) {
        public static Snapshot empty() {
            PeriodStats zero = new PeriodStats(BigDecimal.ZERO, 0, BigDecimal.ZERO);
            return new Snapshot(zero, zero, zero, BigDecimal.ZERO,
                    new InventoryStats(0, 0, 0), List.of(), List.of(), List.of());
        }
    }

    public Snapshot load(LocalDate today) {
        ZoneId zone = ZoneId.systemDefault();
        LocalDate weekStart = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        LocalDate monthStart = today.withDayOfMonth(1);

        long todayStart = today.atStartOfDay(zone).toInstant().toEpochMilli();
        long tomorrowStart = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        long weekStartMillis = weekStart.atStartOfDay(zone).toInstant().toEpochMilli();
        long monthStartMillis = monthStart.atStartOfDay(zone).toInstant().toEpochMilli();
        long now = System.currentTimeMillis();

        try (Connection c = Database.get()) {
            PeriodStats todayStats = period(c, todayStart, tomorrowStart);
            PeriodStats weekStats = period(c, weekStartMillis, tomorrowStart);
            PeriodStats monthStats = period(c, monthStartMillis, tomorrowStart);
            BigDecimal purchases = purchaseTotal(c, todayStart, tomorrowStart);
            InventoryStats inventory = inventoryStats(c);
            List<LowStockRow> lowStock = lowStock(c);
            List<RecentInvoice> recent = recentInvoices(c);
            List<TopProduct> top = topProducts(c, monthStartMillis, now);
            return new Snapshot(todayStats, weekStats, monthStats, purchases,
                    inventory, lowStock, recent, top);
        } catch (SQLException ex) {
            throw new RuntimeException("Could not read dashboard figures", ex);
        }
    }

    private PeriodStats period(Connection c, long from, long to) throws SQLException {
        String sql = """
                SELECT COUNT(*),
                       COALESCE(SUM(CAST(COALESCE(b.grand_total,'0') AS DECIMAL(18,2))),0),
                       COALESCE(SUM((SELECT COALESCE(SUM(CAST(p.amount AS DECIMAL(18,2))),0)
                                     FROM payment p WHERE p.bill_id=b.id)),0)
                FROM bill b
                WHERE b.created_at >= ? AND b.created_at < ?
                  AND UPPER(COALESCE(b.status,'COMPLETED')) NOT IN ('CANCELLED','CANCELED','VOID')
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, from);
            ps.setLong(2, to);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return new PeriodStats(decimal(rs.getString(2)),
                        rs.getInt(1), decimal(rs.getString(3)));
            }
        }
        return new PeriodStats(BigDecimal.ZERO, 0, BigDecimal.ZERO);
    }

    private BigDecimal purchaseTotal(Connection c, long from, long to) throws SQLException {
        String sql = "SELECT COALESCE(SUM(CAST(total AS DECIMAL(18,2))),0) " +
                "FROM goods_receipt WHERE received_at >= ? AND received_at < ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, from);
            ps.setLong(2, to);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? decimal(rs.getString(1)) : BigDecimal.ZERO;
            }
        }
    }

    private InventoryStats inventoryStats(Connection c) throws SQLException {
        String sql = """
                SELECT COUNT(*),
                       SUM(CASE WHEN CAST(COALESCE(stock,'0') AS DECIMAL(18,3)) <= 0 THEN 1 ELSE 0 END),
                       SUM(CASE WHEN CAST(COALESCE(min_stock,'0') AS DECIMAL(18,3)) > 0
                                 AND CAST(COALESCE(stock,'0') AS DECIMAL(18,3)) <= CAST(COALESCE(min_stock,'0') AS DECIMAL(18,3))
                                THEN 1 ELSE 0 END)
                FROM product WHERE active=1
                """;
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            if (rs.next()) return new InventoryStats(rs.getInt(1), rs.getInt(3), rs.getInt(2));
        }
        return new InventoryStats(0, 0, 0);
    }

    private List<LowStockRow> lowStock(Connection c) throws SQLException {
        List<LowStockRow> rows = new ArrayList<>();
        String sql = """
                SELECT name, COALESCE(stock,'0'), COALESCE(min_stock,'0'), COALESCE(unit,'PCS')
                FROM product
                WHERE active=1
                  AND CAST(COALESCE(min_stock,'0') AS DECIMAL(18,3)) > 0
                  AND CAST(COALESCE(stock,'0') AS DECIMAL(18,3)) <= CAST(COALESCE(min_stock,'0') AS DECIMAL(18,3))
                ORDER BY CAST(COALESCE(stock,'0') AS DECIMAL(18,3)), name
                LIMIT 20
                """;
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) rows.add(new LowStockRow(rs.getString(1), decimal(rs.getString(2)),
                    decimal(rs.getString(3)), rs.getString(4)));
        }
        return rows;
    }

    private List<RecentInvoice> recentInvoices(Connection c) throws SQLException {
        List<RecentInvoice> rows = new ArrayList<>();
        String sql = """
                SELECT bill_no, created_at, COALESCE(grand_total,'0')
                FROM bill
                WHERE UPPER(COALESCE(status,'COMPLETED')) NOT IN ('CANCELLED','CANCELED','VOID')
                ORDER BY created_at DESC LIMIT 8
                """;
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) rows.add(new RecentInvoice(rs.getString(1), rs.getLong(2), decimal(rs.getString(3))));
        }
        return rows;
    }

    private List<TopProduct> topProducts(Connection c, long from, long to) throws SQLException {
        List<TopProduct> rows = new ArrayList<>();
        String sql = """
                SELECT bi.product_name,
                       COALESCE(SUM(CAST(COALESCE(bi.qty,'0') AS DECIMAL(18,3))),0) AS sold_qty,
                       COALESCE(SUM(CAST(COALESCE(bi.line_total,'0') AS DECIMAL(18,2))),0) AS sales_total
                FROM bill_item bi
                JOIN bill b ON b.id=bi.bill_id
                WHERE b.created_at >= ? AND b.created_at < ?
                  AND UPPER(COALESCE(b.status,'COMPLETED')) NOT IN ('CANCELLED','CANCELED','VOID')
                GROUP BY bi.product_id, bi.product_name
                ORDER BY sold_qty DESC, sales_total DESC
                LIMIT 8
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, from);
            ps.setLong(2, to);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) rows.add(new TopProduct(rs.getString(1),
                        decimal(rs.getString(2)), decimal(rs.getString(3))));
            }
        }
        return rows;
    }

    private BigDecimal decimal(String value) {
        try {
            return value == null || value.isBlank() ? BigDecimal.ZERO : new BigDecimal(value);
        } catch (NumberFormatException ex) {
            return BigDecimal.ZERO;
        }
    }
}
