package com.supersmart.scango.promotion;

import java.math.BigDecimal;
import java.util.List;

/**
 * @param applied       promotions that gave a discount, sorted by promotion id
 * @param totalDiscount sum of all applied savings (already in agorot; no further rounding)
 */
public record PromotionResult(List<AppliedPromotion> applied, BigDecimal totalDiscount) {

    /**
     * @param timesApplied how many packs were used, e.g. 2 for "3 for 12" on 7 units
     * @param saving       total saving of this promotion across the cart
     */
    public record AppliedPromotion(long promotionId, String name, int timesApplied, BigDecimal saving) {
    }
}
