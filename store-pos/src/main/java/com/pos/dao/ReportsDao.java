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
        BILL_WISE("Bill-wise Sales"),
        ITEM_SALES("Item-wise Sales"),
        CUSTOMER_SALES("Customer-wise Sales"),
        PAYMENT_MODES("Payment Modes"),
        GST_SUMMARY("GST Summary"),
        SALES_RETURNS("Sales Returns"),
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
            case BILL_WISE -> billWise(r);
            case ITEM_SALES -> itemSales(r);
            case CUSTOMER_SALES -> customerSales(r);
            case SALES_RETURNS -> salesReturns(r);
            case PAYMENT_MODES -> paymentModes(r);
            case GST_SUMMARY -> gstSummary(r);
            case PURCHASES -> purchases(r);
            case STOCK_MOVEMENT -> stockMovement(r);
            case DC_SUMMARY -> dcSummary(r);
            case GROUP_BRAND_SALES -> groupBrandSales(r);
            case GROUP_BRAND_STOCK -> groupBrandStock();
        };
    }

    /** Column names of every report, in the order the queries return them. */
    public static String[] columns(ReportType type) {
        return switch (type) {
            case DAILY_SALES -> new String[]{"Date", "Bills", "Subtotal", "Discount", "GST", "Round Off",
                    "Net Sales", "Collected", "Outstanding", "Avg Bill"};
            case BILL_WISE -> new String[]{"Bill No", "Date & Time", "Customer", "Phone", "Cashier", "Payment Mode",
                    "Items", "Subtotal", "Discount", "GST", "Net Amount", "Paid", "Balance", "Status"};
            case ITEM_SALES -> new String[]{"Product", "Barcode", "Group", "Brand", "Qty Sold", "Avg Rate",
                    "Sales Value", "Bills"};
            case CUSTOMER_SALES -> new String[]{"Customer", "Phone", "Bills", "Net Sales", "Paid", "Balance", "Last Purchase"};
            case PAYMENT_MODES -> new String[]{"Payment Mode", "Entries", "Bills", "Collected"};
            case GST_SUMMARY -> new String[]{"Date", "Bills", "Taxable Subtotal", "GST Collected", "Invoice Total"};
            case SALES_RETURNS -> new String[]{"Return No", "Date & Time", "Bill No", "Customer", "Refund Method",
                    "Refund Amount", "Reason", "Status", "Created By"};
            case PURCHASES -> new String[]{"GRN No", "Supplier", "Supplier Invoice", "Invoice Date", "Received By",
                    "GRN Value", "Received At"};
            case STOCK_MOVEMENT -> new String[]{"Product", "Movement", "Entries", "Net Qty", "Last Movement"};
            case DC_SUMMARY -> new String[]{"DC Status", "Challans", "DC Value", "Converted to Invoice"};
            case GROUP_BRAND_SALES -> new String[]{"Group", "Brand", "Product", "Qty Sold (Nos)", "Sales Value", "Bills"};
            case GROUP_BRAND_STOCK -> new String[]{"Group", "Brand", "Product", "Stock (Nos)", "Stock Value (Sale Price)"};
        };
    }

    /** One row per bill, with a paid amount worked out from the payments. */
    private static final String BILL_BASE = """
        SELECT b.id AS id, b.bill_no AS bill_no, b.created_at AS created_at,
               COALESCE(NULLIF(b.customer_name,''),'Walk-in') AS customer,
               COALESCE(b.customer_phone,'') AS phone, COALESCE(b.cashier,'') AS cashier,
               COALESCE((SELECT GROUP_CONCAT(DISTINCT p.mode ORDER BY p.mode SEPARATOR ', ')
                         FROM payment p WHERE p.bill_id=b.id),'') AS modes,
               (SELECT COUNT(*) FROM bill_item bi WHERE bi.bill_id=b.id) AS items,
               CAST(COALESCE(b.subtotal,'0') AS DECIMAL(18,2)) AS subtotal,
               CAST(COALESCE(b.discount,'0') AS DECIMAL(18,2)) AS discount,
               CAST(COALESCE(b.tax_total,'0') AS DECIMAL(18,2)) AS tax,
               CAST(COALESCE(b.round_off,'0') AS DECIMAL(18,2)) AS round_off,
               CAST(COALESCE(b.grand_total,'0') AS DECIMAL(18,2)) AS net,
               COALESCE((SELECT SUM(CAST(p.amount AS DECIMAL(18,2))) FROM payment p WHERE p.bill_id=b.id),0) AS paid,
               b.status AS status
        FROM bill b WHERE b.created_at BETWEEN ? AND ?
        """;

    private ReportData dailySales(Range r) {
        String sql = "SELECT DATE(FROM_UNIXTIME(t.created_at / 1000)) AS d, COUNT(*), SUM(t.subtotal), SUM(t.discount),"
                + " SUM(t.tax), SUM(t.round_off), SUM(t.net), SUM(t.paid), SUM(t.net) - SUM(t.paid),"
                + " ROUND(SUM(t.net) / COUNT(*), 2) FROM (" + BILL_BASE + ") t GROUP BY d ORDER BY d DESC";
        return query(sql, r, columns(ReportType.DAILY_SALES), 6, 7);
    }

    private ReportData billWise(Range r) {
        String sql = "SELECT t.bill_no, DATE_FORMAT(FROM_UNIXTIME(t.created_at / 1000), '%d-%m-%Y %H:%i'), t.customer,"
                + " t.phone, t.cashier, t.modes, t.items, t.subtotal, t.discount, t.tax, t.net, t.paid,"
                + " t.net - t.paid, t.status FROM (" + BILL_BASE + ") t ORDER BY t.created_at DESC";
        return query(sql, r, columns(ReportType.BILL_WISE), 10, 11);
    }

    private ReportData customerSales(Range r) {
        String sql = "SELECT t.customer, MAX(t.phone), COUNT(*), SUM(t.net), SUM(t.paid), SUM(t.net) - SUM(t.paid),"
                + " DATE_FORMAT(FROM_UNIXTIME(MAX(t.created_at) / 1000), '%d-%m-%Y') FROM (" + BILL_BASE
                + ") t GROUP BY t.customer ORDER BY SUM(t.net) DESC";
        return query(sql, r, columns(ReportType.CUSTOMER_SALES), 3, 4);
    }

    private ReportData itemSales(Range r) {
        String sql = """
            SELECT bi.product_name, COALESCE(p.barcode,''), COALESCE(g.name,''), COALESCE(br.name,''),
                   SUM(CAST(COALESCE(bi.qty,'0') AS DECIMAL(18,3))),
                   ROUND(CASE WHEN SUM(CAST(COALESCE(bi.qty,'0') AS DECIMAL(18,3))) > 0
                              THEN SUM(CAST(COALESCE(bi.line_total,'0') AS DECIMAL(18,2)))
                                   / SUM(CAST(COALESCE(bi.qty,'0') AS DECIMAL(18,3))) ELSE 0 END, 2),
                   SUM(CAST(COALESCE(bi.line_total,'0') AS DECIMAL(18,2))),
                   COUNT(DISTINCT b.id)
            FROM bill_item bi
            JOIN bill b ON b.id=bi.bill_id
            LEFT JOIN product p ON p.id=bi.product_id
            LEFT JOIN item_group g ON g.id=p.group_id
            LEFT JOIN brand br ON br.id=p.brand_id
            WHERE b.created_at BETWEEN ? AND ?
              AND (? IS NULL OR p.group_id=?) AND (? IS NULL OR p.brand_id=?)
            GROUP BY bi.product_id, bi.product_name, p.barcode, g.name, br.name
            ORDER BY SUM(CAST(COALESCE(bi.line_total,'0') AS DECIMAL(18,2))) DESC
            """;
        return query(sql, new Object[]{r.start(), r.end(), groupId, groupId, brandId, brandId},
                columns(ReportType.ITEM_SALES), 6, 4);
    }

    private ReportData salesReturns(Range r) {
        String sql = """
            SELECT sr.return_no, DATE_FORMAT(FROM_UNIXTIME(sr.created_at / 1000), '%d-%m-%Y %H:%i'),
                   sr.original_bill_no, COALESCE(NULLIF(sr.customer_name,''),'Walk-in'), sr.refund_method,
                   CAST(COALESCE(sr.refund_amount,'0') AS DECIMAL(18,2)), COALESCE(sr.reason,''),
                   sr.status, COALESCE(sr.created_by,'')
            FROM sales_return sr
            WHERE sr.created_at BETWEEN ? AND ?
            ORDER BY sr.created_at DESC
            """;
        return query(sql, r, columns(ReportType.SALES_RETURNS), 5, -1);
    }

    /** The lines of one bill, for the drill-down window of the Bill-wise report. */
    public ReportData billItems(String billNo) {
        String sql = """
            SELECT bi.product_name,
                   CAST(COALESCE(bi.qty,'0') AS DECIMAL(18,3)),
                   CAST(COALESCE(bi.rate,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(bi.discount,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(bi.tax_percent,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(bi.line_total,'0') AS DECIMAL(18,2))
            FROM bill_item bi JOIN bill b ON b.id=bi.bill_id
            WHERE b.bill_no = ? ORDER BY bi.seq
            """;
        return query(sql, new Object[]{billNo},
                new String[]{"Product", "Qty", "Rate", "Discount", "Tax %", "Line Total"}, 5, 1);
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
