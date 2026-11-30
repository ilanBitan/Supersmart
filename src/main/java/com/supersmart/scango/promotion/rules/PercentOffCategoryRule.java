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
 * "10% off dairy": {"category": "DAIRY", "percent": 10}.
 * Offers a 1-unit pack on every line of the category, weighted lines included:
 * <ul>
 *   <li>UNIT line: each unit saves percent x unit price</li>
 *   <li>weighted line: the bag (one unit) saves percent x line total, i.e. of the amount the shopper sees</li>
 * </ul>
 * The exact saving is returned; the engine rounds it to agorot (HALF_UP).
 */
@Component
public class PercentOffCategoryRule implements PromotionRule {

    public static final String TYPE = "PERCENT_OFF_CATEGORY";
    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final ObjectMapper json;

    public PercentOffCategoryRule(ObjectMapper json) {
        this.json = json;
    }

    record Params(String category, BigDecimal percent) {
    }

    @Override
    public String type() {
        return TYPE;
    }

    @Override
    public LineOffers compile(Promotion promotion) {
        Params p = RuleParams.read(json, promotion, Params.class);
        if (p.category() == null || p.category().isBlank() || p.percent() == null) {
            throw new InvalidPromotionException("category and percent are required");
        }
        if (p.percent().signum() <= 0 || p.percent().compareTo(HUNDRED) > 0) {
            throw new InvalidPromotionException("percent must be > 0 and <= 100, got " + p.percent());
        }
        String category = p.category();
        BigDecimal fraction = p.percent().movePointLeft(2); // 10 -> 0.10, exact
        return line -> {
            if (!category.equals(line.category())) {
                return List.of();
            }
            BigDecimal base = line.weighted() ? line.lineTotal() : line.unitPrice();
            return List.of(new Pack(1, base.multiply(fraction)));
        };
    }
}
