package com.pos.db;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.*;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.UUID;

/**
 * MySQL database access for Prixo Billing.
 *
 * - Connection settings come from {@link DbConfig} (~/.storepos/db.properties).
 * - The database is created automatically on first run (createDatabaseIfNotExist).
 * - A small built-in connection pool keeps the app fast: callers still use
 *   try (Connection c = Database.get()) { ... } and close() returns it to the pool.
 */
public final class Database {

    /** Table options used for every table: InnoDB + full Unicode (Tamil, emoji, ₹). */
    public static final String TABLE_OPTS = " ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci";

    private static volatile DbConfig config = DbConfig.load();

    private static final int MAX_IDLE = 6;
    private static final Deque<Connection> IDLE = new ArrayDeque<>();

    static {
        // Connector/J registers itself, but be explicit for older class loaders / shaded jars.
        for (String driver : new String[]{"com.mysql.cj.jdbc.Driver", "org.mariadb.jdbc.Driver"}) {
            try {
                Class.forName(driver);
                break;
            } catch (ClassNotFoundException ignored) {
                // try the next one
            }
        }
    }

    private Database() {
    }

    public static DbConfig config() {
        return config;
    }

    /** Switch to new settings (e.g. after the DB settings dialog). Closes pooled connections. */
    public static synchronized void reconfigure(DbConfig newConfig) {
        config = newConfig;
        closePool();
    }

    public static synchronized void closePool() {
        while (!IDLE.isEmpty()) {
            try {
                IDLE.pop().close();
            } catch (SQLException ignored) {
                // closing anyway
            }
        }
    }

    // =====================================
    // DATABASE CONNECTION
    // =====================================
    public static Connection get() throws SQLException {
        Connection raw = null;
        synchronized (Database.class) {
            while (!IDLE.isEmpty()) {
                Connection candidate = IDLE.pop();
                try {
                    if (!candidate.isClosed() && candidate.isValid(2)) {
                        raw = candidate;
                        break;
                    }
                } catch (SQLException ignored) {
                    // drop it
                }
                try {
                    candidate.close();
                } catch (SQLException ignored) {
                    // already broken
                }
            }
        }
        if (raw == null) raw = openPhysical(config);
        return pooled(raw);
    }

    /** Opens a brand new (non-pooled) connection with the given settings. Used to test settings. */
    public static Connection openPhysical(DbConfig cfg) throws SQLException {
        Connection c = DriverManager.getConnection(cfg.jdbcUrl(), cfg.user(), cfg.password());
        try (Statement s = c.createStatement()) {
            s.execute("SET NAMES utf8mb4 COLLATE utf8mb4_unicode_ci");
            // Same behaviour as before: allow SQLite-style GROUP BY, stay strict on bad data.
            s.execute("SET SESSION sql_mode = 'STRICT_TRANS_TABLES,NO_ZERO_IN_DATE,NO_ZERO_DATE,"
                    + "ERROR_FOR_DIVISION_BY_ZERO,NO_ENGINE_SUBSTITUTION'");
            // Dates in reports follow this computer's local time (India: +05:30).
            s.execute("SET time_zone = '" + localOffset() + "'");
        }
        return c;
    }

    private static String localOffset() {
        ZoneOffset off = ZoneId.systemDefault().getRules().getOffset(Instant.now());
        String id = off.getId();
        return "Z".equals(id) ? "+00:00" : id;
    }

    private static Connection pooled(Connection raw) {
        InvocationHandler h = new InvocationHandler() {
            private boolean closed;

            @Override
            public Object invoke(Object proxy, java.lang.reflect.Method m, Object[] args) throws Throwable {
                String name = m.getName();
                if ("close".equals(name)) {
                    if (!closed) {
                        closed = true;
                        release(raw);
                    }
                    return null;
                }
                if ("isClosed".equals(name)) return closed || raw.isClosed();
                if ("unwrap".equals(name) && args != null && ((Class<?>) args[0]).isInstance(raw)) return raw;
                if ("equals".equals(name)) return proxy == args[0];
                if ("hashCode".equals(name)) return System.identityHashCode(proxy);
                if (closed) throw new SQLException("Connection is closed");
                try {
                    return m.invoke(raw, args);
                } catch (InvocationTargetException e) {
                    throw e.getCause();
                }
            }
        };
        return (Connection) Proxy.newProxyInstance(Database.class.getClassLoader(), new Class<?>[]{Connection.class}, h);
    }

    private static void release(Connection raw) {
        try {
            if (raw.isClosed()) return;
            if (!raw.getAutoCommit()) {
                raw.rollback();          // anything not committed is discarded, like SQLite did
                raw.setAutoCommit(true);
            }
            synchronized (Database.class) {
                if (IDLE.size() < MAX_IDLE) {
                    IDLE.push(raw);
                    return;
                }
            }
            raw.close();
        } catch (SQLException e) {
            try {
                raw.close();
            } catch (SQLException ignored) {
                // nothing more to do
            }
        }
    }

    /** Quick check used at start-up and by the settings dialog. Returns null when OK, else the error text. */
    public static String testConnection(DbConfig cfg) {
        try (Connection c = openPhysical(cfg); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT VERSION()")) {
            rs.next();
            return null;
        } catch (SQLException e) {
            return e.getMessage();
        }
    }

    /** Current time according to the MySQL server (one clock for every billing counter). */
    public static long serverTimeMillis() {
        try (Connection c = get(); Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT UNIX_TIMESTAMP(NOW(3))")) {
            if (rs.next()) return Math.round(rs.getDouble(1) * 1000d);
        } catch (SQLException ignored) {
            // fall back to the local clock
        }
        return System.currentTimeMillis();
    }

    // =====================================
    // DATABASE INITIALIZATION
    // =====================================
    public static void init() {

        try (Connection c = get(); Statement s = c.createStatement()) {

            // =====================================
            // PRODUCT
            // =====================================
            s.execute("""
                CREATE TABLE IF NOT EXISTS product (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    name VARCHAR(255) NOT NULL,
                    barcode VARCHAR(100) UNIQUE,
                    sale_price VARCHAR(40) NOT NULL,
                    tax_percent VARCHAR(40) NOT NULL DEFAULT '0',
                    stock VARCHAR(40) NOT NULL DEFAULT '0',
                    active TINYINT NOT NULL DEFAULT 1,
                    updated_at BIGINT NOT NULL,
                    item_code VARCHAR(100) UNIQUE,
                    group_id VARCHAR(64),
                    brand_id VARCHAR(64),
                    section_id VARCHAR(64),
                    rack_id VARCHAR(64),
                    unit VARCHAR(30) DEFAULT 'PCS',
                    hsn_code VARCHAR(30),
                    purchase_price VARCHAR(40) DEFAULT '0',
                    mrp VARCHAR(40) DEFAULT '0',
                    wholesale_price VARCHAR(40) DEFAULT '0',
                    min_stock VARCHAR(40) DEFAULT '0',
                    expiry_applicable TINYINT NOT NULL DEFAULT 0
                )""" + TABLE_OPTS);
            ensureIndex(c, "product", "idx_product_name", "name", false);

            // =====================================
            // INVENTORY MASTER TABLES
            // =====================================
            for (String t : new String[]{"item_group", "brand", "section", "rack"}) {
                s.execute("CREATE TABLE IF NOT EXISTS " + t + " ("
                        + " id VARCHAR(64) NOT NULL PRIMARY KEY,"
                        + " code VARCHAR(50) UNIQUE,"
                        + " name VARCHAR(255) NOT NULL UNIQUE,"
                        + " active TINYINT NOT NULL DEFAULT 1,"
                        + " created_at BIGINT NOT NULL)" + TABLE_OPTS);
            }
            s.execute("""
                CREATE TABLE IF NOT EXISTS tax_master (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    code VARCHAR(50) UNIQUE,
                    name VARCHAR(255) NOT NULL UNIQUE,
                    rate VARCHAR(40) NOT NULL DEFAULT '0',
                    active TINYINT NOT NULL DEFAULT 1,
                    created_at BIGINT NOT NULL
                )""" + TABLE_OPTS);

            // =====================================
            // BILL / INVOICE
            // =====================================
            s.execute("""
                CREATE TABLE IF NOT EXISTS bill (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    bill_no VARCHAR(50) NOT NULL UNIQUE,
                    cashier VARCHAR(150),
                    subtotal VARCHAR(40),
                    discount VARCHAR(40),
                    tax_total VARCHAR(40),
                    round_off VARCHAR(40),
                    grand_total VARCHAR(40),
                    status VARCHAR(30) NOT NULL DEFAULT 'COMPLETED',
                    created_at BIGINT NOT NULL,
                    customer_name VARCHAR(255),
                    customer_phone VARCHAR(30),
                    customer_address TEXT,
                    customer_gstin VARCHAR(30),
                    source_type VARCHAR(30) NOT NULL DEFAULT 'DIRECT',
                    source_dc_id VARCHAR(64)
                )""" + TABLE_OPTS);

            // seq keeps the order in which lines were added (SQLite used rowid for this)
            s.execute("""
                CREATE TABLE IF NOT EXISTS bill_item (
                    seq BIGINT NOT NULL AUTO_INCREMENT UNIQUE,
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    bill_id VARCHAR(64) NOT NULL,
                    product_id VARCHAR(64) NOT NULL,
                    product_name VARCHAR(255) NOT NULL,
                    qty VARCHAR(40),
                    rate VARCHAR(40),
                    discount VARCHAR(40),
                    tax_percent VARCHAR(40),
                    line_total VARCHAR(40),
                    CONSTRAINT fk_bill_item_bill FOREIGN KEY (bill_id) REFERENCES bill(id)
                )""" + TABLE_OPTS);

            s.execute("""
                CREATE TABLE IF NOT EXISTS payment (
                    seq BIGINT NOT NULL AUTO_INCREMENT UNIQUE,
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    bill_id VARCHAR(64) NOT NULL,
                    mode VARCHAR(30) NOT NULL,
                    amount VARCHAR(40) NOT NULL,
                    CONSTRAINT fk_payment_bill FOREIGN KEY (bill_id) REFERENCES bill(id)
                )""" + TABLE_OPTS);

            ensureIndex(c, "bill", "idx_bill_created_at", "created_at", false);
            ensureIndex(c, "bill", "idx_bill_status", "status", false);
            ensureIndex(c, "bill", "idx_bill_source_dc", "source_dc_id", false);
            ensureIndex(c, "bill", "idx_bill_customer", "customer_name", false);

            // =====================================
            // STOCK MOVEMENT
            // =====================================
            s.execute("""
                CREATE TABLE IF NOT EXISTS stock_movement (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    product_id VARCHAR(64) NOT NULL,
                    type VARCHAR(40) NOT NULL,
                    qty VARCHAR(40) NOT NULL,
                    ref_id VARCHAR(64),
                    created_at BIGINT NOT NULL
                )""" + TABLE_OPTS);
            ensureIndex(c, "stock_movement", "idx_stock_product", "product_id", false);
            ensureIndex(c, "stock_movement", "idx_stock_reference", "ref_id", false);
            ensureIndex(c, "stock_movement", "idx_stock_created_at", "created_at", false);
            ensureIndex(c, "stock_movement", "idx_stock_type", "type", false);

            // =====================================
            // DELIVERY CHALLAN
            // =====================================
            s.execute("""
                CREATE TABLE IF NOT EXISTS delivery_challan (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    dc_no VARCHAR(50) NOT NULL UNIQUE,
                    customer_name VARCHAR(255) NOT NULL DEFAULT '',
                    customer_phone VARCHAR(30),
                    customer_gstin VARCHAR(30),
                    delivery_address TEXT,
                    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
                    subtotal VARCHAR(40) NOT NULL DEFAULT '0',
                    discount VARCHAR(40) NOT NULL DEFAULT '0',
                    tax_total VARCHAR(40) NOT NULL DEFAULT '0',
                    grand_total VARCHAR(40) NOT NULL DEFAULT '0',
                    notes TEXT,
                    created_by VARCHAR(150),
                    created_at BIGINT NOT NULL DEFAULT 0,
                    dispatched_at BIGINT,
                    delivered_at BIGINT,
                    cancelled_at BIGINT,
                    invoice_id VARCHAR(64) UNIQUE,
                    CONSTRAINT fk_dc_bill FOREIGN KEY (invoice_id) REFERENCES bill(id)
                )""" + TABLE_OPTS);

            s.execute("""
                CREATE TABLE IF NOT EXISTS delivery_challan_item (
                    seq BIGINT NOT NULL AUTO_INCREMENT UNIQUE,
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    dc_id VARCHAR(64) NOT NULL,
                    product_id VARCHAR(64) NOT NULL,
                    product_name VARCHAR(255) NOT NULL,
                    qty VARCHAR(40) NOT NULL DEFAULT '0',
                    rate VARCHAR(40) NOT NULL DEFAULT '0',
                    discount VARCHAR(40) NOT NULL DEFAULT '0',
                    tax_percent VARCHAR(40) NOT NULL DEFAULT '0',
                    line_total VARCHAR(40) NOT NULL DEFAULT '0',
                    created_at BIGINT NOT NULL DEFAULT 0,
                    CONSTRAINT fk_dc_item_dc FOREIGN KEY (dc_id)
                        REFERENCES delivery_challan(id) ON DELETE CASCADE
                )""" + TABLE_OPTS);

            ensureIndex(c, "delivery_challan", "idx_dc_created_at", "created_at", false);
            ensureIndex(c, "delivery_challan", "idx_dc_status", "status", false);
            ensureIndex(c, "delivery_challan", "idx_dc_customer", "customer_name", false);
            ensureIndex(c, "delivery_challan_item", "idx_dc_item_product", "product_id", false);

            // Running numbers for documents (DC numbers etc.)
            s.execute("""
                CREATE TABLE IF NOT EXISTS document_sequence (
                    document_type VARCHAR(50) NOT NULL PRIMARY KEY,
                    last_number BIGINT NOT NULL DEFAULT 0
                )""" + TABLE_OPTS);

            // =====================================
            // HOLD / RESUME BILL
            // =====================================
            s.execute("""
                CREATE TABLE IF NOT EXISTS held_bill (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    label VARCHAR(255) NOT NULL,
                    discount VARCHAR(40) NOT NULL DEFAULT '0',
                    created_at BIGINT NOT NULL
                )""" + TABLE_OPTS);

            s.execute("""
                CREATE TABLE IF NOT EXISTS held_bill_item (
                    seq BIGINT NOT NULL AUTO_INCREMENT UNIQUE,
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    held_id VARCHAR(64) NOT NULL,
                    product_id VARCHAR(64) NOT NULL,
                    qty VARCHAR(40) NOT NULL,
                    discount VARCHAR(40) NOT NULL DEFAULT '0',
                    CONSTRAINT fk_held_item FOREIGN KEY (held_id)
                        REFERENCES held_bill(id) ON DELETE CASCADE
                )""" + TABLE_OPTS);

            // =====================================
            // SUPPLIER
            // =====================================
            s.execute("""
                CREATE TABLE IF NOT EXISTS supplier (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    name VARCHAR(255) NOT NULL,
                    phone VARCHAR(30),
                    email VARCHAR(150),
                    address TEXT,
                    gstin VARCHAR(30),
                    active TINYINT NOT NULL DEFAULT 1,
                    created_at BIGINT NOT NULL,
                    ledger_id VARCHAR(64) UNIQUE
                )""" + TABLE_OPTS);
            ensureIndex(c, "supplier", "idx_supplier_name", "name", false);

            // =====================================
            // PURCHASE ORDER
            // =====================================
            s.execute("""
                CREATE TABLE IF NOT EXISTS purchase_order (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    po_no VARCHAR(50) NOT NULL UNIQUE,
                    supplier_id VARCHAR(64) NOT NULL,
                    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT',
                    subtotal VARCHAR(40) NOT NULL DEFAULT '0',
                    notes TEXT,
                    created_by VARCHAR(150),
                    created_at BIGINT NOT NULL,
                    received_at BIGINT,
                    CONSTRAINT fk_po_supplier FOREIGN KEY (supplier_id) REFERENCES supplier(id)
                )""" + TABLE_OPTS);

            s.execute("""
                CREATE TABLE IF NOT EXISTS purchase_order_item (
                    seq BIGINT NOT NULL AUTO_INCREMENT UNIQUE,
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    purchase_order_id VARCHAR(64) NOT NULL,
                    product_id VARCHAR(64) NOT NULL,
                    product_name VARCHAR(255) NOT NULL,
                    qty VARCHAR(40) NOT NULL,
                    unit_cost VARCHAR(40) NOT NULL,
                    line_total VARCHAR(40) NOT NULL,
                    received_qty VARCHAR(40) NOT NULL DEFAULT '0',
                    CONSTRAINT fk_poi_po FOREIGN KEY (purchase_order_id)
                        REFERENCES purchase_order(id) ON DELETE CASCADE,
                    CONSTRAINT fk_poi_product FOREIGN KEY (product_id) REFERENCES product(id)
                )""" + TABLE_OPTS);

            // =====================================
            // GOODS RECEIPT
            // =====================================
            s.execute("""
                CREATE TABLE IF NOT EXISTS goods_receipt (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    grn_no VARCHAR(50) NOT NULL UNIQUE,
                    purchase_order_id VARCHAR(64) NOT NULL,
                    supplier_id VARCHAR(64) NOT NULL,
                    supplier_invoice_no VARCHAR(100),
                    supplier_invoice_date VARCHAR(30) NOT NULL,
                    notes TEXT,
                    received_by VARCHAR(150),
                    received_at BIGINT NOT NULL,
                    total VARCHAR(40) NOT NULL DEFAULT '0',
                    CONSTRAINT fk_grn_po FOREIGN KEY (purchase_order_id) REFERENCES purchase_order(id),
                    CONSTRAINT fk_grn_supplier FOREIGN KEY (supplier_id) REFERENCES supplier(id)
                )""" + TABLE_OPTS);

            s.execute("""
                CREATE TABLE IF NOT EXISTS goods_receipt_item (
                    seq BIGINT NOT NULL AUTO_INCREMENT UNIQUE,
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    goods_receipt_id VARCHAR(64) NOT NULL,
                    purchase_order_item_id VARCHAR(64) NOT NULL,
                    product_id VARCHAR(64) NOT NULL,
                    product_name VARCHAR(255) NOT NULL,
                    received_qty VARCHAR(40) NOT NULL,
                    unit_cost VARCHAR(40) NOT NULL,
                    line_total VARCHAR(40) NOT NULL,
                    CONSTRAINT fk_gri_grn FOREIGN KEY (goods_receipt_id)
                        REFERENCES goods_receipt(id) ON DELETE CASCADE,
                    CONSTRAINT fk_gri_poi FOREIGN KEY (purchase_order_item_id) REFERENCES purchase_order_item(id),
                    CONSTRAINT fk_gri_product FOREIGN KEY (product_id) REFERENCES product(id)
                )""" + TABLE_OPTS);

            // =====================================
            // LEDGER GROUP / LEDGER MASTER
            // =====================================
            s.execute("""
                CREATE TABLE IF NOT EXISTS ledger_group (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    code VARCHAR(50) NOT NULL UNIQUE,
                    name VARCHAR(255) NOT NULL UNIQUE,
                    nature VARCHAR(30) NOT NULL,
                    active TINYINT NOT NULL DEFAULT 1,
                    created_at BIGINT NOT NULL
                )""" + TABLE_OPTS);

            s.execute("""
                CREATE TABLE IF NOT EXISTS ledger_master (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    ledger_code VARCHAR(50) NOT NULL UNIQUE,
                    name VARCHAR(255) NOT NULL,
                    group_id VARCHAR(64) NOT NULL,
                    phone VARCHAR(30),
                    email VARCHAR(150),
                    address TEXT,
                    gstin VARCHAR(30),
                    opening_balance VARCHAR(40) NOT NULL DEFAULT '0',
                    balance_type VARCHAR(20) NOT NULL DEFAULT 'DEBIT',
                    credit_limit VARCHAR(40) NOT NULL DEFAULT '0',
                    active TINYINT NOT NULL DEFAULT 1,
                    created_at BIGINT NOT NULL,
                    updated_at BIGINT NOT NULL,
                    CONSTRAINT fk_ledger_group FOREIGN KEY (group_id) REFERENCES ledger_group(id)
                )""" + TABLE_OPTS);
            ensureIndex(c, "ledger_master", "idx_ledger_name", "name", false);

            // =====================================
            // SHOP / BUSINESS PROFILE
            // =====================================
            s.execute("""
                CREATE TABLE IF NOT EXISTS shop_profile (
                    id INT NOT NULL PRIMARY KEY CHECK (id = 1),
                    shop_name VARCHAR(255) NOT NULL DEFAULT '',
                    business_type VARCHAR(50) NOT NULL DEFAULT 'GENERAL_RETAIL',
                    address_line1 VARCHAR(255) DEFAULT '',
                    address_line2 VARCHAR(255) DEFAULT '',
                    city VARCHAR(100) DEFAULT '',
                    state VARCHAR(100) DEFAULT '',
                    pin_code VARCHAR(20) DEFAULT '',
                    phone VARCHAR(50) DEFAULT '',
                    email VARCHAR(150) DEFAULT '',
                    gstin VARCHAR(30) DEFAULT '',
                    state_code VARCHAR(10) DEFAULT '',
                    footer_message VARCHAR(500) DEFAULT 'Thank you for your business!',
                    updated_at BIGINT NOT NULL DEFAULT 0
                )""" + TABLE_OPTS);

            s.execute("""
                INSERT IGNORE INTO shop_profile
                (id, shop_name, footer_message, updated_at)
                VALUES (1, '', 'Thank you for your business!', 0)
            """);

            // =====================================
            // SALES RETURN (register tables)
            // =====================================
            s.execute("""
                CREATE TABLE IF NOT EXISTS sales_return (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    return_no VARCHAR(50) NOT NULL UNIQUE,
                    original_bill_id VARCHAR(64) NOT NULL,
                    original_bill_no VARCHAR(50) NOT NULL,
                    customer_name VARCHAR(255),
                    customer_phone VARCHAR(30),
                    reason VARCHAR(500) NOT NULL DEFAULT '',
                    refund_method VARCHAR(30) NOT NULL,
                    refund_amount VARCHAR(40) NOT NULL DEFAULT '0',
                    status VARCHAR(30) NOT NULL DEFAULT 'COMPLETED',
                    notes TEXT,
                    created_by VARCHAR(150),
                    created_at BIGINT NOT NULL,
                    CONSTRAINT fk_sr_bill FOREIGN KEY (original_bill_id) REFERENCES bill(id)
                )""" + TABLE_OPTS);

            s.execute("""
                CREATE TABLE IF NOT EXISTS sales_return_item (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    return_id VARCHAR(64) NOT NULL,
                    original_bill_item_id VARCHAR(64) NOT NULL,
                    product_id VARCHAR(64) NOT NULL,
                    product_name VARCHAR(255) NOT NULL,
                    sold_qty VARCHAR(40) NOT NULL DEFAULT '0',
                    return_qty VARCHAR(40) NOT NULL DEFAULT '0',
                    rate VARCHAR(40) NOT NULL DEFAULT '0',
                    discount VARCHAR(40) NOT NULL DEFAULT '0',
                    tax_percent VARCHAR(40) NOT NULL DEFAULT '0',
                    refund_amount VARCHAR(40) NOT NULL DEFAULT '0',
                    item_condition VARCHAR(20) NOT NULL CHECK (item_condition IN ('GOOD', 'DAMAGED')),
                    stock_action VARCHAR(20) NOT NULL CHECK (stock_action IN ('RESTOCK', 'DAMAGED')),
                    created_at BIGINT NOT NULL,
                    CONSTRAINT fk_sri_return FOREIGN KEY (return_id) REFERENCES sales_return(id) ON DELETE CASCADE,
                    CONSTRAINT fk_sri_bill_item FOREIGN KEY (original_bill_item_id) REFERENCES bill_item(id),
                    CONSTRAINT fk_sri_product FOREIGN KEY (product_id) REFERENCES product(id)
                )""" + TABLE_OPTS);

            s.execute("""
                CREATE TABLE IF NOT EXISTS damaged_stock (
                    id VARCHAR(64) NOT NULL PRIMARY KEY,
                    return_id VARCHAR(64) NOT NULL,
                    return_item_id VARCHAR(64) NOT NULL UNIQUE,
                    product_id VARCHAR(64) NOT NULL,
                    product_name VARCHAR(255) NOT NULL,
                    quantity VARCHAR(40) NOT NULL DEFAULT '0',
                    reason VARCHAR(500) NOT NULL DEFAULT '',
                    status VARCHAR(30) NOT NULL DEFAULT 'DAMAGED',
                    created_at BIGINT NOT NULL,
                    CONSTRAINT fk_ds_return FOREIGN KEY (return_id) REFERENCES sales_return(id),
                    CONSTRAINT fk_ds_return_item FOREIGN KEY (return_item_id) REFERENCES sales_return_item(id),
                    CONSTRAINT fk_ds_product FOREIGN KEY (product_id) REFERENCES product(id)
                )""" + TABLE_OPTS);

            ensureIndex(c, "sales_return", "idx_sales_return_created_at", "created_at", false);
            ensureIndex(c, "damaged_stock", "idx_damaged_stock_created_at", "created_at", false);

            // =====================================
            // SEED DATA
            // =====================================
            // Box / Nos selling
            ensureColumn(c, "product", "pcs_per_box", "VARCHAR(40) NOT NULL DEFAULT '0'");
            ensureColumn(c, "product", "box_price", "VARCHAR(40) NOT NULL DEFAULT '0'");
            ensureColumn(c, "bill_item", "pack_size", "VARCHAR(40) NOT NULL DEFAULT '1'");
            ensureColumn(c, "held_bill_item", "is_box", "TINYINT NOT NULL DEFAULT 0");

            for (String col : new String[]{"group_id", "brand_id", "section_id", "rack_id"}) {
                ensureColumn(c, "product", col, "VARCHAR(64)");
            }

            seedLedgerGroups(c);
            seedIfEmpty(c);

        } catch (SQLException e) {
            throw new RuntimeException("Database init failed: " + e.getMessage(), e);
        }
    }

    // =====================================
    // SCHEMA HELPERS (MySQL)
    // =====================================

    /** Adds a column if it is missing (for future upgrades). */
    public static void ensureColumn(Connection c, String table, String column, String definition) throws SQLException {
        if (!columnExists(c, table, column)) {
            try (Statement st = c.createStatement()) {
                st.execute("ALTER TABLE " + table + " ADD COLUMN " + column + " " + definition);
            }
        }
    }

    public static boolean columnExists(Connection c, String table, String column) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT 1 FROM information_schema.COLUMNS "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND COLUMN_NAME = ?")) {
            ps.setString(1, table);
            ps.setString(2, column);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        }
    }

    /** MySQL has no CREATE INDEX IF NOT EXISTS, so check information_schema first. */
    public static void ensureIndex(Connection c, String table, String index, String columns, boolean unique)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT 1 FROM information_schema.STATISTICS "
                + "WHERE TABLE_SCHEMA = DATABASE() AND TABLE_NAME = ? AND INDEX_NAME = ? LIMIT 1")) {
            ps.setString(1, table);
            ps.setString(2, index);
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) return;
            }
        }
        try (Statement st = c.createStatement()) {
            st.execute("CREATE " + (unique ? "UNIQUE " : "") + "INDEX " + index + " ON " + table + "(" + columns + ")");
        }
    }

    // =====================================
    // DEFAULT LEDGER GROUPS
    // =====================================
    private static void seedLedgerGroups(Connection c) throws SQLException {

        String sql = """
            INSERT IGNORE INTO ledger_group
            (id, code, name, nature, active, created_at)
            VALUES (?, ?, ?, ?, 1, ?)
        """;

        String[][] groups = {
            {"G001", "DEBTORS", "Sundry Debtors", "ASSET"},
            {"G002", "CREDITORS", "Sundry Creditors", "LIABILITY"},
            {"G003", "CASH", "Cash-in-Hand", "ASSET"},
            {"G004", "BANK", "Bank Accounts", "ASSET"},
            {"G005", "SALES", "Sales Accounts", "INCOME"},
            {"G006", "PURCHASE", "Purchase Accounts", "EXPENSE"},
            {"G007", "DIRECT_EXP", "Direct Expenses", "EXPENSE"},
            {"G008", "INDIRECT_EXP", "Indirect Expenses", "EXPENSE"},
            {"G009", "DIRECT_INC", "Direct Incomes", "INCOME"},
            {"G010", "INDIRECT_INC", "Indirect Incomes", "INCOME"},
            {"G011", "TAX", "Duties and Taxes", "LIABILITY"},
            {"G012", "CAPITAL", "Capital Account", "EQUITY"},
            {"G013", "FIXED_ASSET", "Fixed Assets", "ASSET"}
        };

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (String[] group : groups) {
                ps.setString(1, group[0]);
                ps.setString(2, group[1]);
                ps.setString(3, group[2]);
                ps.setString(4, group[3]);
                ps.setLong(5, System.currentTimeMillis());
                ps.executeUpdate();
            }
        }
    }

    // =====================================
    // SAMPLE PRODUCTS
    // =====================================
    private static void seedIfEmpty(Connection c) throws SQLException {

        try (Statement s = c.createStatement(); ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM product")) {
            if (rs.next() && rs.getInt(1) > 0) {
                return;
            }
        }

        String[][] sample = {
            {"Rice 1kg", "1001", "62.00", "5", "100"},
            {"Sugar 1kg", "1002", "45.00", "5", "80"},
            {"Milk 500ml", "1003", "28.00", "0", "60"},
            {"Biscuit Pack", "1004", "10.00", "12", "200"},
            {"Soap", "1005", "35.00", "18", "50"}
        };

        String sql = """
            INSERT INTO product
            (id, name, barcode, sale_price, tax_percent, stock, updated_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
        """;

        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (String[] r : sample) {
                ps.setString(1, UUID.randomUUID().toString());
                ps.setString(2, r[0]);
                ps.setString(3, r[1]);
                ps.setString(4, r[2]);
                ps.setString(5, r[3]);
                ps.setString(6, r[4]);
                ps.setLong(7, System.currentTimeMillis());
                ps.executeUpdate();
            }
        }
    }
}
