package com.pos.service;

import com.pos.dao.BillDao.SavedBill;
import com.pos.dao.ShopProfileDao;
import com.pos.model.ShopProfile;
import com.pos.model.BillItem;
import com.pos.model.Ledger;
import com.pos.service.BillCalculator.Totals;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Plain-text 40 column receipt.
 * Same formatted text can later be sent to an ESC/POS thermal printer.
 */
public final class ReceiptFormatter {

    private static final int W = 40;

    private ReceiptFormatter() {}

    private static String center(String s) {
        int pad = Math.max(0, (W - s.length()) / 2);
        return " ".repeat(pad) + s;
    }

    private static String lr(String l, String r) {
        int gap = Math.max(1, W - l.length() - r.length());
        return l + " ".repeat(gap) + r;
    }

    // Existing method retained for other modules.
    public static String format(
            SavedBill b,
            List<BillItem> items,
            Totals t,
            String mode,
            boolean taxInclusive) {

        return format(
                b,
                items,
                t,
                mode,
                taxInclusive,
                null,
                t.grandTotal(),
                BigDecimal.ZERO
        );
    }

    // New method supports credit and partial payments.
    public static String format(
            SavedBill b,
            List<BillItem> items,
            Totals t,
            String mode,
            boolean taxInclusive,
            Ledger customer,
            BigDecimal amountPaid,
            BigDecimal balanceDue) {

        StringBuilder sb = new StringBuilder();

        ShopProfile shop = new ShopProfileDao().get();

        appendCentered(
                sb,
                shop.shopName().isBlank()
                        ? "SHOP NAME NOT SET"
                        : shop.shopName()
        );

        appendCentered(sb, shop.fullAddress());
        appendCentered(sb, shop.contactLine());
        appendCentered(sb, shop.gstLine());

        sb.append("-".repeat(W)).append('\n');

        String when = DateTimeFormatter
                .ofPattern("dd-MM-yyyy HH:mm")
                .withZone(ZoneId.systemDefault())
                .format(Instant.ofEpochMilli(b.createdAt()));

        sb.append(lr("Bill: " + b.billNo(), when.substring(0, 10)))
                .append('\n');

        sb.append(lr("", when.substring(11)))
                .append('\n');

        // Customer details
        if (customer != null) {

            sb.append("-".repeat(W)).append('\n');

            sb.append("CUSTOMER DETAILS").append('\n');

            appendWrapped(sb, "Name: " + customer.getName());

            if (customer.getPhone() != null &&
                    !customer.getPhone().isBlank()) {

                appendWrapped(sb, "Mobile: " + customer.getPhone());
            }

            if (customer.getAddress() != null &&
                    !customer.getAddress().isBlank()) {

                appendWrapped(sb, "Address: " + customer.getAddress());
            }
        }

        sb.append("-".repeat(W)).append('\n');

        // Bill items
        for (BillItem it : items) {

            String name = it.getProduct().name();

            if (name.length() > 20) {
                name = name.substring(0, 20);
            }

            String right =
                    it.getQty().stripTrailingZeros().toPlainString()
                            + " x "
                            + it.getRate().toPlainString()
                            + "  "
                            + BillCalculator.lineTotal(it, taxInclusive)
                            .toPlainString();

            sb.append(lr(name, right)).append('\n');
        }

        sb.append("-".repeat(W)).append('\n');

        // Bill summary
        sb.append(lr("Subtotal", t.subtotal().toPlainString()))
                .append('\n');

        sb.append(lr("Tax", t.tax().toPlainString()))
                .append('\n');

        if (t.discount().signum() != 0) {
            sb.append(lr(
                    "Discount",
                    "-" + t.discount().toPlainString()
            )).append('\n');
        }

        sb.append(lr("Round off", t.roundOff().toPlainString()))
                .append('\n');

        sb.append(lr("TOTAL", t.grandTotal().toPlainString()))
                .append('\n');

        sb.append("-".repeat(W)).append('\n');

        // Payment details
        sb.append(lr("Payment mode", mode)).append('\n');

        sb.append(lr(
                "Amount received",
                amountPaid.toPlainString()
        )).append('\n');

        if (balanceDue.signum() > 0) {

            sb.append(lr(
                    "BALANCE DUE",
                    balanceDue.toPlainString()
            )).append('\n');

            sb.append("-".repeat(W)).append('\n');

            sb.append(center("PLEASE PAY THE BALANCE"))
                    .append('\n');

        } else {

            sb.append(lr("Balance due", "0.00")).append('\n');
        }

        sb.append("-".repeat(W)).append('\n');

        appendCentered(
                sb,
                shop.footerMessage().isBlank()
                        ? "Thank you! Visit again"
                        : shop.footerMessage()
        );

        return sb.toString();
    }

    private static void appendWrapped(
            StringBuilder sb,
            String value) {

        if (value == null || value.isBlank()) return;

        String remaining = value.trim();

        while (remaining.length() > W) {

            int cut = remaining.lastIndexOf(' ', W);

            if (cut < 1) cut = W;

            sb.append(remaining, 0, cut).append('\n');

            remaining = remaining.substring(cut).trim();
        }

        if (!remaining.isBlank()) {
            sb.append(remaining).append('\n');
        }
    }

    private static void appendCentered(
            StringBuilder sb,
            String value) {

        if (value == null || value.isBlank()) return;

        String text = value.trim();

        while (text.length() > W) {

            int cut = text.lastIndexOf(' ', W);

            if (cut < 1) cut = W;

            sb.append(center(text.substring(0, cut)))
                    .append('\n');

            text = text.substring(cut).trim();
        }

        if (!text.isBlank()) {
            sb.append(center(text)).append('\n');
        }
    }
}