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

/** Read-only reporting queries for the Prixo Billing MySQL schema. */
public class ReportsDao {

    public enum ReportType {
        DAILY_SALES("Daily Sales"),
        ITEM_SALES("Item-wise Sales"),
        PAYMENT_MODES("Payment Modes"),
        GST_SUMMARY("GST Summary"),
        PURCHASES("Purchase / GRN"),
        STOCK_MOVEMENT("Stock Movement"),
        DC_SUMMARY("Delivery Challans"),
        GROUP_BRAND_SALES("Group / Brand Sales"),
        GROUP_BRAND_STOCK("Group / Brand Stock");

        private final String title;
        ReportType(String title) { this.title = title; }
        public String title() { return title; }
    }

    public record ReportData(String[] columns, List<Object[]> rows,
                             int count, BigDecimal amount, BigDecimal secondary) {}

    private record Range(long start, long end) {}

    private String groupId, brandId;   // null = all

    /** Filter used by the two Group / Brand reports only. */
    public void setFilter(String groupId, String brandId) {
        this.groupId = groupId;
        this.brandId = brandId;
    }

    private Range range(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from))
            throw new IllegalArgumentException("Invalid report date range.");
        long start = from.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long end = to.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1;
        return new Range(start, end);
    }

    public ReportData load(ReportType type, LocalDate from, LocalDate to) {
        Range r = range(from, to);
        return switch (type) {
            case DAILY_SALES -> dailySales(r);
            case ITEM_SALES -> itemSales(r);
            case PAYMENT_MODES -> paymentModes(r);
            case GST_SUMMARY -> gstSummary(r);
            case PURCHASES -> purchases(r);
            case STOCK_MOVEMENT -> stockMovement(r);
            case DC_SUMMARY -> dcSummary(r);
            case GROUP_BRAND_SALES -> groupBrandSales(r);
            case GROUP_BRAND_STOCK -> groupBrandStock();
        };
    }

    private ReportData dailySales(Range r) {
        String sql = """
            SELECT DATE(FROM_UNIXTIME(b.created_at / 1000)) AS sales_date,
                   COUNT(*) AS bills,
                   SUM(CAST(COALESCE(b.subtotal,'0') AS DECIMAL(18,2))),
                   SUM(CAST(COALESCE(b.discount,'0') AS DECIMAL(18,2))),
                   SUM(CAST(COALESCE(b.tax_total,'0') AS DECIMAL(18,2))),
                   SUM(CAST(COALESCE(b.grand_total,'0') AS DECIMAL(18,2))),
                   SUM(COALESCE((SELECT SUM(CAST(p.amount AS DECIMAL(18,2)))
                                 FROM payment p WHERE p.bill_id=b.id),0))
            FROM bill b
            WHERE b.created_at BETWEEN ? AND ?
            GROUP BY sales_date ORDER BY sales_date DESC
            """;
        return query(sql, r, new String[]{"Date", "Bills", "Subtotal", "Discount", "GST", "Net Sales", "Collected"}, 5, 6);
    }

    private ReportData itemSales(Range r) {
        String sql = """
            SELECT bi.product_name,
                   SUM(CAST(COALESCE(bi.qty,'0') AS DECIMAL(18,3))),
                   SUM(CAST(COALESCE(bi.line_total,'0') AS DECIMAL(18,2))),
                   COUNT(DISTINCT b.id)
            FROM bill_item bi JOIN bill b ON b.id=bi.bill_id
            WHERE b.created_at BETWEEN ? AND ?
            GROUP BY bi.product_id, bi.product_name
            ORDER BY SUM(CAST(COALESCE(bi.line_total,'0') AS DECIMAL(18,2))) DESC
            """;
        return query(sql, r, new String[]{"Product", "Qty Sold", "Sales Value", "Bills"}, 2, 1);
    }

    private ReportData paymentModes(Range r) {
        String sql = """
            SELECT COALESCE(p.mode,'UNKNOWN'), COUNT(*),
                   COUNT(DISTINCT p.bill_id), SUM(CAST(COALESCE(p.amount,'0') AS DECIMAL(18,2)))
            FROM payment p JOIN bill b ON b.id=p.bill_id
            WHERE b.created_at BETWEEN ? AND ?
            GROUP BY p.mode ORDER BY SUM(CAST(COALESCE(p.amount,'0') AS DECIMAL(18,2))) DESC
            """;
        return query(sql, r, new String[]{"Payment Mode", "Entries", "Bills", "Collected"}, 3, 2);
    }

    private ReportData gstSummary(Range r) {
        String sql = """
            SELECT DATE(FROM_UNIXTIME(created_at / 1000)), COUNT(*),
                   SUM(CAST(COALESCE(subtotal,'0') AS DECIMAL(18,2))),
                   SUM(CAST(COALESCE(tax_total,'0') AS DECIMAL(18,2))),
                   SUM(CAST(COALESCE(grand_total,'0') AS DECIMAL(18,2)))
            FROM bill WHERE created_at BETWEEN ? AND ?
            GROUP BY DATE(FROM_UNIXTIME(created_at / 1000))
            ORDER BY DATE(FROM_UNIXTIME(created_at / 1000)) DESC
            """;
        return query(sql, r, new String[]{"Date", "Bills", "Taxable Subtotal", "GST Collected", "Invoice Total"}, 3, 4);
    }

    private ReportData purchases(Range r) {
        String sql = """
            SELECT gr.grn_no, COALESCE(s.name,''), gr.supplier_invoice_no,
                   gr.supplier_invoice_date, gr.received_by,
                   CAST(COALESCE(gr.total,'0') AS DECIMAL(18,2)), gr.received_at
            FROM goods_receipt gr
            LEFT JOIN supplier s ON s.id=gr.supplier_id
            WHERE gr.received_at BETWEEN ? AND ?
            ORDER BY gr.received_at DESC
            """;
        return query(sql, r, new String[]{"GRN No", "Supplier", "Supplier Invoice", "Invoice Date", "Received By", "GRN Value", "Received At"}, 5, -1);
    }

    private ReportData stockMovement(Range r) {
        String sql = """
            SELECT COALESCE(pr.name, sm.product_id), sm.type,
                   COUNT(*), SUM(CAST(COALESCE(sm.qty,'0') AS DECIMAL(18,3))),
                   MAX(sm.created_at)
            FROM stock_movement sm
            LEFT JOIN product pr ON pr.id=sm.product_id
            WHERE sm.created_at BETWEEN ? AND ?
            GROUP BY sm.product_id, sm.type
            ORDER BY MAX(sm.created_at) DESC
            """;
        return query(sql, r, new String[]{"Product", "Movement", "Entries", "Net Qty", "Last Movement"}, 3, 3);
    }

    private ReportData dcSummary(Range r) {
        String sql = """
            SELECT status, COUNT(*),
                   SUM(CAST(COALESCE(grand_total,'0') AS DECIMAL(18,2))),
                   SUM(CASE WHEN UPPER(status)='INVOICED' THEN 1 ELSE 0 END)
            FROM delivery_challan
            WHERE created_at BETWEEN ? AND ?
            GROUP BY status ORDER BY status
            """;
        return query(sql, r, new String[]{"DC Status", "Challans", "DC Value", "Converted to Invoice"}, 2, 3);
    }

    private ReportData groupBrandSales(Range r) {
        String sql = """
            SELECT COALESCE(g.name,'No Group'), COALESCE(br.name,'No Brand'), p.name,
                   SUM(CAST(COALESCE(bi.qty,'0') AS DECIMAL(18,3)) * CAST(COALESCE(bi.pack_size,'1') AS DECIMAL(18,3))),
                   SUM(CAST(COALESCE(bi.line_total,'0') AS DECIMAL(18,2))),
                   COUNT(DISTINCT b.id)
            FROM bill_item bi
            JOIN bill b ON b.id=bi.bill_id
            LEFT JOIN product p ON p.id=bi.product_id
            LEFT JOIN item_group g ON g.id=p.group_id
            LEFT JOIN brand br ON br.id=p.brand_id
            WHERE b.created_at BETWEEN ? AND ?
              AND (? IS NULL OR p.group_id=?) AND (? IS NULL OR p.brand_id=?)
            GROUP BY p.id, p.name, g.name, br.name
            ORDER BY 1, 2, 5 DESC
            """;
        return query(sql, new Object[]{r.start(), r.end(), groupId, groupId, brandId, brandId},
                new String[]{"Group", "Brand", "Product", "Qty Sold (Nos)", "Sales Value", "Bills"}, 4, 3);
    }

    private ReportData groupBrandStock() {
        String sql = """
            SELECT COALESCE(g.name,'No Group'), COALESCE(br.name,'No Brand'), p.name,
                   CAST(COALESCE(p.stock,'0') AS DECIMAL(18,3)),
                   CAST(CAST(COALESCE(p.stock,'0') AS DECIMAL(18,3))
                        * CAST(COALESCE(p.sale_price,'0') AS DECIMAL(18,2)) AS DECIMAL(18,2))
            FROM product p
            LEFT JOIN item_group g ON g.id=p.group_id
            LEFT JOIN brand br ON br.id=p.brand_id
            WHERE p.active=1
              AND (? IS NULL OR p.group_id=?) AND (? IS NULL OR p.brand_id=?)
            ORDER BY 1, 2, 3
            """;
        return query(sql, new Object[]{groupId, groupId, brandId, brandId},
                new String[]{"Group", "Brand", "Product", "Stock (Nos)", "Stock Value (Sale Price)"}, 4, 3);
    }

    private ReportData query(String sql, Range range, String[] columns,
                             int amountColumn, int secondaryColumn) {
        return query(sql, new Object[]{range.start(), range.end()}, columns, amountColumn, secondaryColumn);
    }

    private ReportData query(String sql, Object[] params, String[] columns,
                             int amountColumn, int secondaryColumn) {
        List<Object[]> rows = new ArrayList<>();
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal secondary = BigDecimal.ZERO;
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) ps.setObject(i + 1, params[i]);
            try (ResultSet rs = ps.executeQuery()) {
                int countColumns = columns.length;
                while (rs.next()) {
                    Object[] row = new Object[countColumns];
                    for (int i = 0; i < countColumns; i++) row[i] = rs.getObject(i + 1);
                    rows.add(row);
                    if (amountColumn >= 0) amount = amount.add(decimal(row[amountColumn]));
                    if (secondaryColumn >= 0) secondary = secondary.add(decimal(row[secondaryColumn]));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Unable to generate " + "report" + ". " + e.getMessage(), e);
        }
        return new ReportData(columns, rows, rows.size(), amount, secondary);
    }

    private BigDecimal decimal(Object value) {
        if (value == null) return BigDecimal.ZERO;
        try { return new BigDecimal(value.toString()); }
        catch (NumberFormatException ex) { return BigDecimal.ZERO; }
    }
}
