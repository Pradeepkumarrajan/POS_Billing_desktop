
package com.pos.dao;

import com.pos.model.Product;
import com.pos.security.Permission;
import com.pos.security.UserSession;

import java.math.BigDecimal;
import java.text.NumberFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

public class BuddyEngine {

    private final ProductDao productDao = new ProductDao();
    private final AccountDao accountDao = new AccountDao();
    private final InvoiceReportDao invoiceDao = new InvoiceReportDao();

    private final NumberFormat currency =
            NumberFormat.getCurrencyInstance(new Locale("en", "IN"));

    private static final Set<String> STOP_WORDS = Set.of(
            "how", "much", "what", "is", "the", "my",
            "show", "tell", "me", "please", "find",
            "stock", "available", "quantity", "qty",
            "price", "rate", "product", "details",
            "customer", "who", "has", "highest",
            "more", "most", "due", "dues", "balance",
            "pending", "amount", "evlo", "enna",
            "irukku", "iruku", "irukka", "irukirathu",
            "ku", "oda", "yara", "yaaru", "adhigama",
            "baaki", "paaki", "kadan", "venum",
            "products", "list"
    );

    private static final Pattern INVOICE_NUMBER_PATTERN =
            Pattern.compile(
                    "(?i)\\b[A-Z0-9]+(?:[-/][A-Z0-9]+)*\\b"
            );

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd-MM-yyyy");

    public String answer(String question, UserSession user) {

        if (question == null || question.isBlank()) {
            return "Buddy! Enna help venum? 😊";
        }

        String q = question.toLowerCase(Locale.ROOT).trim();

        // =====================================================
        // INVOICE INTELLIGENCE
        // =====================================================

        if (isInvoiceQuery(q)) {

            if (!user.can(Permission.INVOICE_REPORTS)) {
                return noPermission("invoice details");
            }

            String invoiceNo = extractInvoiceNumber(q);

            if (invoiceNo == null || invoiceNo.isBlank()) {
                return "Buddy! Invoice number sollunga. 😊\n\n"
                        + "Examples:\n"
                        + "• Find invoice BR1-C1-000123\n"
                        + "• Invoice BR1-C1-000123 details\n"
                        + "• Bill BR1-C1-000123 paid ah?";
            }

            return invoiceDetails(invoiceNo);
        }
        
        
        // =====================================================
        // SMART INVENTORY ALERTS
        // =====================================================

        if (isStockAlertQuery(q)) {

            if (!user.can(Permission.PRODUCTS)) {
                return noPermission("inventory stock alerts");
            }

            if (containsAny(q,
                    "out of stock", "out-of-stock",
                    "stock illai", "stock illa",
                    "theernthu", "theerndhuduchu")) {

                return stockAlertDetails("OUT");
            }

            if (containsAny(q,
                    "low stock", "stock kammi",
                    "stock low", "minimum stock",
                    "kammiya irukku")) {

                return stockAlertDetails("LOW");
            }

            return stockAlertDetails("ALL");
        }


        // =====================================================
        // YESTERDAY SALES
        // =====================================================

        if (containsAny(q,
                "yesterday", "yesterday sales",
                "netru", "nethu", "netraiya",
                "netru sales", "nethu sales")) {

            if (!user.can(Permission.DASHBOARD_FIGURES)) {
                return noPermission("sales figures");
            }

            LocalDate yesterday = LocalDate.now().minusDays(1);

            DashboardStatsDao.PeriodStats stats =
                    new DashboardStatsDao()
                            .load(yesterday)
                            .today();

            return "📊 YESTERDAY SALES SUMMARY\n\n"
                    + "Date: " + yesterday.format(DATE_FORMAT) + "\n"
                    + "Total Sales: " + money(stats.sales()) + "\n"
                    + "Bills Generated: " + stats.billCount() + "\n"
                    + "Amount Collected: " + money(stats.paid()) + "\n\n"
                    + "Buddy! This is yesterday's sales report.";
        }

        // =====================================================
        // CUSTOMER TOP DUES
        // =====================================================

        if (containsAny(q,
                "highest due", "top due", "more due",
                "maximum due", "adhigama baaki",
                "adhigama paaki", "yaaru baaki",
                "who owes", "top customers due")) {

            if (!user.can(Permission.ACCOUNTS_VIEW)) {
                return noPermission("customer account details");
            }

            return topDueCustomers();
        }

        // =====================================================
        // SPECIFIC CUSTOMER DUE
        // =====================================================

        if (containsAny(q,
                "customer due", "customer balance",
                "customer baaki", "customer paaki",
                "evlo baaki", "evlo paaki",
                "balance irukku", "amount pending",
                "how much due", "how much balance",
                "kadan", "baaki", "paaki")) {

            if (!user.can(Permission.ACCOUNTS_VIEW)) {
                return noPermission("customer account details");
            }

            String keyword = extractKeyword(q);

            if (keyword.isBlank()) {
                return "Buddy! Customer name sollunga.\n\n"
                        + "Example:\n"
                        + "• Ravi ku evlo baaki?\n"
                        + "• Kumar customer due\n"
                        + "• Show customer balance";
            }

            return customerDue(keyword);
        }

        // =====================================================
        // PRODUCT STOCK / PRICE
        // =====================================================

        if (containsAny(q,
                "stock", "price", "rate",
                "available", "quantity", "qty",
                "product", "irukka", "irukku",
                "evlo", "vilai")) {

            if (!user.can(Permission.PRODUCTS)) {
                return noPermission("product details");
            }

            String keyword = extractKeyword(q);

            if (keyword.isBlank()) {
                return "Buddy! Product name or barcode sollunga.\n\n"
                        + "Examples:\n"
                        + "• Rice stock evlo?\n"
                        + "• Sugar price\n"
                        + "• Search 8901234567890";
            }

            return productDetails(keyword);
        }

        return null;
    }

    // =====================================================
    // INVOICE QUERY DETECTION
    // =====================================================

    private boolean isInvoiceQuery(String q) {

        return containsAny(q,
                "invoice", "bill no", "bill number",
                "bill details", "invoice details",
                "invoice status", "bill status",
                "bill paid", "invoice paid",
                "invoice balance", "bill balance",
                "find bill", "find invoice");
    }

    private String extractInvoiceNumber(String question) {

        Matcher matcher =
                INVOICE_NUMBER_PATTERN.matcher(question);

        while (matcher.find()) {

            String candidate = matcher.group().trim();

            String lower = candidate.toLowerCase(Locale.ROOT);

            if (Set.of(
                    "invoice", "invoices",
                    "bill", "bills",
                    "no", "number",
                    "details", "detail",
                    "find", "show",
                    "paid", "unpaid",
                    "partial", "status",
                    "balance", "amount",
                    "evlo", "ah", "the"
            ).contains(lower)) {
                continue;
            }

            // Numeric invoice numbers should have at least 4 digits.
            if (candidate.matches("\\d+") && candidate.length() < 4) {
                continue;
            }

            // Prefer a candidate containing at least one digit.
            if (candidate.matches(".*\\d.*")) {
                return candidate;
            }
        }

        return null;
    }

    // =====================================================
    // INVOICE DETAILS
    // =====================================================

    private String invoiceDetails(String invoiceNo) {

        InvoiceReportDao.InvoiceRow invoice =
                invoiceDao.findByInvoiceNo(invoiceNo);

        if (invoice == null) {
            return "Invoice '" + invoiceNo + "' kidaikkala buddy. 😕\n\n"
                    + "Invoice number correct-ah irukka check pannunga.";
        }

        String date = Instant.ofEpochMilli(invoice.createdAt())
                .atZone(ZoneId.systemDefault())
                .toLocalDate()
                .format(DATE_FORMAT);

        StringBuilder out = new StringBuilder();

        out.append("🧾 INVOICE DETAILS\n\n");

        out.append("Invoice No: ")
                .append(invoice.invoiceNo())
                .append("\n");

        out.append("Date: ")
                .append(date)
                .append("\n");

        out.append("Cashier: ")
                .append(valueOrDash(invoice.cashier()))
                .append("\n\n");

        out.append("👤 CUSTOMER DETAILS\n");

        out.append("Customer: ")
                .append(valueOrDash(invoice.customer()))
                .append("\n");

        out.append("Phone: ")
                .append(valueOrDash(invoice.customerPhone()))
                .append("\n\n");

        out.append("💰 BILL SUMMARY\n");

        out.append("Subtotal: ")
                .append(money(invoice.subtotal()))
                .append("\n");

        out.append("Discount: ")
                .append(money(invoice.discount()))
                .append("\n");

        out.append("Tax: ")
                .append(money(invoice.tax()))
                .append("\n");

        out.append("Grand Total: ")
                .append(money(invoice.grandTotal()))
                .append("\n\n");

        out.append("💳 PAYMENT DETAILS\n");

        out.append("Amount Paid: ")
                .append(money(invoice.paid()))
                .append("\n");

        out.append("Balance: ")
                .append(money(invoice.balance()))
                .append("\n");

        out.append("Payment Mode: ")
                .append(valueOrDash(invoice.paymentModes()))
                .append("\n");

        out.append("Payment Status: ")
                .append(invoice.status())
                .append("\n\n");

        out.append("Total Items: ")
                .append(invoice.items())
                .append("\n");

        if ("PAID".equals(invoice.status())) {
            out.append("\n✅ Payment completed. Super buddy!");
        } else if ("PARTIAL".equals(invoice.status())) {
            out.append("\n⚠️ Partial payment. Balance pending.");
        } else {
            out.append("\n🚨 Payment not received yet.");
        }

        return out.toString();
    }

    // =====================================================
    // CUSTOMER DUE
    // =====================================================

    private String customerDue(String keyword) {

        List<AccountDao.Account> accounts =
                accountDao.accounts(keyword, true);

        if (accounts.isEmpty()) {
            return "Customer '" + keyword + "' ku pending due "
                    + "kidaikkala buddy.\n\n"
                    + "Customer name spelling check pannunga.";
        }

        StringBuilder out = new StringBuilder();

        out.append("👤 CUSTOMER DUE DETAILS\n\n");

        for (AccountDao.Account account : accounts) {

            out.append("Customer: ")
                    .append(account.ledger().getName())
                    .append("\n");

            out.append("Phone: ")
                    .append(valueOrDash(account.ledger().getPhone()))
                    .append("\n");

            out.append("Total Billed: ")
                    .append(money(account.billed()))
                    .append("\n");

            out.append("Amount Received: ")
                    .append(money(account.received()))
                    .append("\n");

            out.append("Pending Due: ")
                    .append(money(account.due()))
                    .append("\n\n");
        }

        return out.toString();
    }

    private String topDueCustomers() {

        List<AccountDao.Account> accounts =
                accountDao.topDue(5);

        if (accounts.isEmpty()) {
            return "Super buddy! 🎉\n\n"
                    + "Customer pending dues edhuvum illa.";
        }

        StringBuilder out = new StringBuilder();

        out.append("🏆 TOP 5 CUSTOMERS - PENDING DUES\n\n");

        int rank = 1;

        for (AccountDao.Account account : accounts) {

            out.append(rank++)
                    .append(". ")
                    .append(account.ledger().getName())
                    .append("\n");

            out.append("   Due: ")
                    .append(money(account.due()))
                    .append("\n\n");
        }

        return out.toString();
    }

    // =====================================================
    // PRODUCT DETAILS
    // =====================================================

    private String productDetails(String keyword) {

        List<Product> products =
                productDao.search(keyword);

        if (products.isEmpty()) {
            return "Product '" + keyword + "' kidaikkala buddy.\n\n"
                    + "Product name or barcode check pannunga.";
        }

        StringBuilder out = new StringBuilder();

        out.append("📦 PRODUCT DETAILS\n\n");

        int count = 0;

        for (Product product : products) {

            if (count++ >= 10) {
                out.append("\nMore matching products available.");
                break;
            }

            out.append("Product: ")
                    .append(product.name())
                    .append("\n");

            out.append("Barcode: ")
                    .append(valueOrDash(product.barcode()))
                    .append("\n");

            out.append("Sale Price: ")
                    .append(money(product.salePrice()))
                    .append("\n");

            out.append("Available Stock: ")
                    .append(product.stock().stripTrailingZeros().toPlainString())
                    .append(" ")
                    .append(product.unit())
                    .append("\n");

            if (product.stock().signum() <= 0) {
                out.append("Status: OUT OF STOCK 🚨\n");
            } else {
                out.append("Status: IN STOCK ✅\n");
            }

            out.append("\n");
        }

        return out.toString();
    }

    // =====================================================
    // HELPERS
    // =====================================================

    private String extractKeyword(String question) {

        String cleaned = question
                .replaceAll("[^\\p{L}\\p{N}\\s]", " ")
                .toLowerCase(Locale.ROOT);

        return Arrays.stream(cleaned.split("\\s+"))
                .filter(word -> !word.isBlank())
                .filter(word -> !STOP_WORDS.contains(word))
                .collect(Collectors.joining(" "))
                .trim();
    }

    private boolean containsAny(String text, String... words) {

        for (String word : words) {
            if (text.contains(word)) {
                return true;
            }
        }

        return false;
    }

    private String money(BigDecimal amount) {

        return currency.format(
                amount == null ? BigDecimal.ZERO : amount
        );
    }

    private String valueOrDash(String value) {

        return value == null || value.isBlank() ? "-" : value;
    }

    private String noPermission(String feature) {

        return "Sorry buddy! 🔒\n\n"
                + "Your account does not have permission to view "
                + feature + ".\n"
                + "Please contact your administrator.";
    }
    
    
    // =====================================================
    // SMART INVENTORY ALERTS
    // =====================================================

    private boolean isStockAlertQuery(String q) {

        return containsAny(q,
                "low stock",
                "out of stock",
                "out-of-stock",
                "stock alert",
                "stock alerts",
                "stock kammi",
                "stock illa",
                "stock illai",
                "minimum stock",
                "inventory alert",
                "inventory alerts",
                "theernthu",
                "theerndhuduchu",
                "kammiya irukku");
    }

    private String stockAlertDetails(String type) {

        List<ProductDao.StockAlert> products;

        if ("OUT".equals(type)) {
            products = productDao.outOfStockProducts();
        } else if ("LOW".equals(type)) {
            products = productDao.lowStockProducts();
        } else {
            products = productDao.allStockAlerts();
        }

        if (products.isEmpty()) {

            if ("OUT".equals(type)) {
                return "Super buddy! 🎉\n\n"
                        + "Out-of-stock products edhuvum illa.";
            }

            if ("LOW".equals(type)) {
                return "Super buddy! 🎉\n\n"
                        + "Low-stock products edhuvum illa.";
            }

            return "Super buddy! 🎉\n\n"
                    + "Inventory stock alerts edhuvum illa.";
        }

        StringBuilder out = new StringBuilder();

        if ("OUT".equals(type)) {
            out.append("🚨 OUT OF STOCK PRODUCTS\n\n");
        } else if ("LOW".equals(type)) {
            out.append("⚠️ LOW STOCK PRODUCTS\n\n");
        } else {
            out.append("📦 INVENTORY STOCK ALERTS\n\n");
        }

        out.append("Total Products: ")
                .append(products.size())
                .append("\n\n");

        for (ProductDao.StockAlert product : products) {

            boolean outOfStock = product.stock().signum() <= 0;

            out.append("Product: ")
                    .append(product.productName())
                    .append("\n");

            out.append("Barcode: ")
                    .append(valueOrDash(product.barcode()))
                    .append("\n");

            out.append("Available: ")
                    .append(product.stock().stripTrailingZeros().toPlainString())
                    .append(" ")
                    .append(product.unit())
                    .append("\n");

            out.append("Minimum Stock: ")
                    .append(product.minStock().stripTrailingZeros().toPlainString())
                    .append(" ")
                    .append(product.unit())
                    .append("\n");

            out.append("Status: ")
                    .append(outOfStock
                            ? "OUT OF STOCK 🚨"
                            : "LOW STOCK ⚠️")
                    .append("\n\n");
        }

        return out.toString();
    }

}
