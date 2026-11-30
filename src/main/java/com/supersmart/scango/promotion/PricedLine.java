package com.supersmart.scango.promotion;

import com.supersmart.scango.cart.CartItem;
import java.math.BigDecimal;

/**
 * What the promotion engine sees of a cart line. Prices are the ones STORED on the line at scan time,
 * not today's catalog price. All units of a unit line share one price (a repeat scan keeps the
 * first scan's price), which is what lets the engine optimize each line by counting units.
 *
 * @param unitPrice per unit for UNIT lines, per kg for weighted lines
 * @param quantity  units on a UNIT line; always 1 for a weighted line (one indivisible bag)
 * @param lineTotal the line amount the shopper sees
 */
public record PricedLine(
        long lineId,
        long productId,
        String category,
        BigDecimal unitPrice,
        int quantity,
        boolean weighted,
        BigDecimal lineTotal) {

    public static PricedLine from(CartItem item) {
        return new PricedLine(item.getId(), item.getProductId(), item.getCategory(), item.getUnitPrice(),
                item.getQuantity(), item.isWeighted(), item.getLineTotal());
    }

    /** How many units promotions can share out: the quantity for unit lines, 1 for a weighted bag. */
    public int units() {
        return weighted ? 1 : quantity;
    }
}
