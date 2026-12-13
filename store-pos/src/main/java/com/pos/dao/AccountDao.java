package com.pos.dao;

import com.pos.db.Database;
import com.pos.model.Ledger;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.*;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.*;

/** Customer credit accounts: dues, receipts (payments received later), statements and dashboard figures. */
public class AccountDao {

    // ---------- records ----------
    public record BillDue(String billId, String billNo, long createdAt,
                          BigDecimal total, BigDecimal paid, BigDecimal balance) {}

    public record Receipt(String id, String receiptNo, String customerId, BigDecimal amount,
                          String mode, String note, long createdAt) {}

    public record RecentReceipt(String receiptNo, String customerName, BigDecimal amount,
                                String mode, long createdAt) {}

    /** due > 0 : customer owes us.  due < 0 : customer has advance with us. */
    public record Account(Ledger ledger, BigDecimal opening, BigDecimal openingPaid, BigDecimal billed,
                          BigDecimal billBalance, BigDecimal advance, BigDecimal received,
                          BigDecimal due, int receiptCount, long lastReceiptAt) {}

    public record Stats(BigDecimal receivable, int dueCustomers,
                        BigDecimal collectedToday, int receiptsToday,
                        BigDecimal customerReturnsToday, int customerReturnCount,
                        BigDecimal supplierReturnsToday, int supplierReturnCount) {}

    private record Sum(BigDecimal total, int count) {}

    // ---------- helpers ----------
    static BigDecimal dec(String s) {
        try {
            return s == null || s.isBlank() ? BigDecimal.ZERO : new BigDecimal(s.trim());
        } catch (NumberFormatException e) {
            return BigDecimal.ZERO;
        }
    }

    static BigDecimal money(BigDecimal v) {
        return (v == null ? BigDecimal.ZERO : v).setScale(2, RoundingMode.HALF_UP);
    }

    private static long startOfToday() {
        return LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    // ---------- schema ----------
    private static volatile boolean ready;

    /** Creates the account / return tables (all prefixed acct_) if they do not exist yet. Safe to call many times. */
    public static void ensureSchema() {
        if (ready) return;
        synchronized (AccountDao.class) {
            if (ready) return;
            final String T = Database.TABLE_OPTS;
            String[] ddl = {
                "CREATE TABLE IF NOT EXISTS acct_bill_customer(bill_id VARCHAR(64) NOT NULL PRIMARY KEY, customer_id VARCHAR(64) NOT NULL)" + T,
                "INDEX acct_bill_customer idx_acct_bill_customer_cust customer_id",

                "CREATE TABLE IF NOT EXISTS acct_customer_receipt(seq BIGINT NOT NULL AUTO_INCREMENT UNIQUE, id VARCHAR(64) NOT NULL PRIMARY KEY, receipt_no VARCHAR(50) NOT NULL, "
                    + "customer_id VARCHAR(64) NOT NULL, amount VARCHAR(40) NOT NULL, mode VARCHAR(30) NOT NULL, note TEXT, created_at BIGINT NOT NULL)" + T,
                "INDEX acct_customer_receipt idx_acct_receipt_cust customer_id",

                "CREATE TABLE IF NOT EXISTS acct_receipt_allocation(seq BIGINT NOT NULL AUTO_INCREMENT UNIQUE, id VARCHAR(64) NOT NULL PRIMARY KEY, receipt_id VARCHAR(64) NOT NULL, "
                    + "target_type VARCHAR(30) NOT NULL, bill_id VARCHAR(64), amount VARCHAR(40) NOT NULL, created_at BIGINT NOT NULL)" + T,
                "INDEX acct_receipt_allocation idx_acct_alloc_receipt receipt_id",

                "CREATE TABLE IF NOT EXISTS acct_sales_return(id VARCHAR(64) NOT NULL PRIMARY KEY, return_no VARCHAR(50) NOT NULL, bill_id VARCHAR(64) NOT NULL, "
                    + "customer_id VARCHAR(64), total VARCHAR(40) NOT NULL, adjusted VARCHAR(40) NOT NULL, refunded VARCHAR(40) NOT NULL, note TEXT, created_at BIGINT NOT NULL)" + T,
                "INDEX acct_sales_return idx_acct_sret_bill bill_id",

                "CREATE TABLE IF NOT EXISTS acct_sales_return_item(seq BIGINT NOT NULL AUTO_INCREMENT UNIQUE, id VARCHAR(64) NOT NULL PRIMARY KEY, return_id VARCHAR(64) NOT NULL, product_id VARCHAR(64) NOT NULL, "
                    + "product_name VARCHAR(255), qty VARCHAR(40) NOT NULL, rate VARCHAR(40) NOT NULL, line_total VARCHAR(40) NOT NULL)" + T,
                "INDEX acct_sales_return_item idx_acct_sretitem_ret return_id",

                "CREATE TABLE IF NOT EXISTS acct_supplier_return(id VARCHAR(64) NOT NULL PRIMARY KEY, return_no VARCHAR(50) NOT NULL, supplier_id VARCHAR(64) NOT NULL, "
                    + "supplier_name VARCHAR(255), total VARCHAR(40) NOT NULL, note TEXT, created_at BIGINT NOT NULL)" + T,

                "CREATE TABLE IF NOT EXISTS acct_supplier_return_item(seq BIGINT NOT NULL AUTO_INCREMENT UNIQUE, id VARCHAR(64) NOT NULL PRIMARY KEY, return_id VARCHAR(64) NOT NULL, product_id VARCHAR(64) NOT NULL, "
                    + "product_name VARCHAR(255), qty VARCHAR(40) NOT NULL, rate VARCHAR(40) NOT NULL, line_total VARCHAR(40) NOT NULL)" + T
            };
            try (Connection c = Database.get(); Statement s = c.createStatement()) {
                for (String d : ddl) {
                    if (d.startsWith("INDEX ")) {
                        String[] p = d.split(" ");
                        Database.ensureIndex(c, p[1], p[2], p[3], false);
                    } else {
                        s.execute(d);
                    }
                }
                ready = true;
            } catch (SQLException e) {
                throw new RuntimeException("Could not prepare account tables", e);
            }
        }
    }

    public AccountDao() {
        ensureSchema();
    }

    // =====================================================================
    //  ACCOUNTS
    // =====================================================================

    /** All active customers with their running due. */
    public List<Account> accounts(String keyword, boolean onlyDue) {
        try (Connection c = Database.get()) {
            List<Account> list = new ArrayList<>();
            for (Ledger l : new LedgerDao().searchByGroupCode("DEBTORS", keyword)) {
                Account a = compute(c, l);
                if (!onlyDue || a.due().signum() > 0) list.add(a);
            }
            return list;
        } catch (SQLException e) {
            throw new RuntimeException("Could not load customer accounts", e);
        }
    }

    public Account account(String customerId) {
        try (Connection c = Database.get()) {
            for (Ledger l : new LedgerDao().searchByGroupCode("DEBTORS", "")) {
                if (l.getId().equals(customerId)) return compute(c, l);
            }
            throw new IllegalArgumentException("Customer not found.");
        } catch (SQLException e) {
            throw new RuntimeException("Could not load customer account", e);
        }
    }

    public List<Account> topDue(int limit) {
        List<Account> list = accounts("", true);
        list.sort((a, b) -> b.due().compareTo(a.due()));
        return list.size() > limit ? new ArrayList<>(list.subList(0, limit)) : list;
    }

    /** Every credit bill of the customer, oldest first. */
    public List<BillDue> bills(String customerId) {
        try (Connection c = Database.get()) {
            return billsOf(c, customerId);
        } catch (SQLException e) {
            throw new RuntimeException("Could not load customer bills", e);
        }
    }

    /** Payments received from the customer, newest first. */
    public List<Receipt> receipts(String customerId) {
        String sql = "SELECT id, receipt_no, customer_id, amount, mode, COALESCE(note,''), created_at "
                + "FROM acct_customer_receipt WHERE customer_id = ? ORDER BY created_at DESC";
        List<Receipt> list = new ArrayList<>();
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, customerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new Receipt(rs.getString(1), rs.getString(2), rs.getString(3),
                            money(dec(rs.getString(4))), rs.getString(5), rs.getString(6), rs.getLong(7)));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not load receipts", e);
        }
        return list;
    }

    public List<RecentReceipt> recentReceipts(int limit) {
        String sql = "SELECT r.receipt_no, COALESCE(l.name,'-'), r.amount, r.mode, r.created_at "
                + "FROM acct_customer_receipt r LEFT JOIN ledger_master l ON l.id = r.customer_id "
                + "ORDER BY r.created_at DESC LIMIT ?";
        List<RecentReceipt> list = new ArrayList<>();
        try (Connection c = Database.get(); PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    list.add(new RecentReceipt(rs.getString(1), rs.getString(2),
                            money(dec(rs.getString(3))), rs.getString(4), rs.getLong(5)));
                }
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not load recent receipts", e);
        }
        return list;
    }

    // =====================================================================
    //  RECEIVE PAYMENT
    // =====================================================================

    /**
     * Records a payment received from a customer and adjusts it automatically:
     * opening balance first, then the oldest unpaid bills; anything left is kept as advance.
     * Bill payments are also written to the normal payment table, so Invoice Reports show PAID / PARTIAL correctly.
     */
    public Receipt receive(String customerId, BigDecimal amount, String mode, String note) {
        if (customerId == null || customerId.isBlank()) throw new IllegalArgumentException("Select a customer.");
        if (amount == null || amount.signum() <= 0) throw new IllegalArgumentException("Enter an amount more than 0.");
        if (mode == null || mode.isBlank()) throw new IllegalArgumentException("Select a payment mode.");
        BigDecimal paying = money(amount);

        try (Connection c = Database.get()) {
            c.setAutoCommit(false);
            try {
                long now = System.currentTimeMillis();
                String receiptId = UUID.randomUUID().toString();

                int next = 1;
                try (Statement s = c.createStatement();
                     ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM acct_customer_receipt")) {
                    if (rs.next()) next = rs.getInt(1) + 1;
                }
                String receiptNo = String.format("RCT-%06d", next);

                try (PreparedStatement ps = c.prepareStatement(
                        "INSERT INTO acct_customer_receipt(id,receipt_no,customer_id,amount,mode,note,created_at) VALUES(?,?,?,?,?,?,?)")) {
                    ps.setString(1, receiptId);
                    ps.setString(2, receiptNo);
                    ps.setString(3, customerId);
                    ps.setString(4, paying.toPlainString());
                    ps.setString(5, mode);
                    ps.setString(6, note == null ? "" : note.trim());
                    ps.setLong(7, now);
                    ps.executeUpdate();
                }

                BigDecimal remaining = paying;

                // 1) opening balance
                BigDecimal openingDue = openingSigned(c, customerId)
                        .subtract(sumAlloc(c, customerId, "OPENING")).max(BigDecimal.ZERO);
                if (openingDue.signum() > 0 && remaining.signum() > 0) {
                    BigDecimal take = openingDue.min(remaining);
                    allocate(c, receiptId, "OPENING", null, take, now);
                    remaining = remaining.subtract(take);
                }

                // 2) oldest unpaid bills
                for (BillDue b : billsOf(c, customerId)) {
                    if (remaining.signum() <= 0) break;
                    if (b.balance().signum() <= 0) continue;
                    BigDecimal take = b.balance().min(remaining);

                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO payment(id,bill_id,mode,amount) VALUES(?,?,?,?)")) {
                        ps.setString(1, UUID.randomUUID().toString());
                        ps.setString(2, b.billId());
                        ps.setString(3, mode);
                        ps.setString(4, take.toPlainString());
                        ps.executeUpdate();
                    }
                    allocate(c, receiptId, "BILL", b.billId(), take, now);
                    remaining = remaining.subtract(take);
                }

                // 3) anything left stays as advance
                if (remaining.signum() > 0) {
                    allocate(c, receiptId, "ADVANCE", null, remaining, now);
                }

                c.commit();
                return new Receipt(receiptId, receiptNo, customerId, paying, mode,
                        note == null ? "" : note.trim(), now);
            } catch (SQLException | RuntimeException e) {
                c.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new RuntimeException("Could not save payment", e);
        }
    }

    // =====================================================================
    //  DASHBOARD
    // =====================================================================

    public Stats stats() {
        List<Account> all = accounts("", false);
        BigDecimal receivable = BigDecimal.ZERO;
        int dueCustomers = 0;
        for (Account a : all) {
            if (a.due().signum() > 0) {
                receivable = receivable.add(a.due());
                dueCustomers++;
            }
        }
        long since = startOfToday();
        try (Connection c = Database.get()) {
            Sum rec = sumSince(c, "acct_customer_receipt", "amount", since);
            Sum cr = sumSince(c, "acct_sales_return", "total", since);
            Sum sr = sumSince(c, "acct_supplier_return", "total", since);
            return new Stats(money(receivable), dueCustomers,
                    money(rec.total()), rec.count(),
                    money(cr.total()), cr.count(),
                    money(sr.total()), sr.count());
        } catch (SQLException e) {
            throw new RuntimeException("Could not load account statistics", e);
        }
    }

    private Sum sumSince(Connection c, String table, String column, long since) throws SQLException {
        BigDecimal total = BigDecimal.ZERO;
        int count = 0;
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT " + column + " FROM " + table + " WHERE created_at >= ?")) {
            ps.setLong(1, since);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    total = total.add(dec(rs.getString(1)));
                    count++;
                }
            }
        }
        return new Sum(total, count);
    }

    // =====================================================================
    //  INTERNALS
    // =====================================================================

    private Account compute(Connection c, Ledger l) throws SQLException {
        BigDecimal opening = l.getOpeningBalance() == null ? BigDecimal.ZERO : l.getOpeningBalance();
        if ("CREDIT".equals(l.getBalanceType())) opening = opening.negate();
        opening = money(opening);

        BigDecimal billed = BigDecimal.ZERO, billBalance = BigDecimal.ZERO;
        for (BillDue b : billsOf(c, l.getId())) {
            billed = billed.add(b.total());
            billBalance = billBalance.add(b.balance());
        }

        BigDecimal openingPaid = sumAlloc(c, l.getId(), "OPENING");
        BigDecimal advance = sumAlloc(c, l.getId(), "ADVANCE");

        BigDecimal received = BigDecimal.ZERO;
        int count = 0;
        long last = 0;
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT amount, created_at FROM acct_customer_receipt WHERE customer_id = ?")) {
            ps.setString(1, l.getId());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    received = received.add(dec(rs.getString(1)));
                    count++;
                    last = Math.max(last, rs.getLong(2));
                }
            }
        }

        BigDecimal due = opening.subtract(openingPaid).add(billBalance).subtract(advance);
        return new Account(l, opening, money(openingPaid), money(billed), money(billBalance),
                money(advance), money(received), money(due), count, last);
    }

    private List<BillDue> billsOf(Connection c, String customerId) throws SQLException {
        Map<String, BigDecimal> paid = new HashMap<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT p.bill_id, p.amount FROM payment p "
                        + "JOIN acct_bill_customer bc ON bc.bill_id = p.bill_id WHERE bc.customer_id = ?")) {
            ps.setString(1, customerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) paid.merge(rs.getString(1), dec(rs.getString(2)), BigDecimal::add);
            }
        }

        List<BillDue> list = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT b.id, b.bill_no, b.created_at, COALESCE(b.grand_total,'0') FROM bill b "
                        + "JOIN acct_bill_customer bc ON bc.bill_id = b.id WHERE bc.customer_id = ? "
                        + "ORDER BY b.created_at, b.bill_no")) {
            ps.setString(1, customerId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String id = rs.getString(1);
                    BigDecimal total = money(dec(rs.getString(4)));
                    BigDecimal p = money(paid.getOrDefault(id, BigDecimal.ZERO));
                    list.add(new BillDue(id, rs.getString(2), rs.getLong(3), total, p,
                            total.subtract(p).max(BigDecimal.ZERO)));
                }
            }
        }
        return list;
    }

    private BigDecimal sumAlloc(Connection c, String customerId, String type) throws SQLException {
        BigDecimal sum = BigDecimal.ZERO;
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT a.amount FROM acct_receipt_allocation a JOIN acct_customer_receipt r ON r.id = a.receipt_id "
                        + "WHERE r.customer_id = ? AND a.target_type = ?")) {
            ps.setString(1, customerId);
            ps.setString(2, type);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) sum = sum.add(dec(rs.getString(1)));
            }
        }
        return money(sum);
    }

    private BigDecimal openingSigned(Connection c, String customerId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT opening_balance, balance_type FROM ledger_master WHERE id = ?")) {
            ps.setString(1, customerId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) throw new IllegalArgumentException("Customer not found.");
                BigDecimal v = dec(rs.getString(1));
                return money("CREDIT".equals(rs.getString(2)) ? v.negate() : v);
            }
        }
    }

    private void allocate(Connection c, String receiptId, String type, String billId,
                          BigDecimal amount, long now) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO acct_receipt_allocation(id,receipt_id,target_type,bill_id,amount,created_at) VALUES(?,?,?,?,?,?)")) {
            ps.setString(1, UUID.randomUUID().toString());
            ps.setString(2, receiptId);
            ps.setString(3, type);
            ps.setString(4, billId);
            ps.setString(5, amount.toPlainString());
            ps.setLong(6, now);
            ps.executeUpdate();
        }
    }
}