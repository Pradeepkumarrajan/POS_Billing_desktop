package com.pos.model;

import java.math.BigDecimal;

public record Product(String id, String name, String barcode,
                      BigDecimal salePrice, BigDecimal taxPercent, BigDecimal stock) {
    @Override public String toString() { return name + "  (" + barcode + ")  Rs." + salePrice; }
}
