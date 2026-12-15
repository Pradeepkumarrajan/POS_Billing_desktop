
package com.pos.model;

import java.math.BigDecimal;

public record Product(
        String id,
        String name,
        String barcode,
        BigDecimal salePrice,
        BigDecimal taxPercent,
        BigDecimal stock,
        String unit,
        BigDecimal pcsPerBox,   // 0 = not sold by box
        BigDecimal boxPrice
) {

    public Product(
            String id, String name, String barcode, BigDecimal salePrice,
            BigDecimal taxPercent, BigDecimal stock, String unit
    ) {
        this(id, name, barcode, salePrice, taxPercent, stock, unit, BigDecimal.ZERO, BigDecimal.ZERO);
    }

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
        pcsPerBox = pcsPerBox == null ? BigDecimal.ZERO : pcsPerBox;
        boxPrice = boxPrice == null ? BigDecimal.ZERO : boxPrice;
    }

    public boolean hasBox() {
        return pcsPerBox.signum() > 0;
    }

    @Override
    public String toString() {
        return name + " (" + barcode + ") Rs." + salePrice
                + " / " + unit;
    }
}
