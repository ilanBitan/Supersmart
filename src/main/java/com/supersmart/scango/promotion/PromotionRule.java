package com.supersmart.scango.promotion;

import java.util.List;

/**
 * One promotion type. To add a new type, implement this as a Spring bean; the engine is not changed.
 * <p>
 * Contract: every pack a rule offers uses units of ONE line only. The engine's optimality relies on it.
 */
public interface PromotionRule {

    /** The value of promotion.type this rule handles, e.g. "QUANTITY_FOR_PRICE". */
    String type();

    /**
     * Parses and validates the promotion's params once.
     *
     * @throws InvalidPromotionException if params are missing or invalid
     */
    LineOffers compile(Promotion promotion);

    /** The packs a compiled promotion offers on one line (empty if it does not apply). */
    @FunctionalInterface
    interface LineOffers {
        List<Pack> packsFor(PricedLine line);
    }
}
