package com.supersmart.scango.promotion;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.supersmart.scango.promotion.PromotionResult.AppliedPromotion;
import com.supersmart.scango.promotion.rules.PercentOffCategoryRule;
import com.supersmart.scango.promotion.rules.QuantityForPriceRule;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

/** Pure unit tests: no Spring, no DB. */
class PromotionEngineTest {

    static final long STORE = 1;
    static final Instant FROM = Instant.parse("2026-01-01T00:00:00Z");
    static final Instant TO = Instant.parse("2027-01-01T00:00:00Z");
    static final Instant NOW = Instant.parse("2026-06-01T12:00:00Z");

    static final long BAMBA = 1, MILK = 2, CHEESE = 6, TOMATOES = 5;

    final ObjectMapper json = new ObjectMapper();
    final PromotionEngine engine = new PromotionEngine(List.of(new QuantityForPriceRule(json), new PercentOffCategoryRule(json)));

    // ---------------------------------------------------------------- basic rules

    @Test
    void quantityForPrice_taskExample_sevenUnitsIsTwoPacksPlusOneFullPrice() {
        // 7 x 4.90 = 34.30. "3 for 12": each pack saves 3 x 4.90 - 12 = 2.70. Two packs = 5.40 -> pays 28.90.
        PromotionResult r = apply(List.of(unit(1, BAMBA, "SNACKS", "4.90", 7)), bundle(1, BAMBA, 3, "12.00"));

        assertThat(r.applied()).containsExactly(applied(1, 2, "5.40"));
        assertThat(r.totalDiscount()).isEqualTo(money("5.40"));
    }

    @Test
    void quantityForPrice_notCheaperThanFullPrice_isNeverApplied() {
        // 3 x 4.90 = 14.70 < 15.00: saving would be negative
        PromotionResult r = apply(List.of(unit(1, BAMBA, "SNACKS", "4.90", 6)), bundle(1, BAMBA, 3, "15.00"));

        assertThat(r.applied()).isEmpty();
        assertThat(r.totalDiscount()).isEqualTo(money("0.00"));
    }

    @Test
    void quantityForPrice_neverAppliesToAWeightedLine() {
        PromotionResult r = apply(List.of(weighted(1, CHEESE, "DAIRY", "59.90", "11.98")), bundle(1, CHEESE, 1, "1.00"));

        assertThat(r.applied()).isEmpty();
    }

    @Test
    void percentOff_weightedLine_isOneUnitDiscountedOnItsLineTotal() {
        // cheese 200 g, line total 11.98; 10% = 1.198 -> 1.20
        PromotionResult r = apply(List.of(weighted(1, CHEESE, "DAIRY", "59.90", "11.98")), percent(1, "DAIRY", "10"));

        assertThat(r.applied()).containsExactly(applied(1, 1, "1.20"));
    }

    @Test
    void percentOff_onlyMatchingCategory() {
        PromotionResult r = apply(
                List.of(unit(1, BAMBA, "SNACKS", "4.90", 2), unit(2, MILK, "DAIRY", "6.50", 1)),
                percent(1, "DAIRY", "10"));

        assertThat(r.applied()).containsExactly(applied(1, 1, "0.65"));  // only the milk
    }

    // ---------------------------------------------------------------- overlapping offers

    @Nested
    class OverlappingOffers {

        @Test
        void twoBundlesOnSameProduct_dpBeatsGreedy() {
            // A "3 for 12" saves 2.70 per 3 units (0.90/unit); B "4 for 15" saves 19.60 - 15 = 4.60 (1.15/unit).
            // 6 units: greedy takes the better-per-unit B once -> 4.60, 2 units left over.
            //          best is A twice -> 5.40.
            PromotionResult r = apply(List.of(unit(1, BAMBA, "SNACKS", "4.90", 6)),
                    bundle(1, BAMBA, 3, "12.00"), bundle(2, BAMBA, 4, "15.00"));

            assertThat(r.applied()).containsExactly(applied(1, 2, "5.40"));
        }

        @Test
        void twoBundlesOnSameProduct_mixedWhenThatIsBest() {
            // 7 units: A+B uses all 7 -> 2.70 + 4.60 = 7.30 (beats A x2 = 5.40, B x1 = 4.60)
            PromotionResult r = apply(List.of(unit(1, BAMBA, "SNACKS", "4.90", 7)),
                    bundle(1, BAMBA, 3, "12.00"), bundle(2, BAMBA, 4, "15.00"));

            assertThat(r.applied()).containsExactly(applied(1, 1, "2.70"), applied(2, 1, "4.60"));
            assertThat(r.totalDiscount()).isEqualTo(money("7.30"));
        }

        @Test
        void bundleAndPercentOnSameProduct_eachUnitInAtMostOnePromotion() {
            // 10% off snacks = 0.49 per unit; bundle = 0.90 per unit. 7 units: 2 bundles (6 units) + 10% on the 7th.
            // 5.40 + 0.49 = 5.89. If units could be counted twice it would be 5.40 + 7 x 0.49 = 8.83.
            PromotionResult r = apply(List.of(unit(1, BAMBA, "SNACKS", "4.90", 7)),
                    bundle(1, BAMBA, 3, "12.00"), percent(2, "SNACKS", "10"));

            assertThat(r.applied()).containsExactly(applied(1, 2, "5.40"), applied(2, 1, "0.49"));
            assertThat(r.totalDiscount()).isEqualTo(money("5.89"));
        }

        @Test
        void percentBeatsBundleWhenItSavesMore() {
            // 50% = 2.45 per unit -> 7.35 for 3 units, vs bundle 2.70
            PromotionResult r = apply(List.of(unit(1, BAMBA, "SNACKS", "4.90", 3)),
                    bundle(1, BAMBA, 3, "12.00"), percent(2, "SNACKS", "50"));

            assertThat(r.applied()).containsExactly(applied(2, 3, "7.35"));
        }

        @Test
        void twoPercentPromotionsOnSameCategory_theBiggerOneWins() {
            // 15% of 6.50 = 0.975 -> 0.98 per unit, x2 = 1.96 (10% would be 1.30)
            PromotionResult r = apply(List.of(unit(1, MILK, "DAIRY", "6.50", 2)),
                    percent(1, "DAIRY", "10"), percent(2, "DAIRY", "15"));

            assertThat(r.applied()).containsExactly(applied(2, 2, "1.96"));
        }
    }

    // ---------------------------------------------------------------- rounding

    @Nested
    class Rounding {

        @Test
        void eachPackIsRoundedHalfUpBeforeItIsUsed() {
            // 10% of 4.95 = 0.495 -> 0.50 per unit (HALF_UP), x3 = 1.50.
            // Rounding once at the end instead would give 1.485 -> 1.49.
            PromotionResult r = apply(List.of(unit(1, MILK, "DAIRY", "4.95", 3)), percent(1, "DAIRY", "10"));

            assertThat(r.applied()).containsExactly(applied(1, 3, "1.50"));
            assertThat(r.totalDiscount()).isEqualTo(money("1.50"));
        }

        @Test
        void roundingHappensBeforeComparing_andCanChangeTheWinner() {
            // 3 units at 4.95 = 14.85.
            //   A (id 1) "3 for 7.42": saves 14.85 - 7.42 = 7.43
            //   B (id 2) 50% off: 2.475 per unit -> rounded 2.48, x3 = 7.44
            // Compared on exact amounts A would win (7.43 > 7.425). Compared on the rounded amounts the shopper
            // is actually given, B wins (7.44 > 7.43). The engine compares rounded amounts.
            PromotionResult r = apply(List.of(unit(1, BAMBA, "SNACKS", "4.95", 3)),
                    bundle(1, BAMBA, 3, "7.42"), percent(2, "SNACKS", "50"));

            assertThat(r.applied()).containsExactly(applied(2, 3, "7.44"));
        }

        @Test
        void savingThatRoundsToZeroIsNotApplied() {
            // 10% of 0.04 = 0.004 -> 0.00
            PromotionResult r = apply(List.of(unit(1, MILK, "DAIRY", "0.04", 5)), percent(1, "DAIRY", "10"));

            assertThat(r.applied()).isEmpty();
            assertThat(r.totalDiscount()).isEqualTo(money("0.00"));
        }

        @Test
        void allAmountsHaveExactlyTwoDecimals() {
            PromotionResult r = apply(List.of(unit(1, BAMBA, "SNACKS", "4.90", 7), unit(2, MILK, "DAIRY", "6.50", 1)),
                    bundle(1, BAMBA, 3, "12"), percent(2, "DAIRY", "10"));

            assertThat(r.totalDiscount().scale()).isEqualTo(2);
            assertThat(r.applied()).allSatisfy(a -> assertThat(a.saving().scale()).isEqualTo(2));
        }
    }

    // ---------------------------------------------------------------- stable results

    @Nested
    class StableResults {

        @Test
        void sameCartInAnyOrder_givesExactlyTheSameResult() {
            List<PricedLine> lines = List.of(
                    unit(10, BAMBA, "SNACKS", "4.90", 7),
                    unit(11, MILK, "DAIRY", "6.50", 3),
                    weighted(12, CHEESE, "DAIRY", "59.90", "11.98"),
                    weighted(13, TOMATOES, "PRODUCE", "7.90", "9.88"),
                    weighted(14, CHEESE, "DAIRY", "59.90", "4.79"));
            List<Promotion> promos = List.of(
                    bundle(1, BAMBA, 3, "12.00"), bundle(2, BAMBA, 4, "15.00"),
                    percent(3, "DAIRY", "10"), percent(4, "SNACKS", "10"), percent(5, "DAIRY", "15"));

            PromotionResult expected = engine.apply(STORE, NOW, lines, promos);

            Random random = new Random(42); // fixed seed: the test itself is deterministic
            for (int i = 0; i < 50; i++) {
                List<PricedLine> l = new ArrayList<>(lines);
                List<Promotion> p = new ArrayList<>(promos);
                Collections.shuffle(l, random);
                Collections.shuffle(p, random);
                assertThat(engine.apply(STORE, NOW, l, p)).as("permutation %d", i).isEqualTo(expected);
            }
            // Sanity: the cart really did get a mix of promotions.
            assertThat(expected.applied()).extracting(AppliedPromotion::promotionId).containsExactly(1L, 2L, 5L);
        }

        @Test
        void tieBetweenEqualPromotions_lowerIdWinsWhateverTheLoadOrder() {
            Promotion a = bundle(5, BAMBA, 3, "12.00");
            Promotion b = bundle(9, BAMBA, 3, "12.00");
            List<PricedLine> lines = List.of(unit(1, BAMBA, "SNACKS", "4.90", 3));

            assertThat(engine.apply(STORE, NOW, lines, List.of(a, b)).applied()).containsExactly(applied(5, 1, "2.70"));
            assertThat(engine.apply(STORE, NOW, lines, List.of(b, a)).applied()).containsExactly(applied(5, 1, "2.70"));
        }
    }

    // ---------------------------------------------------------------- which promotions take part

    @Test
    void validityWindow_fromIsInclusive_toIsExclusive() {
        List<PricedLine> lines = List.of(unit(1, MILK, "DAIRY", "6.50", 1));
        Promotion p = percent(1, "DAIRY", "10");

        assertThat(engine.apply(STORE, FROM, lines, List.of(p)).applied()).hasSize(1);
        assertThat(engine.apply(STORE, TO.minusMillis(1), lines, List.of(p)).applied()).hasSize(1);
        assertThat(engine.apply(STORE, TO, lines, List.of(p)).applied()).isEmpty();
        assertThat(engine.apply(STORE, FROM.minusMillis(1), lines, List.of(p)).applied()).isEmpty();
    }

    @Test
    void storeSpecificPromotionOnlyInItsStore_allStoresPromotionEverywhere() {
        List<PricedLine> lines = List.of(unit(1, MILK, "DAIRY", "6.50", 1));
        Promotion store2Only = new Promotion(1L, "p1", PercentOffCategoryRule.TYPE, 2L, FROM, TO, "{\"category\":\"DAIRY\",\"percent\":10}");
        Promotion everywhere = new Promotion(2L, "p2", PercentOffCategoryRule.TYPE, null, FROM, TO, "{\"category\":\"DAIRY\",\"percent\":5}");

        assertThat(engine.apply(1, NOW, lines, List.of(store2Only, everywhere)).applied())
                .extracting(AppliedPromotion::promotionId).containsExactly(2L);
        assertThat(engine.apply(2, NOW, lines, List.of(store2Only, everywhere)).applied())
                .extracting(AppliedPromotion::promotionId).containsExactly(1L);
    }

    @Test
    void unknownTypeAndInvalidParamsAreSkipped_otherPromotionsStillApply() {
        List<PricedLine> lines = List.of(unit(1, MILK, "DAIRY", "6.50", 1), unit(2, BAMBA, "SNACKS", "4.90", 3));
        List<Promotion> promos = List.of(
                new Promotion(1L, "bogus", "BUY_ONE_GET_A_PONY", STORE, FROM, TO, "{}"),
                new Promotion(2L, "typo", QuantityForPriceRule.TYPE, STORE, FROM, TO, "{\"productId\":1,\"quantity\":3,\"prce\":12}"),
                new Promotion(3L, "150%", PercentOffCategoryRule.TYPE, STORE, FROM, TO, "{\"category\":\"SNACKS\",\"percent\":150}"),
                new Promotion(4L, "not json", PercentOffCategoryRule.TYPE, STORE, FROM, TO, "{oops"),
                percent(5, "DAIRY", "10"));

        PromotionResult r = engine.apply(STORE, NOW, lines, promos);

        assertThat(r.applied()).containsExactly(applied(5, 1, "0.65"));
    }

    @Test
    void noPromotions_zeroDiscount() {
        PromotionResult r = engine.apply(STORE, NOW, List.of(unit(1, BAMBA, "SNACKS", "4.90", 3)), List.of());

        assertThat(r.applied()).isEmpty();
        assertThat(r.totalDiscount()).isEqualTo(money("0.00"));
    }

    // ---------------------------------------------------------------- helpers

    PromotionResult apply(List<PricedLine> lines, Promotion... promotions) {
        return engine.apply(STORE, NOW, lines, List.of(promotions));
    }

    static PricedLine unit(long lineId, long productId, String category, String price, int qty) {
        BigDecimal p = new BigDecimal(price);
        return new PricedLine(lineId, productId, category, p, qty, false, p.multiply(BigDecimal.valueOf(qty)));
    }

    static PricedLine weighted(long lineId, long productId, String category, String pricePerKg, String lineTotal) {
        return new PricedLine(lineId, productId, category, new BigDecimal(pricePerKg), 1, true, new BigDecimal(lineTotal));
    }

    static Promotion bundle(long id, long productId, int quantity, String price) {
        return new Promotion(id, "promo " + id, QuantityForPriceRule.TYPE, STORE, FROM, TO,
                "{\"productId\":" + productId + ",\"quantity\":" + quantity + ",\"price\":" + price + "}");
    }

    static Promotion percent(long id, String category, String percent) {
        return new Promotion(id, "promo " + id, PercentOffCategoryRule.TYPE, null, FROM, TO,
                "{\"category\":\"" + category + "\",\"percent\":" + percent + "}");
    }

    static AppliedPromotion applied(long id, int times, String saving) {
        return new AppliedPromotion(id, "promo " + id, times, money(saving));
    }

    static BigDecimal money(String amount) {
        return new BigDecimal(amount);
    }
}
