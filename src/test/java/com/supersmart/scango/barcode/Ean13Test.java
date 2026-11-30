package com.supersmart.scango.barcode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class Ean13Test {

    @Test
    void checkDigitOfKnownBarcodes() {
        // Widely published EAN-13 example (GS1 / Wikipedia): 400638133393 -> 1
        assertThat(Ean13.checkDigit("400638133393")).isEqualTo(1);
        // The task's example: 2001234012508.
        // odd positions 2+0+2+4+1+5 = 14, even positions (0+1+3+0+2+0) x 3 = 18, sum 32 -> 8
        assertThat(Ean13.checkDigit("200123401250")).isEqualTo(8);
    }

    @Test
    void checkDigitZeroWhenSumIsMultipleOfTen() {
        // 2004567002000: odd 2+0+5+7+0+0 = 14, even (0+4+6+0+2+0) x 3 = 36, sum 50 -> 0 (not 10)
        assertThat(Ean13.checkDigit("200456700200")).isEqualTo(0);
    }

    @Test
    void isValidAcceptsCorrectAndRejectsEveryOtherCheckDigit() {
        assertThat(Ean13.isValid("2001234012508")).isTrue();
        for (int wrong = 0; wrong <= 9; wrong++) {
            if (wrong != 8) {
                assertThat(Ean13.isValid("200123401250" + wrong)).as("check digit %d", wrong).isFalse();
            }
        }
    }

    /** The hand-computed labels used by WeightedScanIntegrationTest (runs without Docker). */
    @ParameterizedTest
    @ValueSource(strings = {"2001234012508", "2001234001502", "2004567002000", "2009999010005", "2001234000000"})
    void integrationTestLabelsHaveValidCheckDigits(String label) {
        assertThat(Ean13.isValid(label)).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "123", "20012340125", "2001234O1250", "2001234012508X"})
    void checkDigitRejectsInputThatIsNotTwelveDigits(String input) {
        assertThatThrownBy(() -> Ean13.checkDigit(input)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    void isValidIsFalseForNullAndWrongLength() {
        assertThat(Ean13.isValid(null)).isFalse();
        assertThat(Ean13.isValid("200123401250")).isFalse();
        assertThat(Ean13.isValid("20012340125080")).isFalse();
    }
}
