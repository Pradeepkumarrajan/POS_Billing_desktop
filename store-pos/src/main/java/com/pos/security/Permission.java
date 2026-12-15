package com.pos.security;

import java.util.EnumSet;
import java.util.Set;

/** Everything an admin can allow or block for a user. Admins always have all of them. */
public enum Permission {
    DASHBOARD_FIGURES("Dashboard", "See sales, purchase and stock figures"),
    SALES_BILLING("Sales", "Use Sales Billing"),
    BILL_DISCOUNT("Sales", "Give bill discount", SALES_BILLING),
    INVOICE_REPORTS("Sales", "View Invoice Reports"),
    SALES_RETURNS("Sales", "Process customer sales returns"),
    PRODUCTS("Inventory", "Manage Products"),
    INVENTORY_MASTERS("Inventory", "Manage Inventory Masters"),
    PURCHASES("Purchases", "Manage Purchases"),
    SUPPLIERS("Purchases", "Manage Suppliers"),
    LEDGERS("Accounts", "Manage Ledgers"),
    CUSTOMERS("Accounts", "Manage Customers"),
    ACCOUNTS_VIEW("Accounts", "View customer balances and statements"),
    ACCOUNTS_RECEIVE("Accounts", "Receive customer payments", ACCOUNTS_VIEW),
    DELIVERY_CHALLAN("Delivery", "Create Delivery Challan"),
    DC_REGISTER("Delivery", "View DC Register"),
    REPORTS("Reports", "Open Reports & Analytics"),
    EXPORT_EXCEL("Reports", "Export to Excel"),
    SHOP_SETTINGS("Settings", "Change Shop Settings");
    

    private final String group;
    private final String label;
    private final Permission requires;

    Permission(String group, String label) {
        this(group, label, null);
    }

    Permission(String group, String label, Permission requires) {
        this.group = group;
        this.label = label;
        this.requires = requires;
    }

    public String group() { return group; }
    public String label() { return label; }
    /** Another permission that must be ticked for this one to work (or null). */
    public Permission requires() { return requires; }

    public static Set<Permission> cashierPreset() {
        return EnumSet.of(SALES_BILLING);
    }

    public static Set<Permission> managerPreset() {
        return EnumSet.of(DASHBOARD_FIGURES, SALES_BILLING, BILL_DISCOUNT, INVOICE_REPORTS, SALES_RETURNS,
                PRODUCTS, INVENTORY_MASTERS, PURCHASES, SUPPLIERS, CUSTOMERS,
                ACCOUNTS_VIEW, ACCOUNTS_RECEIVE, DELIVERY_CHALLAN, DC_REGISTER, REPORTS, EXPORT_EXCEL);
    }
}