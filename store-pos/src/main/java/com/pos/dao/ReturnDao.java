package com.pos.dao;

import com.pos.db.Database;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.*;
import java.util.*;

/** Customer (sales) returns increase stock; supplier (purchase) returns decrease stock. */
public class ReturnDao {

    public record BillHeader(String id, String billNo, long createdAt, BigDecimal total,
                             BigDecimal paid, String customerId, String customerName) {}

    public record BilledItem(String productId, String name, String unit, BigDecimal billedQty,
                             BigDecimal returnedQty, BigDecimal unitValue) {
        public BigDecimal remaining() {
            return billedQty.subtract(returnedQty).max(BigDecimal.ZERO);
        }
    }

    public record SalesReturnResult(String returnNo, BigDecimal total, BigDecimal adjusted, BigDecimal refunded) {}

    public record SupplierLine(String productId, BigDecimal qty, BigDecimal rate) {}

    public record SupplierReturnResult(String returnNo, BigDecimal total) {}

    public ReturnDao() {
        AccountDao.ensureSchema();
    }

    private static BigDecimal dec(String s) { return AccountDao.dec(s); }
    private static BigDecimal money(BigDecimal v) { return AccountDao.money(v); }

    // =====================================================================
    //  CUSTOMER RETURN
    // =====================================================================

    /**
     * Finds an invoice by its full number, or by the last three digits when the user enters
     * exactly three digits. Returns all matches so duplicate suffixes can never select the
     * wrong invoice silently.
     */
    public List<BillHeader> findBills(String invoiceInput) {
        String input = invoiceInput == null ? "" : invoiceInput.trim();
        boolean suffixSearch = input.matches("\\d{3}");
        String sql = "SELECT b.id, b.bill_no, b.created_at, COALESCE(b.grand_total,'0'), bc.customer_id, l.name "
                + "FROM bill b LEFT JOIN acct_bill_customer bc ON bc.bill_id = b.id "
                + "LEFT JOIN ledger_master l ON l.id = bc.customer_id "
                + (suffixSearch ? "WHERE RIGHT(b.bill_no, 3) = ? " : "WHERE UPPER(b.bill_no) = UPPER(?) ")
                + "ORDER BY b.created_at DESC";
        List<BillHeader> matches = new ArrayList<>();
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, input);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String id = rs.getString(1);
                    matches.add(new BillHeader(id, rs.getString(2), rs.getLong(3),
                            money(dec(rs.getString(4))), paidOf(c, id), rs.getString(5), rs.getString(6)));
                }
            }
            return matches;
        } catch (SQLException e) {
            throw new RuntimeException("Could not find bill", e);
        }
    }

    /** Items on a bill with the quantity already returned. */
    public List<BilledItem> billedItems(String billId) {
        try (Connection c = Database.get()) {
            return billedItems(c, billId);
        } catch (SQLException e) {
            throw new RuntimeException("Could not load bill items", e);
        }
    }

    /**
     * Saves a customer return in one transaction: stock goes UP, the value is first adjusted against the
     * bill's unpaid balance (customer due reduces) and the remainder is a cash refund.
     *
     * @param qtyByProduct product id -> quantity being returned
     */
    public SalesReturnResult salesReturn(String billId, Map<String, BigDecimal> qtyByProduct, String note) {
        Map<String, BigDecimal> wanted = new LinkedHashMap<>();
        if (qtyByProduct != null) {
            qtyByProduct.forEach((k, v) -> { if (v != null && v.signum() > 0) wanted.put(k, v); });
        }
        if (wanted.isEmpty()) throw new IllegalArgumentException("Enter a return quantity for at least one item.");

        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                long now = System.currentTimeMillis();
                String retId = UUID.randomUUID().toString();

                // Serialize returns for the same invoice. This prevents two counters from
                // accepting the same remaining quantity at the same time.
                try (PreparedStatement lockBill = c.prepareStatement(
                        "SELECT id FROM bill WHERE id = ? FOR UPDATE")) {
                    lockBill.setString(1, billId);
                    try (ResultSet locked = lockBill.executeQuery()) {
                        if (!locked.next()) throw new IllegalArgumentException("Bill not found.");
                    }
                }

                List<Object[]> lines = new ArrayList<>();   // {BilledItem, qty, value}
                BigDecimal total = BigDecimal.ZERO;
                for (BilledItem it : billedItems(c, billId)) {
                    BigDecimal qty = wanted.get(it.productId());
                    if (qty == null) continue;
                    if (qty.compareTo(it.remaining()) > 0) {
                        throw new IllegalArgumentException("Cannot return more than purchased for " + it.name()
                                + " (balance " + it.remaining().stripTrailingZeros().toPlainString() + ").");
                    }
                    BigDecimal value = money(qty.multiply(it.unitValue()));
                    total = total.add(value);
                    lines.add(new Object[]{it, qty, value});
                }
                if (lines.size() != wanted.size()) {
                    throw new IllegalArgumentException("A selected item is not on this bill.");
                }

                BigDecimal billTotal = BigDecimal.ZERO;
                String customerId = null;
                try (PreparedStatement ps = c.prepareStatement(
                        "SELECT COALESCE(b.grand_total,'0'), bc.customer_id FROM bill b "
                                + "LEFT JOIN acct_bill_customer bc ON bc.bill_id = b.id WHERE b.id = ?")) {
                    ps.setString(1, billId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Bill not found.");
                        billTotal = money(dec(rs.getString(1)));
                        customerId = rs.getString(2);
                    }
                }

                BigDecimal balance = billTotal.subtract(paidOf(c, billId)).max(BigDecimal.ZERO);
                BigDecimal adjusted = total.min(balance);
                BigDecimal refunded = total.subtract(adjusted);

                int next = 1;
                try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM acct_sales_return")) {
                    if (rs.next()) next = rs.getInt(1) + 1;
                }
                String returnNo = String.format("SR-%06d", next);

                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO acct_sales_return(id,return_no,bill_id,customer_id,total,adjusted,refunded,note,created_at) VALUES(?,?,?,?,?,?,?,?,?)")) {
                    ps.setString(1, retId);
                    ps.setString(2, returnNo);
                    ps.setString(3, billId);
                    ps.setString(4, customerId);
                    ps.setString(5, total.toPlainString());
                    ps.setString(6, adjusted.toPlainString());
                    ps.setString(7, refunded.toPlainString());
                    ps.setString(8, note == null ? "" : note.trim());
                    ps.setLong(9, now);
                    ps.executeUpdate();
                }

                try (PreparedStatement psItem = c.prepareStatement(
                        "INSERT INTO acct_sales_return_item(id,return_id,product_id,product_name,qty,rate,line_total) VALUES(?,?,?,?,?,?,?)")) {
                    for (Object[] l : lines) {
                        BilledItem it = (BilledItem) l[0];
                        BigDecimal qty = (BigDecimal) l[1];
                        psItem.setString(1, UUID.randomUUID().toString());
                        psItem.setString(2, retId);
                        psItem.setString(3, it.productId());
                        psItem.setString(4, it.name());
                        psItem.setString(5, qty.toPlainString());
                        psItem.setString(6, it.unitValue().toPlainString());
                        psItem.setString(7, ((BigDecimal) l[2]).toPlainString());
                        psItem.executeUpdate();

                        adjustStock(c, it.productId(), it.name(), qty, "SALE_RETURN", retId, now);   // stock UP
                    }
                }

                if (adjusted.signum() > 0) {
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO payment(id,bill_id,mode,amount) VALUES(?,?,?,?)")) {
                        ps.setString(1, UUID.randomUUID().toString());
                        ps.setString(2, billId);
                        ps.setString(3, "RETURN");
                        ps.setString(4, adjusted.toPlainString());
                        ps.executeUpdate();
                    }
                }

                c.commit();
                return new SalesReturnResult(returnNo, total, adjusted, refunded);
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not save customer return", e);
        }
    }

    // =====================================================================
    //  SUPPLIER RETURN
    // =====================================================================

    /** Saves a supplier return in one transaction: stock goes DOWN (cannot go below zero). */
    public SupplierReturnResult supplierReturn(String supplierId, List<SupplierLine> lines, String note) {
        if (supplierId == null || supplierId.isBlank()) throw new IllegalArgumentException("Select a supplier.");
        if (lines == null || lines.isEmpty()) throw new IllegalArgumentException("Add at least one product to return.");

        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                long now = System.currentTimeMillis();
                String retId = UUID.randomUUID().toString();

                String supplierName;
                try (PreparedStatement ps = c.prepareStatement("SELECT name FROM ledger_master WHERE id = ?")) {
                    ps.setString(1, supplierId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) throw new IllegalArgumentException("Supplier not found.");
                        supplierName = rs.getString(1);
                    }
                }

                int next = 1;
                try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM acct_supplier_return")) {
                    if (rs.next()) next = rs.getInt(1) + 1;
                }
                String returnNo = String.format("PR-%06d", next);

                BigDecimal total = BigDecimal.ZERO;
                try (PreparedStatement psItem = c.prepareStatement(
                        "INSERT INTO acct_supplier_return_item(id,return_id,product_id,product_name,qty,rate,line_total) VALUES(?,?,?,?,?,?,?)")) {
                    for (SupplierLine l : lines) {
                        if (l.qty() == null || l.qty().signum() <= 0) throw new IllegalArgumentException("Quantity must be more than 0.");
                        if (l.rate() == null || l.rate().signum() < 0) throw new IllegalArgumentException("Rate cannot be negative.");

                        String name;
                        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM product WHERE id = ?")) {
                            ps.setString(1, l.productId());
                            try (ResultSet rs = ps.executeQuery()) {
                                if (!rs.next()) throw new IllegalArgumentException("Product not found.");
                                name = rs.getString(1);
                            }
                        }

                        BigDecimal value = money(l.qty().multiply(l.rate()));
                        total = total.add(value);

                        psItem.setString(1, UUID.randomUUID().toString());
                        psItem.setString(2, retId);
                        psItem.setString(3, l.productId());
                        psItem.setString(4, name);
                        psItem.setString(5, l.qty().toPlainString());
                        psItem.setString(6, l.rate().toPlainString());
                        psItem.setString(7, value.toPlainString());
                        psItem.executeUpdate();

                        adjustStock(c, l.productId(), name, l.qty().negate(), "PURCHASE_RETURN", retId, now);   // stock DOWN
                    }
                }

                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO acct_supplier_return(id,return_no,supplier_id,supplier_name,total,note,created_at) VALUES(?,?,?,?,?,?,?)")) {
                    ps.setString(1, retId);
                    ps.setString(2, returnNo);
                    ps.setString(3, supplierId);
                    ps.setString(4, supplierName);
                    ps.setString(5, money(total).toPlainString());
                    ps.setString(6, note == null ? "" : note.trim());
                    ps.setLong(7, now);
                    ps.executeUpdate();
                }

                c.commit();
                return new SupplierReturnResult(returnNo, money(total));
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not save supplier return", e);
        }
    }

    // =====================================================================
    //  INTERNALS
    // =====================================================================

    private BigDecimal paidOf(Connection c, String billId) throws SQLException {
        BigDecimal sum = BigDecimal.ZERO;
        try (PreparedStatement ps = c.prepareStatement("SELECT amount FROM payment WHERE bill_id = ?")) {
            ps.setString(1, billId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) sum = sum.add(dec(rs.getString(1)));
            }
        }
        return money(sum);
    }

    private List<BilledItem> billedItems(Connection c, String billId) throws SQLException {
        Map<String, BigDecimal[]> grouped = new LinkedHashMap<>();   // {qty, lineTotal}
        Map<String, String> names = new HashMap<>();
        Map<String, String> units = new HashMap<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT bi.product_id, bi.product_name, bi.qty, bi.line_total, bi.pack_size, COALESCE(p.unit,'PCS') "
                        + "FROM bill_item bi LEFT JOIN product p ON p.id = bi.product_id "
                        + "WHERE bi.bill_id = ? ORDER BY bi.seq")) {
            ps.setString(1, billId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String pid = rs.getString(1);
                    names.putIfAbsent(pid, rs.getString(2).replaceAll(" \\(Box of [0-9.]+\\)$", ""));
                    units.putIfAbsent(pid, rs.getString(6));
                    BigDecimal[] g = grouped.computeIfAbsent(pid, k -> new BigDecimal[]{BigDecimal.ZERO, BigDecimal.ZERO});
                    g[0] = g[0].add(dec(rs.getString(3)).multiply(dec(rs.getString(5))));   // in Nos
                    g[1] = g[1].add(dec(rs.getString(4)));
                }
            }
        }

        Map<String, BigDecimal> returned = new HashMap<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT i.product_id, i.qty FROM acct_sales_return_item i "
                        + "JOIN acct_sales_return r ON r.id = i.return_id WHERE r.bill_id = ?")) {
            ps.setString(1, billId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) returned.merge(rs.getString(1), dec(rs.getString(2)), BigDecimal::add);
            }
        }

        // refund what the customer really paid per item: spread bill discount / tax over the lines
        BigDecimal lines = BigDecimal.ZERO;
        for (BigDecimal[] g : grouped.values()) lines = lines.add(g[1]);
        BigDecimal charged = lines;
        try (PreparedStatement ps = c.prepareStatement("SELECT grand_total FROM bill WHERE id = ?")) {
            ps.setString(1, billId);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) charged = dec(rs.getString(1));
            }
        }
        if (lines.signum() > 0) {
            for (BigDecimal[] g : grouped.values()) {
                g[1] = g[1].multiply(charged).divide(lines, 6, RoundingMode.HALF_UP);
            }
        }

        List<BilledItem> list = new ArrayList<>();
        for (Map.Entry<String, BigDecimal[]> e : grouped.entrySet()) {
            BigDecimal qty = e.getValue()[0];
            BigDecimal unit = qty.signum() == 0 ? BigDecimal.ZERO
                    : e.getValue()[1].divide(qty, 6, RoundingMode.HALF_UP);
            list.add(new BilledItem(e.getKey(), names.get(e.getKey()), units.getOrDefault(e.getKey(), "PCS"), qty,
                    returned.getOrDefault(e.getKey(), BigDecimal.ZERO), unit));
        }
        return list;
    }

    /** delta > 0 adds stock, delta < 0 removes stock. Also writes a stock_movement row. */
    private void adjustStock(Connection c, String productId, String name, BigDecimal delta,
                             String type, String refId, long now) throws SQLException {
        BigDecimal current = BigDecimal.ZERO;
        try (PreparedStatement ps = c.prepareStatement("SELECT stock FROM product WHERE id = ? FOR UPDATE")) {
            ps.setString(1, productId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new IllegalArgumentException("Product not found: " + name);
                current = dec(rs.getString(1));
            }
        }
        BigDecimal updated = current.add(delta);
        if (updated.signum() < 0) {
            throw new IllegalArgumentException("Not enough stock to return " + name + " (in stock: "
                    + current.stripTrailingZeros().toPlainString() + ").");
        }
        try (PreparedStatement ps = c.prepareStatement("UPDATE product SET stock = ?, updated_at = ? WHERE id = ?")) {
            ps.setString(1, updated.toPlainString());
            ps.setLong(2, now);
            ps.setString(3, productId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO stock_movement(id,product_id,type,qty,ref_id,created_at) VALUES(?,?,?,?,?,?)")) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, productId);
            ps.setString(3, type);
            ps.setString(4, delta.toPlainString());
            ps.setString(5, refId);
            ps.setLong(6, now);
            ps.executeUpdate();
        }
    }
}