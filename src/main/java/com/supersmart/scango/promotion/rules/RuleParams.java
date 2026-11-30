package com.supersmart.scango.promotion.rules;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.supersmart.scango.promotion.InvalidPromotionException;
import com.supersmart.scango.promotion.Promotion;

/** Reads a promotion's JSON params into a typed record. Numbers bind straight to BigDecimal (no double). */
final class RuleParams {

    private RuleParams() {
    }

    static <T> T read(ObjectMapper json, Promotion promotion, Class<T> type) {
        if (promotion.getParams() == null || promotion.getParams().isBlank()) {
            throw new InvalidPromotionException("params are missing");
        }
        try {
            // Strict: a typo like "percnet" is an error, not a silently ignored field.
            return json.readerFor(type)
                    .with(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(promotion.getParams());
        } catch (JsonProcessingException e) {
            throw new InvalidPromotionException("invalid params " + promotion.getParams() + ": " + e.getOriginalMessage(), e);
        }
    }
}
