
package com.pos.db;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.*;
import java.util.UUID;

public final class Database {

    private static final String URL;

    static {
        try {
            Path dir = Path.of(
                System.getProperty("user.home"),
                ".storepos"
            );

            Files.createDirectories(dir);

            URL = "jdbc:sqlite:" + dir.resolve("pos.db");

        } catch (IOException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private Database() {
    }

    // =====================================
    // DATABASE CONNECTION
    // =====================================

    public static Connection get() throws SQLException {

        Connection c = DriverManager.getConnection(URL);

        try (Statement s = c.createStatement()) {
            s.execute("PRAGMA foreign_keys = ON");
            s.execute("PRAGMA journal_mode = WAL");
            s.execute("PRAGMA busy_timeout = 5000");
        }

        return c;
    }

    // =====================================
    // DATABASE INITIALIZATION
    // =====================================

    public static void init() {

        try (Connection c = get();
             Statement s = c.createStatement()) {

            // =====================================
            // PRODUCT
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS product (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    barcode TEXT UNIQUE,
                    sale_price TEXT NOT NULL,
                    tax_percent TEXT NOT NULL DEFAULT '0',
                    stock TEXT NOT NULL DEFAULT '0',
                    active INTEGER NOT NULL DEFAULT 1,
                    updated_at INTEGER NOT NULL
                )
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_product_name
                ON product(name)
            """);

            // =====================================
            // INVENTORY MASTER TABLES
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS item_group (
                    id TEXT PRIMARY KEY,
                    code TEXT UNIQUE,
                    name TEXT NOT NULL UNIQUE,
                    active INTEGER NOT NULL DEFAULT 1,
                    created_at INTEGER NOT NULL
                )
            """);

            s.execute("""
                CREATE TABLE IF NOT EXISTS brand (
                    id TEXT PRIMARY KEY,
                    code TEXT UNIQUE,
                    name TEXT NOT NULL UNIQUE,
                    active INTEGER NOT NULL DEFAULT 1,
                    created_at INTEGER NOT NULL
                )
            """);

            s.execute("""
                CREATE TABLE IF NOT EXISTS section (
                    id TEXT PRIMARY KEY,
                    code TEXT UNIQUE,
                    name TEXT NOT NULL UNIQUE,
                    active INTEGER NOT NULL DEFAULT 1,
                    created_at INTEGER NOT NULL
                )
            """);

            s.execute("""
                CREATE TABLE IF NOT EXISTS rack (
                    id TEXT PRIMARY KEY,
                    code TEXT UNIQUE,
                    name TEXT NOT NULL UNIQUE,
                    active INTEGER NOT NULL DEFAULT 1,
                    created_at INTEGER NOT NULL
                )
            """);

            s.execute("""
                CREATE TABLE IF NOT EXISTS tax_master (
                    id TEXT PRIMARY KEY,
                    code TEXT UNIQUE,
                    name TEXT NOT NULL UNIQUE,
                    rate TEXT NOT NULL DEFAULT '0',
                    active INTEGER NOT NULL DEFAULT 1,
                    created_at INTEGER NOT NULL
                )
            """);

            // =====================================
            // BILL / INVOICE
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS bill (
                    id TEXT PRIMARY KEY,
                    bill_no TEXT NOT NULL UNIQUE,
                    cashier TEXT,
                    subtotal TEXT,
                    discount TEXT,
                    tax_total TEXT,
                    round_off TEXT,
                    grand_total TEXT,
                    status TEXT NOT NULL DEFAULT 'COMPLETED',
                    created_at INTEGER NOT NULL
                )
            """);

            // Existing bill migration

            ensureColumn(c, "bill", "customer_name", "TEXT");
            ensureColumn(c, "bill", "customer_phone", "TEXT");
            ensureColumn(c, "bill", "customer_address", "TEXT");
            ensureColumn(c, "bill", "customer_gstin", "TEXT");

            ensureColumn(
                c, "bill", "source_type",
                "TEXT NOT NULL DEFAULT 'DIRECT'"
            );

            ensureColumn(c, "bill", "source_dc_id", "TEXT");

            s.execute("""
                CREATE TABLE IF NOT EXISTS bill_item (
                    id TEXT PRIMARY KEY,
                    bill_id TEXT NOT NULL
                        REFERENCES bill(id),
                    product_id TEXT NOT NULL,
                    product_name TEXT NOT NULL,
                    qty TEXT,
                    rate TEXT,
                    discount TEXT,
                    tax_percent TEXT,
                    line_total TEXT
                )
            """);

            s.execute("""
                CREATE TABLE IF NOT EXISTS payment (
                    id TEXT PRIMARY KEY,
                    bill_id TEXT NOT NULL
                        REFERENCES bill(id),
                    mode TEXT NOT NULL,
                    amount TEXT NOT NULL
                )
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_bill_created_at
                ON bill(created_at)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_bill_status
                ON bill(status)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_bill_source_dc
                ON bill(source_dc_id)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_bill_customer
                ON bill(customer_name)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_bill_item_bill
                ON bill_item(bill_id)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_payment_bill
                ON payment(bill_id)
            """);

            // =====================================
            // STOCK MOVEMENT
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS stock_movement (
                    id TEXT PRIMARY KEY,
                    product_id TEXT NOT NULL,
                    type TEXT NOT NULL,
                    qty TEXT NOT NULL,
                    ref_id TEXT,
                    created_at INTEGER NOT NULL
                )
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_stock_product
                ON stock_movement(product_id)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_stock_reference
                ON stock_movement(ref_id)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_stock_created_at
                ON stock_movement(created_at)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_stock_type
                ON stock_movement(type)
            """);

            // =====================================
            // DELIVERY CHALLAN MASTER
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS delivery_challan (
                    id TEXT PRIMARY KEY,
                    dc_no TEXT NOT NULL UNIQUE,

                    customer_name TEXT NOT NULL DEFAULT '',
                    customer_phone TEXT,
                    customer_address TEXT,
                    customer_gstin TEXT,

                    status TEXT NOT NULL DEFAULT 'DRAFT',

                    subtotal TEXT NOT NULL DEFAULT '0',
                    discount TEXT NOT NULL DEFAULT '0',
                    tax_total TEXT NOT NULL DEFAULT '0',
                    grand_total TEXT NOT NULL DEFAULT '0',

                    notes TEXT,
                    created_by TEXT,

                    created_at INTEGER NOT NULL DEFAULT 0,
                    dispatched_at INTEGER,
                    delivered_at INTEGER,
                    cancelled_at INTEGER,

                    converted_bill_id TEXT
                        REFERENCES bill(id)
                )
            """);

            // =====================================
            // DELIVERY CHALLAN MIGRATION
            // =====================================
            // Existing DC table irundhaalum
            // missing columns automatic-ah add aagum.

            ensureColumn(
                c, "delivery_challan", "dc_no",
                "TEXT"
            );

            ensureColumn(
                c, "delivery_challan", "customer_name",
                "TEXT NOT NULL DEFAULT ''"
            );

            ensureColumn(
                c, "delivery_challan", "customer_phone", "TEXT"
            );

            ensureColumn(
                c, "delivery_challan", "customer_address", "TEXT"
            );

            ensureColumn(
                c, "delivery_challan", "customer_gstin", "TEXT"
            );

            ensureColumn(
                c, "delivery_challan", "status",
                "TEXT NOT NULL DEFAULT 'DRAFT'"
            );

            ensureColumn(
                c, "delivery_challan", "subtotal",
                "TEXT NOT NULL DEFAULT '0'"
            );

            ensureColumn(
                c, "delivery_challan", "discount",
                "TEXT NOT NULL DEFAULT '0'"
            );

            ensureColumn(
                c, "delivery_challan", "tax_total",
                "TEXT NOT NULL DEFAULT '0'"
            );

            ensureColumn(
                c, "delivery_challan", "grand_total",
                "TEXT NOT NULL DEFAULT '0'"
            );

            ensureColumn(
                c, "delivery_challan", "notes", "TEXT"
            );

            ensureColumn(
                c, "delivery_challan", "created_by", "TEXT"
            );

            ensureColumn(
                c, "delivery_challan", "created_at",
                "INTEGER NOT NULL DEFAULT 0"
            );

            ensureColumn(
                c, "delivery_challan", "dispatched_at", "INTEGER"
            );

            ensureColumn(
                c, "delivery_challan", "delivered_at", "INTEGER"
            );

            ensureColumn(
                c, "delivery_challan", "cancelled_at", "INTEGER"
            );

            // THIS FIXES YOUR CURRENT ERROR

            ensureColumn(
                c, "delivery_challan", "converted_bill_id", "TEXT"
            );

            // =====================================
            // DELIVERY CHALLAN ITEMS
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS delivery_challan_item (
                    id TEXT PRIMARY KEY,

                    dc_id TEXT NOT NULL
                        REFERENCES delivery_challan(id)
                        ON DELETE CASCADE,

                    product_id TEXT NOT NULL,
                    product_name TEXT NOT NULL,

                    qty TEXT NOT NULL DEFAULT '0',
                    rate TEXT NOT NULL DEFAULT '0',
                    discount TEXT NOT NULL DEFAULT '0',
                    tax_percent TEXT NOT NULL DEFAULT '0',
                    line_total TEXT NOT NULL DEFAULT '0'
                )
            """);

            // Existing DC item table migration

            ensureColumn(
                c, "delivery_challan_item", "dc_id", "TEXT"
            );

            ensureColumn(
                c, "delivery_challan_item", "product_id", "TEXT"
            );

            ensureColumn(
                c, "delivery_challan_item", "product_name",
                "TEXT NOT NULL DEFAULT ''"
            );

            ensureColumn(
                c, "delivery_challan_item", "qty",
                "TEXT NOT NULL DEFAULT '0'"
            );

            ensureColumn(
                c, "delivery_challan_item", "rate",
                "TEXT NOT NULL DEFAULT '0'"
            );

            ensureColumn(
                c, "delivery_challan_item", "discount",
                "TEXT NOT NULL DEFAULT '0'"
            );

            ensureColumn(
                c, "delivery_challan_item", "tax_percent",
                "TEXT NOT NULL DEFAULT '0'"
            );

            ensureColumn(
                c, "delivery_challan_item", "line_total",
                "TEXT NOT NULL DEFAULT '0'"
            );

            // =====================================
            // DELIVERY CHALLAN INDEXES
            // =====================================

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_dc_created_at
                ON delivery_challan(created_at)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_dc_status
                ON delivery_challan(status)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_dc_customer
                ON delivery_challan(customer_name)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_dc_item_dc
                ON delivery_challan_item(dc_id)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_dc_item_product
                ON delivery_challan_item(product_id)
            """);

            s.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS idx_dc_converted_bill
                ON delivery_challan(converted_bill_id)
                WHERE converted_bill_id IS NOT NULL
            """);

            // =====================================
            // HOLD / RESUME BILL
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS held_bill (
                    id TEXT PRIMARY KEY,
                    label TEXT NOT NULL,
                    discount TEXT NOT NULL DEFAULT '0',
                    created_at INTEGER NOT NULL
                )
            """);

            s.execute("""
                CREATE TABLE IF NOT EXISTS held_bill_item (
                    id TEXT PRIMARY KEY,
                    held_id TEXT NOT NULL
                        REFERENCES held_bill(id)
                        ON DELETE CASCADE,
                    product_id TEXT NOT NULL,
                    qty TEXT NOT NULL,
                    discount TEXT NOT NULL DEFAULT '0'
                )
            """);

            // =====================================
            // SUPPLIER
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS supplier (
                    id TEXT PRIMARY KEY,
                    name TEXT NOT NULL,
                    phone TEXT,
                    email TEXT,
                    address TEXT,
                    gstin TEXT,
                    active INTEGER NOT NULL DEFAULT 1,
                    created_at INTEGER NOT NULL
                )
            """);

            ensureColumn(
                c, "supplier", "ledger_id", "TEXT"
            );

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_supplier_name
                ON supplier(name)
            """);

            s.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS idx_supplier_ledger_id
                ON supplier(ledger_id)
                WHERE ledger_id IS NOT NULL
            """);

            // =====================================
            // PURCHASE ORDER
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS purchase_order (
                    id TEXT PRIMARY KEY,
                    po_no TEXT NOT NULL UNIQUE,
                    supplier_id TEXT NOT NULL
                        REFERENCES supplier(id),
                    status TEXT NOT NULL DEFAULT 'DRAFT',
                    subtotal TEXT NOT NULL DEFAULT '0',
                    notes TEXT,
                    created_by TEXT,
                    created_at INTEGER NOT NULL,
                    received_at INTEGER
                )
            """);

            s.execute("""
                CREATE TABLE IF NOT EXISTS purchase_order_item (
                    id TEXT PRIMARY KEY,
                    purchase_order_id TEXT NOT NULL
                        REFERENCES purchase_order(id)
                        ON DELETE CASCADE,
                    product_id TEXT NOT NULL
                        REFERENCES product(id),
                    product_name TEXT NOT NULL,
                    qty TEXT NOT NULL,
                    unit_cost TEXT NOT NULL,
                    line_total TEXT NOT NULL,
                    received_qty TEXT NOT NULL DEFAULT '0'
                )
            """);

            ensureColumn(
                c, "purchase_order_item",
                "received_qty",
                "TEXT NOT NULL DEFAULT '0'"
            );

            // =====================================
            // GOODS RECEIPT
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS goods_receipt (
                    id TEXT PRIMARY KEY,
                    grn_no TEXT NOT NULL UNIQUE,
                    purchase_order_id TEXT NOT NULL
                        REFERENCES purchase_order(id),
                    supplier_id TEXT NOT NULL
                        REFERENCES supplier(id),
                    supplier_invoice_no TEXT,
                    supplier_invoice_date TEXT NOT NULL,
                    notes TEXT,
                    received_by TEXT,
                    received_at INTEGER NOT NULL,
                    total TEXT NOT NULL DEFAULT '0'
                )
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_goods_receipt_po
                ON goods_receipt(purchase_order_id)
            """);

            s.execute("""
                CREATE TABLE IF NOT EXISTS goods_receipt_item (
                    id TEXT PRIMARY KEY,
                    goods_receipt_id TEXT NOT NULL
                        REFERENCES goods_receipt(id)
                        ON DELETE CASCADE,
                    purchase_order_item_id TEXT NOT NULL
                        REFERENCES purchase_order_item(id),
                    product_id TEXT NOT NULL
                        REFERENCES product(id),
                    product_name TEXT NOT NULL,
                    received_qty TEXT NOT NULL,
                    unit_cost TEXT NOT NULL,
                    line_total TEXT NOT NULL
                )
            """);

            // =====================================
            // ITEM MASTER MIGRATION
            // =====================================

            ensureColumn(c, "product", "item_code", "TEXT");
            ensureColumn(c, "product", "group_id", "TEXT");
            ensureColumn(c, "product", "brand_id", "TEXT");
            ensureColumn(c, "product", "section_id", "TEXT");
            ensureColumn(c, "product", "rack_id", "TEXT");
            ensureColumn(c, "product", "unit", "TEXT DEFAULT 'PCS'");
            try (Statement st = c.createStatement()) {
    st.executeUpdate("""
        UPDATE product
        SET unit = 'PCS'
        WHERE unit IS NULL OR TRIM(unit) = ''
    """);
}
            ensureColumn(c, "product", "hsn_code", "TEXT");
            ensureColumn(c, "product", "purchase_price", "TEXT DEFAULT '0'");
            ensureColumn(c, "product", "mrp", "TEXT DEFAULT '0'");
            ensureColumn(c, "product", "wholesale_price", "TEXT DEFAULT '0'");
            ensureColumn(c, "product", "min_stock", "TEXT DEFAULT '0'");

            ensureColumn(
                c,
                "product",
                "expiry_applicable",
                "INTEGER NOT NULL DEFAULT 0"
            );

            s.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS idx_product_item_code
                ON product(item_code)
                WHERE item_code IS NOT NULL
            """);

            // =====================================
            // LEDGER GROUP
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS ledger_group (
                    id TEXT PRIMARY KEY,
                    code TEXT NOT NULL UNIQUE,
                    name TEXT NOT NULL UNIQUE,
                    nature TEXT NOT NULL,
                    active INTEGER NOT NULL DEFAULT 1,
                    created_at INTEGER NOT NULL
                )
            """);

            // =====================================
            // LEDGER MASTER
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS ledger_master (
                    id TEXT PRIMARY KEY,
                    ledger_code TEXT NOT NULL UNIQUE,
                    name TEXT NOT NULL,
                    group_id TEXT NOT NULL
                        REFERENCES ledger_group(id),
                    phone TEXT,
                    email TEXT,
                    address TEXT,
                    gstin TEXT,
                    opening_balance TEXT NOT NULL DEFAULT '0',
                    balance_type TEXT NOT NULL DEFAULT 'DEBIT',
                    credit_limit TEXT NOT NULL DEFAULT '0',
                    active INTEGER NOT NULL DEFAULT 1,
                    created_at INTEGER NOT NULL,
                    updated_at INTEGER NOT NULL
                )
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_ledger_name
                ON ledger_master(name)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_ledger_group
                ON ledger_master(group_id)
            """);

            // =====================================
            // SHOP / BUSINESS PROFILE
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS shop_profile (
                    id INTEGER PRIMARY KEY CHECK (id = 1),
                    shop_name TEXT NOT NULL DEFAULT '',
                    
                    address_line1 TEXT DEFAULT '',
                    address_line2 TEXT DEFAULT '',
                    city TEXT DEFAULT '',
                    state TEXT DEFAULT '',
                    pin_code TEXT DEFAULT '',
                    phone TEXT DEFAULT '',
                    email TEXT DEFAULT '',
                    gstin TEXT DEFAULT '',
                    state_code TEXT DEFAULT '',
                    footer_message TEXT DEFAULT 'Thank you for your business!',
                    updated_at INTEGER NOT NULL DEFAULT 0
                )
            """);

            s.execute("""
                INSERT OR IGNORE INTO shop_profile
                (id, shop_name, footer_message, updated_at)
                VALUES (1, '', 'Thank you for your business!', 0)
            """);

            // =====================================
            // SALES RETURN MASTER
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS sales_return (
                    id TEXT PRIMARY KEY,
                    return_no TEXT NOT NULL UNIQUE,
                    original_bill_id TEXT NOT NULL REFERENCES bill(id),
                    original_bill_no TEXT NOT NULL,
                    customer_name TEXT,
                    customer_phone TEXT,
                    reason TEXT NOT NULL DEFAULT '',
                    refund_method TEXT NOT NULL,
                    refund_amount TEXT NOT NULL DEFAULT '0',
                    status TEXT NOT NULL DEFAULT 'COMPLETED',
                    notes TEXT,
                    created_by TEXT,
                    created_at INTEGER NOT NULL
                )
            """);

            // =====================================
            // SALES RETURN ITEMS
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS sales_return_item (
                    id TEXT PRIMARY KEY,
                    return_id TEXT NOT NULL
                        REFERENCES sales_return(id) ON DELETE CASCADE,
                    original_bill_item_id TEXT NOT NULL
                        REFERENCES bill_item(id),
                    product_id TEXT NOT NULL REFERENCES product(id),
                    product_name TEXT NOT NULL,
                    sold_qty TEXT NOT NULL DEFAULT '0',
                    return_qty TEXT NOT NULL DEFAULT '0',
                    rate TEXT NOT NULL DEFAULT '0',
                    discount TEXT NOT NULL DEFAULT '0',
                    tax_percent TEXT NOT NULL DEFAULT '0',
                    refund_amount TEXT NOT NULL DEFAULT '0',
                    item_condition TEXT NOT NULL
                        CHECK (item_condition IN ('GOOD', 'DAMAGED')),
                    stock_action TEXT NOT NULL
                        CHECK (stock_action IN ('RESTOCK', 'DAMAGED')),
                    created_at INTEGER NOT NULL
                )
            """);

            // =====================================
            // DAMAGED STOCK REGISTER
            // =====================================

            s.execute("""
                CREATE TABLE IF NOT EXISTS damaged_stock (
                    id TEXT PRIMARY KEY,
                    return_id TEXT NOT NULL REFERENCES sales_return(id),
                    return_item_id TEXT NOT NULL UNIQUE
                        REFERENCES sales_return_item(id),
                    product_id TEXT NOT NULL REFERENCES product(id),
                    product_name TEXT NOT NULL,
                    quantity TEXT NOT NULL DEFAULT '0',
                    reason TEXT NOT NULL DEFAULT '',
                    status TEXT NOT NULL DEFAULT 'DAMAGED',
                    created_at INTEGER NOT NULL
                )
            """);

            // =====================================
            // SALES RETURN INDEXES
            // =====================================

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_sales_return_bill
                ON sales_return(original_bill_id)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_sales_return_created_at
                ON sales_return(created_at)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_sales_return_item_return
                ON sales_return_item(return_id)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_sales_return_item_bill_item
                ON sales_return_item(original_bill_item_id)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_damaged_stock_product
                ON damaged_stock(product_id)
            """);

            s.execute("""
                CREATE INDEX IF NOT EXISTS idx_damaged_stock_created_at
                ON damaged_stock(created_at)
            """);

            // =====================================
            // SEED DATA
            // =====================================

            seedLedgerGroups(c);
            seedIfEmpty(c);

        } catch (SQLException e) {

            throw new RuntimeException(
                "Database init failed",
                e
            );
        }
    }

    // =====================================
    // AUTOMATIC COLUMN MIGRATION
    // =====================================

    private static void ensureColumn(
        Connection c,
        String table,
        String column,
        String definition
    ) throws SQLException {

        boolean found = false;

        try (Statement st = c.createStatement();
             ResultSet rs = st.executeQuery(
                 "PRAGMA table_info(" + table + ")"
             )) {

            while (rs.next()) {

                if (column.equalsIgnoreCase(
                    rs.getString("name")
                )) {
                    found = true;
                    break;
                }
            }
        }

        if (!found) {

            try (Statement st = c.createStatement()) {

                st.execute(
                    "ALTER TABLE " + table +
                    " ADD COLUMN " + column + " " + definition
                );
            }
        }
    }
    

    // =====================================
    // DEFAULT LEDGER GROUPS
    // =====================================

    private static void seedLedgerGroups(
        Connection c
    ) throws SQLException {

        String sql = """
            INSERT OR IGNORE INTO ledger_group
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

    private static void seedIfEmpty(
        Connection c
    ) throws SQLException {

        try (Statement s = c.createStatement();
             ResultSet rs = s.executeQuery(
                 "SELECT COUNT(*) FROM product"
             )) {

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
