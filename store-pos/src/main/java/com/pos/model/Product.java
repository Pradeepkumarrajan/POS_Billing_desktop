
package com.pos.model;

import java.math.BigDecimal;

public record Product(
        String id,
        String name,
        String barcode,
        BigDecimal salePrice,
        BigDecimal taxPercent,
        BigDecimal stock,
        String unit
) {

    // Backward compatibility for existing Product constructors
    public Product(
            String id,
            String name,
            String barcode,
            BigDecimal salePrice,
            BigDecimal taxPercent,
            BigDecimal stock
    ) {
        this(id, name, barcode, salePrice, taxPercent, stock, "PCS");
    }

    public Product {
        unit = (unit == null || unit.isBlank()) ? "PCS" : unit;
    }

    @Override
    public String toString() {
        return name + " (" + barcode + ") Rs." + salePrice
                + " / " + unit;
    }
}
