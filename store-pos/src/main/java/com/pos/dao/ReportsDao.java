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

/** Read-only reporting queries for the SmartPOS MySQL schema. */
public class ReportsDao {

    public enum ReportType {
        DAILY_SALES("Daily Sales"),
        ITEM_SALES("Item-wise Sales"),
        PAYMENT_MODES("Payment Modes"),
        GST_SUMMARY("GST Summary"),
        PURCHASES("Purchase / GRN"),
        STOCK_MOVEMENT("Stock Movement"),
        DC_SUMMARY("Delivery Challans"),
        SALES_DETAILS("Sales Details (Bill + Products)"),
        PURCHASE_DETAILS("Purchase Details (GRN + Products)");

        private final String title;
        ReportType(String title) { this.title = title; }
        public String title() { return title; }
    }

    public record ReportData(String[] columns, List<Object[]> rows,
                             int count, BigDecimal amount, BigDecimal secondary) {}

    private record Range(long start, long end) {}

    private Range range(LocalDate from, LocalDate to) {
        if (from == null || to == null || to.isBefore(from))
            throw new IllegalArgumentException("Invalid report date range.");
        long start = from.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
        long end = to.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1;
        return new Range(start, end);
    }

    public ReportData load(ReportType type, LocalDate from, LocalDate to) {
        return load(type, from, to, "");
    }

    public ReportData load(ReportType type, LocalDate from, LocalDate to, String filter) {
        Range r = range(from, to);
        String term = filter == null ? "" : filter.trim();
        return switch (type) {
            case DAILY_SALES -> dailySales(r);
            case ITEM_SALES -> itemSales(r);
            case PAYMENT_MODES -> paymentModes(r);
            case GST_SUMMARY -> gstSummary(r);
            case PURCHASES -> purchases(r);
            case STOCK_MOVEMENT -> stockMovement(r);
            case DC_SUMMARY -> dcSummary(r);
            case SALES_DETAILS -> salesDetails(r, term);
            case PURCHASE_DETAILS -> purchaseDetails(r, term);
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


    /** One row per sold product; bill/customer values repeat so Excel can be filtered by invoice. */
    private ReportData salesDetails(Range r, String filter) {
        String sql = """
            SELECT b.bill_no, b.created_at,
                   COALESCE(NULLIF(l.name,''), NULLIF(b.customer_name,''), 'Walk-in Customer'),
                   COALESCE(NULLIF(l.phone,''), COALESCE(b.customer_phone,'')),
                   COALESCE(b.customer_address,''), COALESCE(b.customer_gstin,''),
                   COALESCE(b.cashier,''), bi.product_name, COALESCE(pr.unit,''),
                   CAST(COALESCE(bi.qty,'0') AS DECIMAL(18,3)),
                   CAST(COALESCE(bi.rate,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(bi.discount,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(bi.tax_percent,'0') AS DECIMAL(8,2)),
                   CAST(COALESCE(bi.line_total,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(b.subtotal,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(b.discount,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(b.tax_total,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(b.round_off,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(b.grand_total,'0') AS DECIMAL(18,2)),
                   COALESCE((SELECT SUM(CAST(p.amount AS DECIMAL(18,2))) FROM payment p WHERE p.bill_id=b.id),0),
                   CAST(COALESCE(b.grand_total,'0') AS DECIMAL(18,2)) -
                     COALESCE((SELECT SUM(CAST(p.amount AS DECIMAL(18,2))) FROM payment p WHERE p.bill_id=b.id),0),
                   COALESCE((SELECT GROUP_CONCAT(DISTINCT p.mode ORDER BY p.mode SEPARATOR ', ')
                             FROM payment p WHERE p.bill_id=b.id),''),
                   COALESCE(b.status,''),
                   CASE WHEN CAST(COALESCE(b.grand_total,'0') AS DECIMAL(18,2)) -
                     COALESCE((SELECT SUM(CAST(p.amount AS DECIMAL(18,2))) FROM payment p WHERE p.bill_id=b.id),0) <= 0
                     THEN 'PAID'
                     WHEN COALESCE((SELECT SUM(CAST(p.amount AS DECIMAL(18,2))) FROM payment p WHERE p.bill_id=b.id),0) > 0
                     THEN 'PARTIAL' ELSE 'UNPAID' END
            FROM bill b
            JOIN bill_item bi ON bi.bill_id=b.id
            LEFT JOIN product pr ON pr.id=bi.product_id
            LEFT JOIN acct_bill_customer bc ON bc.bill_id=b.id
            LEFT JOIN ledger_master l ON l.id=bc.customer_id
            WHERE b.created_at BETWEEN ? AND ?
              AND UPPER(COALESCE(b.status,'COMPLETED')) NOT IN ('CANCELLED','CANCELED','VOID')
              AND (?='' OR b.bill_no LIKE ? OR b.customer_name LIKE ? OR b.customer_phone LIKE ?
                   OR l.name LIKE ? OR l.phone LIKE ? OR bi.product_name LIKE ?
                   OR b.cashier LIKE ? OR EXISTS (SELECT 1 FROM payment px
                       WHERE px.bill_id=b.id AND px.mode LIKE ?))
            ORDER BY b.created_at DESC, b.bill_no DESC, bi.seq
            """;
        String[] cols = {"Bill No", "Bill Date", "Customer", "Customer Phone", "Customer Address", "Customer GSTIN",
                "Cashier", "Product", "Unit", "Qty", "Rate", "Discount", "GST %", "Line Total", "Subtotal",
                "Bill Discount", "GST Amount", "Round Off", "Grand Total", "Paid", "Balance", "Payment Mode", "Bill Status", "Payment Status"};
        return queryFiltered(sql, r, cols, filter, 13, 9, 8);
    }

    /** One row per received product; GRN/supplier values repeat for invoice-wise Excel filtering. */
    private ReportData purchaseDetails(Range r, String filter) {
        String sql = """
            SELECT gr.grn_no, COALESCE(po.po_no,''), COALESCE(s.name,''), COALESCE(s.phone,''),
                   COALESCE(gr.supplier_invoice_no,''), COALESCE(gr.supplier_invoice_date,''),
                   gr.received_at, COALESCE(gr.received_by,''), gri.product_name, COALESCE(pr.unit,''),
                   CAST(COALESCE(gri.received_qty,'0') AS DECIMAL(18,3)),
                   CAST(COALESCE(gri.unit_cost,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(gri.line_total,'0') AS DECIMAL(18,2)),
                   CAST(COALESCE(gr.total,'0') AS DECIMAL(18,2)), COALESCE(gr.notes,'')
            FROM goods_receipt gr
            LEFT JOIN supplier s ON s.id=gr.supplier_id
            LEFT JOIN purchase_order po ON po.id=gr.purchase_order_id
            JOIN goods_receipt_item gri ON gri.goods_receipt_id=gr.id
            LEFT JOIN product pr ON pr.id=gri.product_id
            WHERE gr.received_at BETWEEN ? AND ?
              AND (?='' OR gr.grn_no LIKE ? OR po.po_no LIKE ? OR s.name LIKE ? OR s.phone LIKE ?
                   OR gr.supplier_invoice_no LIKE ? OR gri.product_name LIKE ? OR gr.received_by LIKE ?)
            ORDER BY gr.received_at DESC, gr.grn_no DESC, gri.seq
            """;
        String[] cols = {"GRN No", "PO No", "Supplier", "Supplier Phone", "Supplier Invoice No", "Supplier Invoice Date",
                "Received At", "Received By", "Product", "Unit", "Qty Received", "Unit Cost", "Line Total", "GRN Total", "Notes"};
        return queryFiltered(sql, r, cols, filter, 12, 10, 7);
    }

    private ReportData queryFiltered(String sql, Range range, String[] columns, String filter,
                                     int amountColumn, int secondaryColumn, int searchParameterCount) {
        List<Object[]> rows = new ArrayList<>();
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal secondary = BigDecimal.ZERO;
        String like = "%" + (filter == null ? "" : filter.trim()) + "%";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, range.start());
            ps.setLong(2, range.end());
            ps.setString(3, filter == null ? "" : filter.trim());
            for (int i = 4; i < 4 + searchParameterCount; i++) ps.setString(i, like);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    Object[] row = new Object[columns.length];
                    for (int i = 0; i < columns.length; i++) row[i] = rs.getObject(i + 1);
                    rows.add(row);
                    amount = amount.add(decimal(row[amountColumn]));
                    secondary = secondary.add(decimal(row[secondaryColumn]));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Unable to generate detailed report. " + e.getMessage(), e);
        }
        return new ReportData(columns, rows, rows.size(), amount, secondary);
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

    private ReportData query(String sql, Range range, String[] columns,
                             int amountColumn, int secondaryColumn) {
        List<Object[]> rows = new ArrayList<>();
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal secondary = BigDecimal.ZERO;
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, range.start());
            ps.setLong(2, range.end());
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
