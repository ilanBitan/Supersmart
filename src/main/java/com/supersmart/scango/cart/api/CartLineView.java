package com.supersmart.scango.cart.api;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.supersmart.scango.cart.CartItem;
import com.supersmart.scango.catalog.ProductType;
import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * One cart line. For UNIT lines: quantity + unitPrice (per unit).
 * For WEIGHTED lines: weightKg + unitPrice (per kg).
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record CartLineView(
        Long lineId,
        String barcode,
        String name,
        ProductType type,
        Integer quantity,
        BigDecimal weightKg,
        BigDecimal unitPrice,
        BigDecimal lineTotal) {

    public static CartLineView from(CartItem item) {
        if (item.isWeighted()) {
            BigDecimal kg = BigDecimal.valueOf(item.getWeightGrams()).divide(BigDecimal.valueOf(1000), 3, RoundingMode.UNNECESSARY);
            return new CartLineView(item.getId(), item.getBarcode(), item.getProductName(), ProductType.WEIGHTED,
                    null, kg, item.getUnitPrice(), item.getLineTotal());
        }
        return new CartLineView(item.getId(), item.getBarcode(), item.getProductName(), ProductType.UNIT,
                item.getQuantity(), null, item.getUnitPrice(), item.getLineTotal());
    }
}
