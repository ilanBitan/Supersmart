package com.supersmart.scango.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.supersmart.scango.catalog.Product;
import com.supersmart.scango.catalog.ProductType;
import java.math.BigDecimal;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;

/** Line total = price per kg x kg, rounded once to agorot with HALF_UP. */
class WeightedLineRoundingTest {

    static final Product TOMATOES = new Product("7290000000053", "Tomatoes", "PRODUCE", ProductType.WEIGHTED, "01234");

    @ParameterizedTest(name = "{0}/kg x {1} g = {2} (exact {3})")
    @CsvSource({
            // pricePerKg, grams, expected, exact value before rounding
            "7.90,  1250,  9.88, 9.875",     // task example; tie -> up
            "7.90,   150,  1.19, 1.185",     // tie with even digit before the 5: HALF_EVEN would give 1.18
            "7.90,   333,  2.63, 2.6307",    // below half -> down
            "7.90,   336,  2.65, 2.6544",    // below half -> down
            "7.90,   337,  2.66, 2.6623",    // above half -> up
            "59.90,  200, 11.98, 11.980",    // exact, no rounding needed
            "7.90,     1,  0.01, 0.0079",    // 1 g still costs 1 agora (rounds up from 0.79 agora)
            "64.90, 99999, 6489.94, 6489.9351", // max weight on a label
            "0.00,  1250,  0.00, 0.000",     // free item
    })
    void roundsHalfUpToAgorot(String pricePerKg, int grams, String expected, String exact) {
        CartItem line = CartItem.weightedLine(1L, TOMATOES, "2001234012508", new BigDecimal(pricePerKg), grams);

        // Sanity check of the test data itself: 'exact' really is price x grams / 1000.
        assertThat(new BigDecimal(pricePerKg).multiply(BigDecimal.valueOf(grams)).movePointLeft(3))
                .isEqualByComparingTo(exact);

        assertThat(line.getLineTotal()).isEqualTo(new BigDecimal(expected)); // isEqualTo also checks scale = 2
        assertThat(line.getLineTotal().scale()).isEqualTo(2);
    }

    @Test
    void weightedLineKeepsLabelPricePerKgAndWeight() {
        CartItem line = CartItem.weightedLine(1L, TOMATOES, "2001234012508", new BigDecimal("7.90"), 1250);

        assertThat(line.isWeighted()).isTrue();
        assertThat(line.getBarcode()).isEqualTo("2001234012508");
        assertThat(line.getUnitPrice()).isEqualByComparingTo("7.90");
        assertThat(line.getWeightGrams()).isEqualTo(1250);
        assertThat(line.getQuantity()).isEqualTo(1);
    }

    @Test
    void rejectsNonPositiveWeight() {
        assertThatThrownBy(() -> CartItem.weightedLine(1L, TOMATOES, "2001234000000", new BigDecimal("7.90"), 0))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void cannotAddUnitsToAWeightedLine() {
        CartItem line = CartItem.weightedLine(1L, TOMATOES, "2001234012508", new BigDecimal("7.90"), 1250);

        assertThatThrownBy(() -> line.addUnits(1)).isInstanceOf(IllegalStateException.class);
    }
}
