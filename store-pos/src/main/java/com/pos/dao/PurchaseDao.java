package com.pos.dao;

import com.pos.db.Database;
import java.math.BigDecimal;
import java.sql.*;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.*;

/** Purchase order and Goods Receipt Note (GRN) persistence. */
public class PurchaseDao {
    public record OrderRow(String id, String poNo, String supplier, String status, String total, long createdAt) {}
    public record Line(String productId, String productName, BigDecimal qty, BigDecimal unitCost) {
        public BigDecimal total() { return qty.multiply(unitCost); }
    }
    public record ReceiptLine(String poItemId, String productId, String productName,
                              BigDecimal orderedQty, BigDecimal receivedQty, BigDecimal unitCost) {
        public BigDecimal remainingQty() { return orderedQty.subtract(receivedQty); }
    }
    public record GrnSummary(String id, String grnNo, String supplierInvoiceNo,
                             String supplierInvoiceDate, String receivedBy, long receivedAt,
                             String total) {}
    public record GrnItem(String productName, BigDecimal qty, BigDecimal unitCost, BigDecimal total) {}

    public List<OrderRow> all() {
        List<OrderRow> out = new ArrayList<>();
        String sql = "SELECT p.id,p.po_no,s.name,p.status,p.subtotal,p.created_at " +
                     "FROM purchase_order p JOIN supplier s ON s.id=p.supplier_id ORDER BY p.created_at DESC";
        try (Connection c = Database.get(); Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            while (rs.next()) out.add(new OrderRow(rs.getString(1), rs.getString(2), rs.getString(3),
                    rs.getString(4), rs.getString(5), rs.getLong(6)));
        } catch (SQLException e) { throw new RuntimeException("Unable to load purchase orders", e); }
        return out;
    }

    public String createDraft(String supplierId, List<Line> lines, String notes, String createdBy) throws SQLException {
        if (lines == null || lines.isEmpty()) throw new IllegalArgumentException("Add at least one product");
        BigDecimal subtotal = lines.stream().map(Line::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        String id = UUID.randomUUID().toString();
        String poNo = "PO-" + LocalDate.now().toString().replace("-", "") + "-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO purchase_order(id,po_no,supplier_id,status,subtotal,notes,created_by,created_at) VALUES(?,?,?,'DRAFT',?,?,?,?)")) {
                    ps.setString(1, id); ps.setString(2, poNo); ps.setString(3, supplierId);
                    ps.setString(4, subtotal.toPlainString()); ps.setString(5, notes);
                    ps.setString(6, createdBy); ps.setLong(7, System.currentTimeMillis()); ps.executeUpdate();
                }
                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO purchase_order_item(id,purchase_order_id,product_id,product_name,qty,unit_cost,line_total,received_qty) VALUES(?,?,?,?,?,?,?,'0')")) {
                    for (Line line : lines) {
                        validateLine(line);
                        ps.setString(1, UUID.randomUUID().toString()); ps.setString(2, id);
                        ps.setString(3, line.productId()); ps.setString(4, line.productName());
                        ps.setString(5, line.qty().toPlainString()); ps.setString(6, line.unitCost().toPlainString());
                        ps.setString(7, line.total().toPlainString()); ps.addBatch();
                    }
                    ps.executeBatch();
                }
                c.commit();
                return poNo;
            } catch (SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    private void validateLine(Line line) {
        if (line == null || line.qty() == null || line.unitCost() == null ||
                line.qty().signum() <= 0 || line.unitCost().signum() < 0)
            throw new IllegalArgumentException("Quantity must be positive and purchase rate cannot be negative");
    }

    public List<ReceiptLine> linesForReceipt(String orderId) throws SQLException {
        List<ReceiptLine> out = new ArrayList<>();
        String sql = "SELECT id,product_id,product_name,qty,received_qty,unit_cost " +
                     "FROM purchase_order_item WHERE purchase_order_id=? ORDER BY seq";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new ReceiptLine(rs.getString(1), rs.getString(2), rs.getString(3),
                        new BigDecimal(rs.getString(4)), new BigDecimal(rs.getString(5)), new BigDecimal(rs.getString(6))));
            }
        }
        return out;
    }

    /** Posts a GRN and increases stock only for the quantities physically received. */
    public String createReceipt(String orderId, String supplierInvoiceNo, String supplierInvoiceDate,
                                String notes, String receivedBy, Map<String, BigDecimal> quantities) throws SQLException {
        if (quantities == null || quantities.isEmpty()) throw new IllegalArgumentException("Enter at least one received quantity");
        try { LocalDate.parse(supplierInvoiceDate); }
        catch (DateTimeParseException | NullPointerException ex) { throw new IllegalArgumentException("Invoice date must be yyyy-MM-dd"); }

        String grnId = UUID.randomUUID().toString();
        String grnNo = "GRN-" + LocalDate.now().toString().replace("-", "") + "-" + UUID.randomUUID().toString().substring(0, 4).toUpperCase();
        long now = System.currentTimeMillis();

        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                String supplierId;
                String orderStatus;
                try (PreparedStatement ps = c.prepareStatement("SELECT supplier_id,status FROM purchase_order WHERE id=?")) {
                    ps.setString(1, orderId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new SQLException("Purchase order not found");
                        supplierId = rs.getString(1); orderStatus = rs.getString(2);
                    }
                }
                if (!"DRAFT".equals(orderStatus) && !"PARTIALLY_RECEIVED".equals(orderStatus))
                    throw new SQLException("This purchase order is already fully received or cannot be received");

                Map<String, ReceiptLine> poLines = new LinkedHashMap<>();
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT id,product_id,product_name,qty,received_qty,unit_cost FROM purchase_order_item WHERE purchase_order_id=? ORDER BY seq")) {
                    ps.setString(1, orderId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) poLines.put(rs.getString(1), new ReceiptLine(rs.getString(1), rs.getString(2),
                                rs.getString(3), new BigDecimal(rs.getString(4)), new BigDecimal(rs.getString(5)),
                                new BigDecimal(rs.getString(6))));
                    }
                }
                if (poLines.isEmpty()) throw new SQLException("Purchase order has no items");

                BigDecimal grnTotal = BigDecimal.ZERO;
                Map<String, BigDecimal> validQty = new LinkedHashMap<>();
                for (Map.Entry<String, BigDecimal> entry : quantities.entrySet()) {
                    BigDecimal qty = entry.getValue();
                    ReceiptLine line = poLines.get(entry.getKey());
                    if (line == null) throw new IllegalArgumentException("An item does not belong to this purchase order");
                    if (qty == null || qty.signum() < 0) throw new IllegalArgumentException("Received quantity cannot be negative");
                    if (qty.compareTo(line.remainingQty()) > 0)
                        throw new IllegalArgumentException("Received quantity exceeds remaining quantity for " + line.productName());
                    if (qty.signum() > 0) {
                        validQty.put(entry.getKey(), qty);
                        grnTotal = grnTotal.add(qty.multiply(line.unitCost()));
                    }
                }
                if (validQty.isEmpty()) throw new IllegalArgumentException("Enter a quantity greater than zero");

                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO goods_receipt(id,grn_no,purchase_order_id,supplier_id,supplier_invoice_no,supplier_invoice_date,notes,received_by,received_at,total) VALUES(?,?,?,?,?,?,?,?,?,?)")) {
                    ps.setString(1, grnId); ps.setString(2, grnNo); ps.setString(3, orderId); ps.setString(4, supplierId);
                    ps.setString(5, blankToNull(supplierInvoiceNo)); ps.setString(6, supplierInvoiceDate);
                    ps.setString(7, blankToNull(notes)); ps.setString(8, receivedBy); ps.setLong(9, now);
                    ps.setString(10, grnTotal.toPlainString()); ps.executeUpdate();
                }

                for (Map.Entry<String, BigDecimal> entry : validQty.entrySet()) {
                    ReceiptLine line = poLines.get(entry.getKey());
                    BigDecimal qty = entry.getValue();
                    BigDecimal newReceived = line.receivedQty().add(qty);
                    BigDecimal lineTotal = qty.multiply(line.unitCost());
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO goods_receipt_item(id,goods_receipt_id,purchase_order_item_id,product_id,product_name,received_qty,unit_cost,line_total) VALUES(?,?,?,?,?,?,?,?)")) {
                        ps.setString(1, UUID.randomUUID().toString()); ps.setString(2, grnId); ps.setString(3, line.poItemId());
                        ps.setString(4, line.productId()); ps.setString(5, line.productName());
                        ps.setString(6, qty.toPlainString()); ps.setString(7, line.unitCost().toPlainString());
                        ps.setString(8, lineTotal.toPlainString()); ps.executeUpdate();
                    }
                    try (PreparedStatement ps = c.prepareStatement(
                            "UPDATE purchase_order_item SET received_qty=? WHERE id=? AND purchase_order_id=? AND received_qty=?")) {
                        ps.setString(1, newReceived.toPlainString()); ps.setString(2, line.poItemId());
                        ps.setString(3, orderId); ps.setString(4, line.receivedQty().toPlainString());
                        if (ps.executeUpdate() != 1) throw new SQLException("Purchase order item changed; refresh and retry");
                    }
                    BigDecimal currentStock;
                    try (PreparedStatement ps = c.prepareStatement("SELECT stock FROM product WHERE id=?")) {
                        ps.setString(1, line.productId());
                        try (ResultSet rs = ps.executeQuery()) {
                            if (!rs.next()) throw new SQLException("Product missing: " + line.productName());
                            currentStock = new BigDecimal(rs.getString(1));
                        }
                    }
                    try (PreparedStatement ps = c.prepareStatement("UPDATE product SET stock=?,updated_at=? WHERE id=?")) {
                        ps.setString(1, currentStock.add(qty).toPlainString()); ps.setLong(2, now);
                        ps.setString(3, line.productId());
                        if (ps.executeUpdate() != 1) throw new SQLException("Unable to update stock for " + line.productName());
                    }
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO stock_movement(id,product_id,type,qty,ref_id,created_at) VALUES(?,?,'PURCHASE_IN',?,?,?)")) {
                        ps.setString(1, UUID.randomUUID().toString()); ps.setString(2, line.productId());
                        ps.setString(3, qty.toPlainString()); ps.setString(4, grnId); ps.setLong(5, now); ps.executeUpdate();
                    }
                }

                boolean fullyReceived = true;
                for (ReceiptLine line : poLines.values()) {
                    BigDecimal nowReceived = line.receivedQty().add(validQty.getOrDefault(line.poItemId(), BigDecimal.ZERO));
                    if (nowReceived.compareTo(line.orderedQty()) < 0) { fullyReceived = false; break; }
                }
                String newStatus = fullyReceived ? "RECEIVED" : "PARTIALLY_RECEIVED";
                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE purchase_order SET status=?,received_at=? WHERE id=? AND status IN ('DRAFT','PARTIALLY_RECEIVED')")) {
                    ps.setString(1, newStatus); ps.setLong(2, now); ps.setString(3, orderId);
                    if (ps.executeUpdate() != 1) throw new SQLException("Purchase order status changed; refresh and retry");
                }
                c.commit();
                return grnNo;
            } catch (SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        }
    }

    public List<GrnSummary> receiptsForOrder(String orderId) {
        List<GrnSummary> out = new ArrayList<>();
        String sql = "SELECT id,grn_no,supplier_invoice_no,supplier_invoice_date,received_by,received_at,total " +
                     "FROM goods_receipt WHERE purchase_order_id=? ORDER BY received_at DESC";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new GrnSummary(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getLong(6), rs.getString(7)));
            }
        } catch (SQLException e) { throw new RuntimeException("Unable to load GRN history", e); }
        return out;
    }

    public List<GrnItem> receiptItems(String grnId) {
        List<GrnItem> out = new ArrayList<>();
        String sql = "SELECT product_name,received_qty,unit_cost,line_total FROM goods_receipt_item WHERE goods_receipt_id=? ORDER BY seq";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, grnId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) out.add(new GrnItem(rs.getString(1), new BigDecimal(rs.getString(2)),
                        new BigDecimal(rs.getString(3)), new BigDecimal(rs.getString(4))));
            }
        } catch (SQLException e) { throw new RuntimeException("Unable to load GRN items", e); }
        return out;
    }

    private String blankToNull(String value) { return value == null || value.isBlank() ? null : value.trim(); }
}
