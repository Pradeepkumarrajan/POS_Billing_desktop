package com.pos.dao;

import com.pos.db.Database;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;

/** Database operations for Delivery Challans. Draft creation never changes stock. */
public class DeliveryChallanDao {

    public record DcLine(String productId, String productName,
                         BigDecimal qty, BigDecimal rate, BigDecimal taxPercent) {}

    public record DcRow(String id, String dcNo, String customerName, String customerPhone,
                        String status, long createdAt, BigDecimal total, String invoiceNo) {}

    public record DcDetails(DcRow header, List<DcLine> items, String address, String notes) {}

    public record SavedDc(String id, String dcNo, long createdAt) {}

    public SavedDc saveDraft(String customerName, String customerPhone,
                             String deliveryAddress, String notes,
                             String createdBy, List<DcLine> items) {

        String name = customerName == null ? "" : customerName.trim();
        if (name.isEmpty()) {
            throw new IllegalArgumentException("Customer name is required.");
        }
        if (items == null || items.isEmpty()) {
            throw new IllegalArgumentException("Add at least one product to the DC.");
        }
        validateItems(items);

        String dcId = UUID.randomUUID().toString();
        long now = System.currentTimeMillis();

        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                String dcNo = nextDocumentNumber(c, "DC", "DC-");

                String headerSql = """
                    INSERT INTO delivery_challan
                    (id, dc_no, customer_name, customer_phone, delivery_address,
                     notes, status, invoice_id, created_by, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, 'DRAFT', NULL, ?, ?)
                    """;
                try (PreparedStatement ps = c.prepareStatement(headerSql)) {
                    ps.setString(1, dcId);
                    ps.setString(2, dcNo);
                    ps.setString(3, name);
                    ps.setString(4, blankToNull(customerPhone));
                    ps.setString(5, blankToNull(deliveryAddress));
                    ps.setString(6, blankToNull(notes));
                    ps.setString(7, blankToNull(createdBy));
                    ps.setLong(8, now);
                    ps.executeUpdate();
                }

                String itemSql = """
                    INSERT INTO delivery_challan_item
                    (id, dc_id, product_id, product_name, qty, rate, tax_percent, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """;
                try (PreparedStatement ps = c.prepareStatement(itemSql)) {
                    for (DcLine item : items) {
                        ps.setString(1, UUID.randomUUID().toString());
                        ps.setString(2, dcId);
                        ps.setString(3, item.productId());
                        ps.setString(4, item.productName());
                        ps.setString(5, item.qty().stripTrailingZeros().toPlainString());
                        ps.setString(6, item.rate().stripTrailingZeros().toPlainString());
                        ps.setString(7, item.taxPercent() == null ? "0" : item.taxPercent().stripTrailingZeros().toPlainString());
                        ps.setLong(8, now);
                        ps.addBatch();
                    }
                    ps.executeBatch();
                }

                c.commit();
                return new SavedDc(dcId, dcNo, now);
            } catch (SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            throw new RuntimeException("Could not save Delivery Challan.", ex);
        }
    }

    /** Dispatch is the only stage that deducts stock for a DC. */
    public void dispatch(String dcId) {
        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                String status = getStatus(c, dcId);
                if (!"DRAFT".equalsIgnoreCase(status)) {
                    throw new IllegalStateException("Only a Draft DC can be dispatched.");
                }

                long now = System.currentTimeMillis();
                String itemsSql = "SELECT product_id, product_name, qty FROM delivery_challan_item WHERE dc_id = ? ORDER BY seq";
                try (PreparedStatement items = c.prepareStatement(itemsSql);
                     PreparedStatement stockQuery = c.prepareStatement("SELECT stock FROM product WHERE id = ?");
                     PreparedStatement stockUpdate = c.prepareStatement("UPDATE product SET stock = ?, updated_at = ? WHERE id = ?");
                     PreparedStatement movement = c.prepareStatement("""
                         INSERT INTO stock_movement(id, product_id, type, qty, ref_id, created_at)
                         VALUES (?, ?, 'DC_DISPATCH', ?, ?, ?)
                         """)) {

                    items.setString(1, dcId);
                    try (ResultSet rs = items.executeQuery()) {
                        boolean found = false;
                        while (rs.next()) {
                            found = true;
                            String productId = rs.getString("product_id");
                            String productName = rs.getString("product_name");
                            BigDecimal qty = new BigDecimal(rs.getString("qty"));

                            stockQuery.setString(1, productId);
                            BigDecimal current;
                            try (ResultSet stockRs = stockQuery.executeQuery()) {
                                if (!stockRs.next()) {
                                    throw new IllegalStateException("Product not found: " + productName);
                                }
                                current = new BigDecimal(stockRs.getString(1));
                            }
                            if (current.compareTo(qty) < 0) {
                                throw new IllegalStateException("Insufficient stock for " + productName
                                        + ". Available: " + current.toPlainString()
                                        + ", required: " + qty.toPlainString());
                            }

                            stockUpdate.setString(1, current.subtract(qty).toPlainString());
                            stockUpdate.setLong(2, now);
                            stockUpdate.setString(3, productId);
                            stockUpdate.executeUpdate();

                            movement.setString(1, UUID.randomUUID().toString());
                            movement.setString(2, productId);
                            movement.setString(3, qty.negate().toPlainString());
                            movement.setString(4, dcId);
                            movement.setLong(5, now);
                            movement.executeUpdate();
                        }
                        if (!found) throw new IllegalStateException("This DC has no items.");
                    }
                }

                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE delivery_challan SET status = 'DISPATCHED', dispatched_at = ? WHERE id = ? AND status = 'DRAFT'")) {
                    ps.setLong(1, now);
                    ps.setString(2, dcId);
                    if (ps.executeUpdate() != 1) throw new IllegalStateException("DC status changed. Refresh and try again.");
                }
                c.commit();
            } catch (SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            throw new RuntimeException("Could not dispatch Delivery Challan.", ex);
        }
    }

    /** Cancelling a dispatched DC restores its stock exactly once. */
    public void cancel(String dcId) {
        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                String status = getStatus(c, dcId);
                if ("CANCELLED".equalsIgnoreCase(status)) {
                    throw new IllegalStateException("This DC is already cancelled.");
                }
                if ("DELIVERED".equalsIgnoreCase(status)) {
                    throw new IllegalStateException("A delivered DC cannot be cancelled.");
                }
                if (!"DRAFT".equalsIgnoreCase(status) && !"DISPATCHED".equalsIgnoreCase(status)) {
                    throw new IllegalStateException("This DC cannot be cancelled in its current status.");
                }

                long now = System.currentTimeMillis();
                if ("DISPATCHED".equalsIgnoreCase(status)) {
                    String sql = "SELECT product_id, product_name, qty FROM delivery_challan_item WHERE dc_id = ? ORDER BY seq";
                    try (PreparedStatement items = c.prepareStatement(sql);
                         PreparedStatement stockQuery = c.prepareStatement("SELECT stock FROM product WHERE id = ?");
                         PreparedStatement stockUpdate = c.prepareStatement("UPDATE product SET stock = ?, updated_at = ? WHERE id = ?");
                         PreparedStatement movement = c.prepareStatement("""
                             INSERT INTO stock_movement(id, product_id, type, qty, ref_id, created_at)
                             VALUES (?, ?, 'DC_CANCEL', ?, ?, ?)
                             """)) {
                        items.setString(1, dcId);
                        try (ResultSet rs = items.executeQuery()) {
                            while (rs.next()) {
                                String productId = rs.getString("product_id");
                                BigDecimal qty = new BigDecimal(rs.getString("qty"));
                                stockQuery.setString(1, productId);
                                BigDecimal current;
                                try (ResultSet stockRs = stockQuery.executeQuery()) {
                                    if (!stockRs.next()) throw new IllegalStateException("Product not found while restoring stock.");
                                    current = new BigDecimal(stockRs.getString(1));
                                }
                                stockUpdate.setString(1, current.add(qty).toPlainString());
                                stockUpdate.setLong(2, now);
                                stockUpdate.setString(3, productId);
                                stockUpdate.executeUpdate();

                                movement.setString(1, UUID.randomUUID().toString());
                                movement.setString(2, productId);
                                movement.setString(3, qty.toPlainString());
                                movement.setString(4, dcId);
                                movement.setLong(5, now);
                                movement.executeUpdate();
                            }
                        }
                    }
                }

                try (PreparedStatement ps = c.prepareStatement(
                        "UPDATE delivery_challan SET status = 'CANCELLED', cancelled_at = ? WHERE id = ?")) {
                    ps.setLong(1, now);
                    ps.setString(2, dcId);
                    ps.executeUpdate();
                }
                c.commit();
            } catch (SQLException | RuntimeException ex) {
                c.rollback();
                throw ex;
            }
        } catch (SQLException ex) {
            throw new RuntimeException("Could not cancel Delivery Challan.", ex);
        }
    }

    public void markDelivered(String dcId) {
        String sql = "UPDATE delivery_challan SET status = 'DELIVERED', delivered_at = ? WHERE id = ? AND status = 'DISPATCHED'";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, System.currentTimeMillis());
            ps.setString(2, dcId);
            if (ps.executeUpdate() != 1) {
                throw new IllegalStateException("Only a dispatched DC can be marked as delivered.");
            }
        } catch (SQLException ex) {
            throw new RuntimeException("Could not update DC delivery status.", ex);
        }
    }


    public List<DcRow> search(String keyword, String status) {
        String q = keyword == null ? "" : keyword.trim();
        String st = status == null || status.isBlank() ? "ALL" : status.trim().toUpperCase();
        String sql = """
            SELECT d.id, d.dc_no, d.customer_name, COALESCE(d.customer_phone,''), d.status,
                   d.created_at, COALESCE(SUM(CAST(i.qty AS DECIMAL(18,3)) * CAST(i.rate AS DECIMAL(18,2))),0),
                   COALESCE(b.bill_no,'')
            FROM delivery_challan d
            LEFT JOIN delivery_challan_item i ON i.dc_id = d.id
            LEFT JOIN bill b ON b.id = d.invoice_id
            WHERE (? = '' OR d.dc_no LIKE ? OR d.customer_name LIKE ? OR d.customer_phone LIKE ?)
              AND (? = 'ALL' OR d.status = ?)
            GROUP BY d.id
            ORDER BY d.created_at DESC
            """;
        List<DcRow> rows = new java.util.ArrayList<>();
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, q); ps.setString(2, "%" + q + "%");
            ps.setString(3, "%" + q + "%"); ps.setString(4, "%" + q + "%");
            ps.setString(5, st); ps.setString(6, st);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) rows.add(new DcRow(rs.getString(1), rs.getString(2), rs.getString(3),
                        rs.getString(4), rs.getString(5), rs.getLong(6),
                        new BigDecimal(rs.getString(7)), rs.getString(8)));
            }
        } catch (SQLException ex) { throw new RuntimeException("Could not load DC register.", ex); }
        return rows;
    }

    public DcDetails getDetails(String dcId) {
        String sql = "SELECT d.id,d.dc_no,d.customer_name,COALESCE(d.customer_phone,''),d.status,d.created_at,COALESCE(b.bill_no,''),COALESCE(d.delivery_address,''),COALESCE(d.notes,'') FROM delivery_challan d LEFT JOIN bill b ON b.id=d.invoice_id WHERE d.id=?";
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, dcId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new IllegalArgumentException("Delivery Challan not found.");
                DcRow row = new DcRow(rs.getString(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getString(5), rs.getLong(6), totalForDc(c, dcId), rs.getString(7));
                String address = rs.getString(8), notes = rs.getString(9);
                List<DcLine> items = new java.util.ArrayList<>();
                try (PreparedStatement ip = c.prepareStatement("SELECT product_id,product_name,qty,rate,COALESCE(tax_percent,'0') FROM delivery_challan_item WHERE dc_id=? ORDER BY seq")) {
                    ip.setString(1, dcId);
                    try (ResultSet ir = ip.executeQuery()) {
                        while (ir.next()) items.add(new DcLine(ir.getString(1), ir.getString(2),
                                new BigDecimal(ir.getString(3)), new BigDecimal(ir.getString(4)), new BigDecimal(ir.getString(5))));
                    }
                }
                return new DcDetails(row, items, address, notes);
            }
        } catch (SQLException ex) { throw new RuntimeException("Could not load DC details.", ex); }
    }

    private BigDecimal totalForDc(Connection c, String dcId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT COALESCE(SUM(CAST(qty AS DECIMAL(18,3))*CAST(rate AS DECIMAL(18,2))),0) FROM delivery_challan_item WHERE dc_id=?")) {
            ps.setString(1, dcId);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? new BigDecimal(rs.getString(1)) : BigDecimal.ZERO; }
        }
    }

    /** Creates an unpaid invoice from a dispatched DC. Stock is NOT deducted again. */
    public String convertToInvoice(String dcId, String cashier) {
        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                String dcNo, customer, phone, address, status, existingInvoice;
                try (PreparedStatement ps = c.prepareStatement("SELECT dc_no,customer_name,customer_phone,delivery_address,status,invoice_id FROM delivery_challan WHERE id=?")) {
                    ps.setString(1, dcId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Delivery Challan not found.");
                        dcNo=rs.getString(1); customer=rs.getString(2); phone=rs.getString(3);
                        address=rs.getString(4); status=rs.getString(5); existingInvoice=rs.getString(6);
                    }
                }
                if (existingInvoice != null && !existingInvoice.isBlank()) throw new IllegalStateException("This DC is already converted to invoice " + existingInvoice + ".");
                if (!("DISPATCHED".equalsIgnoreCase(status) || "DELIVERED".equalsIgnoreCase(status)))
                    throw new IllegalStateException("Only a dispatched or delivered DC can be converted to invoice.");

                String billId = UUID.randomUUID().toString();
                long now = System.currentTimeMillis();
                int next;
                try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery("SELECT COALESCE(MAX(CAST(SUBSTR(bill_no, 8) AS SIGNED)),0)+1 FROM bill WHERE bill_no LIKE 'BR1-C1-%'")) {
                    next = rs.next() ? rs.getInt(1) : 1;
                }
                String billNo = String.format("BR1-C1-%06d", next);
                BigDecimal subtotal=BigDecimal.ZERO, taxTotal=BigDecimal.ZERO;
                List<Object[]> itemRows = new java.util.ArrayList<>();
                String itemSql = "SELECT product_id,product_name,qty,rate,COALESCE(tax_percent,'0') FROM delivery_challan_item WHERE dc_id=? ORDER BY seq";
                try (PreparedStatement ps = c.prepareStatement(itemSql)) {
                    ps.setString(1, dcId);
                    try (ResultSet rs = ps.executeQuery()) {
                        while (rs.next()) {
                            String productId=rs.getString(1), productName=rs.getString(2);
                            BigDecimal qty=new BigDecimal(rs.getString(3)), rate=new BigDecimal(rs.getString(4));
                            BigDecimal taxPct=new BigDecimal(rs.getString(5));
                            BigDecimal base=qty.multiply(rate).setScale(2, java.math.RoundingMode.HALF_UP);
                            BigDecimal tax=base.multiply(taxPct).divide(new BigDecimal("100"),2,java.math.RoundingMode.HALF_UP);
                            BigDecimal lineTotal=base.add(tax).setScale(2,java.math.RoundingMode.HALF_UP);
                            subtotal=subtotal.add(base); taxTotal=taxTotal.add(tax);
                            itemRows.add(new Object[]{productId,productName,qty,rate,taxPct,lineTotal});
                        }
                    }
                }
                if (itemRows.isEmpty()) throw new IllegalStateException("This DC has no items.");
                BigDecimal rawTotal=subtotal.add(taxTotal);
                BigDecimal grandTotal=rawTotal.setScale(0, java.math.RoundingMode.HALF_UP).setScale(2);
                BigDecimal roundOff=grandTotal.subtract(rawTotal);
                try (PreparedStatement ps = c.prepareStatement("INSERT INTO bill(id,bill_no,cashier,subtotal,discount,tax_total,round_off,grand_total,status,created_at,customer_name,customer_phone,customer_address,source_type,source_dc_id) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?,?,?)")) {
                    ps.setString(1,billId); ps.setString(2,billNo); ps.setString(3,cashier==null?"DC Conversion":cashier);
                    ps.setString(4,subtotal.toPlainString()); ps.setString(5,"0"); ps.setString(6,taxTotal.toPlainString());
                    ps.setString(7,roundOff.toPlainString()); ps.setString(8,grandTotal.toPlainString()); ps.setString(9,"COMPLETED"); ps.setLong(10,now);
                    ps.setString(11,customer); ps.setString(12,phone); ps.setString(13,address); ps.setString(14,"DC"); ps.setString(15,dcId);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = c.prepareStatement("INSERT INTO bill_item(id,bill_id,product_id,product_name,qty,rate,discount,tax_percent,line_total) VALUES(?,?,?,?,?,?,?,?,?)")) {
                    for (Object[] item : itemRows) {
                        ps.setString(1,UUID.randomUUID().toString()); ps.setString(2,billId); ps.setString(3,(String)item[0]); ps.setString(4,(String)item[1]);
                        ps.setString(5,((BigDecimal)item[2]).toPlainString()); ps.setString(6,((BigDecimal)item[3]).toPlainString());
                        ps.setString(7,"0"); ps.setString(8,((BigDecimal)item[4]).toPlainString()); ps.setString(9,((BigDecimal)item[5]).toPlainString()); ps.addBatch();
                    }
                    ps.executeBatch();
                }
                try (PreparedStatement ps = c.prepareStatement("UPDATE delivery_challan SET invoice_id=?,status='INVOICED' WHERE id=? AND invoice_id IS NULL")) {
                    ps.setString(1,billId); ps.setString(2,dcId);
                    if (ps.executeUpdate()!=1) throw new IllegalStateException("DC was converted by another action. Refresh the register.");
                }
                c.commit();
                return billNo;
            } catch (SQLException | RuntimeException ex) { c.rollback(); throw ex; }
        } catch (SQLException ex) { throw new RuntimeException("Could not convert DC to invoice.", ex); }
    }

    private String getStatus(Connection c, String dcId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT status FROM delivery_challan WHERE id = ?")) {
            ps.setString(1, dcId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new IllegalArgumentException("Delivery Challan not found.");
                return rs.getString(1);
            }
        }
    }

    private String nextDocumentNumber(Connection c, String type, String prefix) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO document_sequence(document_type, last_number) VALUES (?, 1)
                ON DUPLICATE KEY UPDATE last_number = last_number + 1
                """)) {
            ps.setString(1, type);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT last_number FROM document_sequence WHERE document_type = ?")) {
            ps.setString(1, type);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("Could not generate DC number.");
                return prefix + String.format("%06d", rs.getLong(1));
            }
        }
    }

    private void validateItems(List<DcLine> items) {
        for (DcLine item : items) {
            if (item == null || item.productId() == null || item.productId().isBlank()) {
                throw new IllegalArgumentException("Invalid product in DC.");
            }
            if (item.qty() == null || item.qty().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Quantity must be greater than zero.");
            }
            if (item.rate() == null || item.rate().compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Rate cannot be negative.");
            }
            if (item.taxPercent() != null && item.taxPercent().compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Tax percentage cannot be negative.");
            }
        }
    }

    private String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
