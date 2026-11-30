package com.pos.service;

import com.pos.model.BillItem;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/** All money maths lives here (BigDecimal only). Unit-test this class first. */
public final class BillCalculator {
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    public record Totals(BigDecimal subtotal, BigDecimal tax, BigDecimal discount,
                         BigDecimal roundOff, BigDecimal grandTotal) {}

    private BillCalculator() {}

    /** Line total (after item discount, tax included according to mode). */
    public static BigDecimal lineTotal(BillItem it, boolean taxInclusive) {
        BigDecimal net = it.getRate().multiply(it.getQty()).subtract(it.getDiscount());
        if (taxInclusive) return net.setScale(2, RoundingMode.HALF_UP);
        BigDecimal tax = net.multiply(it.getTaxPercent()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
        return net.add(tax).setScale(2, RoundingMode.HALF_UP);
    }

    public static Totals calculate(List<BillItem> items, BigDecimal billDiscount, boolean taxInclusive) {
        BigDecimal subtotal = BigDecimal.ZERO, taxTotal = BigDecimal.ZERO;
        for (BillItem it : items) {
            BigDecimal net = it.getRate().multiply(it.getQty()).subtract(it.getDiscount());
            BigDecimal tax;
            if (taxInclusive) {
                BigDecimal divisor = BigDecimal.ONE.add(it.getTaxPercent().divide(HUNDRED, 6, RoundingMode.HALF_UP));
                BigDecimal base = net.divide(divisor, 2, RoundingMode.HALF_UP);
                tax = net.subtract(base);
                subtotal = subtotal.add(base);
            } else {
                tax = net.multiply(it.getTaxPercent()).divide(HUNDRED, 2, RoundingMode.HALF_UP);
                subtotal = subtotal.add(net);
            }
            taxTotal = taxTotal.add(tax);
        }
        BigDecimal total = subtotal.add(taxTotal).subtract(billDiscount);
        BigDecimal rounded = total.setScale(0, RoundingMode.HALF_UP).setScale(2);
        return new Totals(subtotal.setScale(2, RoundingMode.HALF_UP), taxTotal.setScale(2, RoundingMode.HALF_UP),
                billDiscount.setScale(2, RoundingMode.HALF_UP),
                rounded.subtract(total).setScale(2, RoundingMode.HALF_UP), rounded);
    }
}
