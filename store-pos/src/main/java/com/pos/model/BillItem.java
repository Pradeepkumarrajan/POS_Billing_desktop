package com.pos.model;

import java.math.BigDecimal;

public class BillItem {
    private final Product product;
    private BigDecimal qty;
    private BigDecimal discount = BigDecimal.ZERO;

    public BillItem(Product product, BigDecimal qty) {
        this.product = product;
        this.qty = qty;
    }

    public Product getProduct() { return product; }
    public BigDecimal getQty() { return qty; }
    public void setQty(BigDecimal qty) { this.qty = qty; }
    public BigDecimal getDiscount() { return discount; }
    public void setDiscount(BigDecimal d) { this.discount = d; }
    public BigDecimal getRate() { return product.salePrice(); }
    public BigDecimal getTaxPercent() { return product.taxPercent(); }
}
