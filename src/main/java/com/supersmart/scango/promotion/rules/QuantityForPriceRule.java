package com.supersmart.scango.promotion.rules;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supersmart.scango.promotion.InvalidPromotionException;
import com.supersmart.scango.promotion.Pack;
import com.supersmart.scango.promotion.Promotion;
import com.supersmart.scango.promotion.PromotionRule;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * "3 Bamba for 12": {"productId": 1, "quantity": 3, "price": 12.00}.
 * Offers one pack on the product's UNIT line: {@code quantity} units save {@code quantity x unitPrice - price}.
 * Never applies to weighted lines. A bundle that is not cheaper gives a non-positive saving and is dropped by the engine.
 */
@Component
public class QuantityForPriceRule implements PromotionRule {

    public static final String TYPE = "QUANTITY_FOR_PRICE";

    private final ObjectMapper json;

    public QuantityForPriceRule(ObjectMapper json) {
        this.json = json;
    }

    record Params(Long productId, Integer quantity, BigDecimal price) {
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public LineOffers compile(Promotion promotion) {
        Params p = RuleParams.read(json, promotion, Params.class);
        if (p.productId() == null || p.quantity() == null || p.price() == null) {
            throw new InvalidPromotionException("productId, quantity and price are required");
        }
        if (p.quantity() < 1 || p.price().signum() < 0 || p.price().stripTrailingZeros().scale() > 2) {
            throw new InvalidPromotionException("quantity must be >= 1 and price a non-negative amount in agorot");
        }
        long productId = p.productId();
        int quantity = p.quantity();
        BigDecimal bundlePrice = p.price();
        return line -> {
            if (line.weighted() || line.productId() != productId) {
                return List.of();
            }
            BigDecimal fullPrice = line.unitPrice().multiply(BigDecimal.valueOf(quantity));
            return List.of(new Pack(quantity, fullPrice.subtract(bundlePrice)));
        };
    }
}
