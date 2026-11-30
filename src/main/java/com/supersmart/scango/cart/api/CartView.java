package com.supersmart.scango.cart.api;

import com.supersmart.scango.cart.CartStatus;
import java.math.BigDecimal;
import java.util.List;

/**
 * Cart summary. subtotal = sum of line totals; totalDiscount = sum of appliedPromotions savings;
 * total = subtotal - totalDiscount. Promotions are recomputed on every read, never stored.
 */
public record CartView(
        Long cartId,
        Long storeId,
        CartStatus status,
        List<CartLineView> items,
        BigDecimal subtotal,
        List<AppliedPromotionView> appliedPromotions,
        BigDecimal totalDiscount,
        BigDecimal total) {

    /** timesApplied: packs used, e.g. 2 for "3 for 12" on 7 units; saving: total saving of this promotion. */
    public record AppliedPromotionView(long promotionId, String name, int timesApplied, BigDecimal saving) {
    }
}
