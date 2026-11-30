package com.supersmart.scango.promotion;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Chooses which promotions to apply to a cart so that the shopper's total saving is as large as possible,
 * with every unit taking part in at most one promotion.
 *
 * <h2>Algorithm</h2>
 * Every rule offers "packs" on single lines: "use k units of this line to save S" (see {@link PromotionRule}).
 * Because a pack never spans two lines, lines never compete for units, and the best cart is simply the best
 * choice per line. Within a line all units have the same stored price, so only HOW MANY units go to each pack
 * matters. For a line with n units we fill a table best[0..n] (dynamic programming, unbounded knapsack):
 * <pre>
 *   best[0] = 0
 *   best[q] = max( best[q-1],                       // unit q gets no promotion
 *                  best[q-k] + S  for every pack (k, S) with k <= q )
 * </pre>
 * best[n] is the largest possible saving for the line; walking the choices back gives how many times each pack
 * is used. Cost: O(units x packs) per line. This is exact - not a heuristic - for any set of rules that respect
 * the single-line contract.
 *
 * <h2>Rounding</h2>
 * Each pack's saving is rounded to agorot with HALF_UP BEFORE the comparison. The saving the engine maximizes is
 * therefore exactly the discount the shopper is charged (a sum of already-rounded amounts, no further rounding),
 * so the choice is optimal for the real amounts on the receipt. Packs whose rounded saving is not positive
 * (e.g. a bundle that is not cheaper, or 10% of 0.04) are dropped.
 *
 * <h2>Determinism</h2>
 * Promotions are processed in id order and packs in a fixed order; a later option replaces the current best only
 * if it is strictly better. So the same lines and promotions always give the same result, whatever order the
 * items were scanned or the promotions were loaded in. On a tie, the option found first wins: no promotion before
 * any promotion, then lower promotion id.
 */
@Component
public class PromotionEngine {

    private static final Logger log = LoggerFactory.getLogger(PromotionEngine.class);
    private static final BigDecimal ZERO = BigDecimal.ZERO.setScale(2);

    private final Map<String, PromotionRule> rulesByType;

    public PromotionEngine(List<PromotionRule> rules) {
        this.rulesByType = rules.stream().collect(Collectors.toMap(PromotionRule::type, Function.identity(),
                (a, b) -> {
                    throw new IllegalStateException("Two promotion rules for type " + a.type());
                }));
    }

    public PromotionResult apply(long storeId, Instant now, List<PricedLine> lines, List<Promotion> promotions) {
        List<Compiled> compiled = compileActive(storeId, now, promotions);
        Map<Long, Totals> totals = new TreeMap<>(); // sorted by promotion id

        for (PricedLine line : lines) {
            List<Offer> offers = offersFor(line, compiled);
            if (offers.isEmpty()) {
                continue;
            }
            for (Map.Entry<Offer, Integer> used : bestUse(line.units(), offers).entrySet()) {
                Offer offer = used.getKey();
                int times = used.getValue();
                totals.computeIfAbsent(offer.promotion().getId(), id -> new Totals(offer.promotion()))
                        .add(times, offer.saving().multiply(BigDecimal.valueOf(times)));
            }
        }

        List<PromotionResult.AppliedPromotion> applied = totals.values().stream()
                .map(t -> new PromotionResult.AppliedPromotion(t.promotion.getId(), t.promotion.getName(), t.times, t.saving))
                .toList();
        BigDecimal totalDiscount = applied.stream()
                .map(PromotionResult.AppliedPromotion::saving)
                .reduce(ZERO, BigDecimal::add);
        return new PromotionResult(applied, totalDiscount);
    }

    /** Active promotions in id order, parsed once. Unknown types and invalid params are skipped and logged. */
    private List<Compiled> compileActive(long storeId, Instant now, List<Promotion> promotions) {
        List<Compiled> result = new ArrayList<>();
        promotions.stream()
                .filter(p -> p.isActiveFor(storeId, now))
                .sorted(Comparator.comparing(Promotion::getId))
                .forEach(p -> {
                    PromotionRule rule = rulesByType.get(p.getType());
                    if (rule == null) {
                        log.error("Skipping promotion {}: unknown type {}", p.getId(), p.getType());
                        return;
                    }
                    try {
                        result.add(new Compiled(p, rule.compile(p)));
                    } catch (InvalidPromotionException e) {
                        // One bad row must not stop shoppers from scanning in that store.
                        log.error("Skipping promotion {}: {}", p.getId(), e.getMessage());
                    }
                });
        return result;
    }

    /** All packs any promotion offers on this line, with savings rounded to agorot (HALF_UP). */
    private static List<Offer> offersFor(PricedLine line, List<Compiled> compiled) {
        List<Offer> offers = new ArrayList<>();
        for (Compiled c : compiled) {
            for (Pack pack : c.offers().packsFor(line)) {
                BigDecimal rounded = pack.saving().setScale(2, RoundingMode.HALF_UP);
                if (rounded.signum() > 0 && pack.units() <= line.units()) {
                    offers.add(new Offer(c.promotion(), pack.units(), rounded));
                }
            }
        }
        return offers;
    }

    /** Dynamic programming over unit counts (see class comment). Returns offer -> times used. */
    private static Map<Offer, Integer> bestUse(int units, List<Offer> offers) {
        BigDecimal[] best = new BigDecimal[units + 1];
        int[] choice = new int[units + 1]; // index into offers, or -1 = this unit gets no promotion
        best[0] = ZERO;
        for (int q = 1; q <= units; q++) {
            best[q] = best[q - 1];
            choice[q] = -1;
            for (int i = 0; i < offers.size(); i++) {
                Offer o = offers.get(i);
                if (o.units() <= q) {
                    BigDecimal candidate = best[q - o.units()].add(o.saving());
                    if (candidate.compareTo(best[q]) > 0) { // strictly better only: keeps ties deterministic
                        best[q] = candidate;
                        choice[q] = i;
                    }
                }
            }
        }
        Map<Offer, Integer> used = new LinkedHashMap<>();
        for (int q = units; q > 0; ) {
            if (choice[q] < 0) {
                q--;
            } else {
                Offer o = offers.get(choice[q]);
                used.merge(o, 1, Integer::sum);
                q -= o.units();
            }
        }
        return used;
    }

    private record Compiled(Promotion promotion, PromotionRule.LineOffers offers) {
    }

    /**
     * A pack on one line, saving already rounded. Record equality: two identical packs of the same promotion
     * on the same line count as one offer, which is correct because using either is the same thing.
     */
    private record Offer(Promotion promotion, int units, BigDecimal saving) {
    }

    private static final class Totals {
        final Promotion promotion;
        int times;
        BigDecimal saving = ZERO;

        Totals(Promotion promotion) {
            this.promotion = promotion;
        }

        void add(int times, BigDecimal saving) {
            this.times += times;
            this.saving = this.saving.add(saving);
        }
    }
}
