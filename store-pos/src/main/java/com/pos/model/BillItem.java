package com.pos.model;

import java.math.BigDecimal;

public class BillItem {
    private final Product product;
    private BigDecimal qty;
    private BigDecimal discount = BigDecimal.ZERO;

    private final boolean box;   // true = sold as full box

    public BillItem(Product product, BigDecimal qty) {
        this(product, qty, false);
    }

    public BillItem(Product product, BigDecimal qty, boolean box) {
        this.product = product;
        this.qty = qty;
        this.box = box && product.hasBox();
    }

    public boolean isBox() { return box; }
    public BigDecimal getPackSize() { return box ? product.pcsPerBox() : BigDecimal.ONE; }
    /** Quantity to reduce from stock (always in Nos / base unit). */
    public BigDecimal getStockQty() { return qty.multiply(getPackSize()); }
    public String getName() {
        return box ? product.name() + " (Box of " + product.pcsPerBox().stripTrailingZeros().toPlainString() + ")"
                   : product.name();
    }

    public Product getProduct() { return product; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal qty) { this.qty = qty; }
    public BigDecimal getDiscount() { return discount; }
    public void setDiscount(BigDecimal d) { this.discount = d; }
    public BigDecimal getRate() { return box ? product.boxPrice() : product.salePrice(); }
    public BigDecimal getTaxPercent() { return product.taxPercent(); }
}
