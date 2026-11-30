package com.supersmart.scango.barcode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class WeightedBarcodeTest {

    @Test
    void parsesTheTaskExample() {
        WeightedBarcode label = WeightedBarcode.parse("2001234012508");

        assertThat(label.plu()).isEqualTo("01234");      // leading zero kept
        assertThat(label.weightGrams()).isEqualTo(1250);  // 1.250 kg
    }

    @Test
    void parsesSmallAndMaximumWeights() {
        // 2004567002000: PLU 04567, 200 g (check digit 0)
        assertThat(WeightedBarcode.parse("2004567002000")).isEqualTo(new WeightedBarcode("04567", 200));
        // 2001234999991: PLU 01234, 99999 g = the largest weight 5 digits can hold
        // odd 2+0+2+4+9+9 = 26, even (0+1+3+9+9+9) x 3 = 93, sum 119 -> check digit 1
        assertThat(WeightedBarcode.parse("2001234999991")).isEqualTo(new WeightedBarcode("01234", 99_999));
    }

    @Test
    void rejectsWrongCheckDigit() {
        assertThatThrownBy(() -> WeightedBarcode.parse("2001234012509"))
                .isInstanceOf(InvalidBarcodeException.class)
                .hasMessageContaining("check digit");
    }

    @Test
    void rejectsZeroWeightEvenWithValidCheckDigit() {
        // 2001234000000: odd 2+0+2+4+0+0 = 8, even (0+1+3+0+0+0) x 3 = 12, sum 20 -> check digit 0 (valid)
        assertThat(Ean13.isValid("2001234000000")).isTrue();
        assertThatThrownBy(() -> WeightedBarcode.parse("2001234000000"))
                .isInstanceOf(InvalidBarcodeException.class)
                .hasMessageContaining("Weight must be positive");
    }

    @Test
    void recognizesScaleLabelsByShapeOnly() {
        assertThat(WeightedBarcode.isScaleLabel("2001234012508")).isTrue();
        assertThat(WeightedBarcode.isScaleLabel("2001234012509")).isTrue();  // shape ok; parse() rejects it
        assertThat(WeightedBarcode.isScaleLabel("7290000000015")).isFalse(); // regular product barcode
        assertThat(WeightedBarcode.isScaleLabel("21012340125")).isFalse();   // too short
        assertThat(WeightedBarcode.isScaleLabel("2101234012508")).isFalse(); // prefix 21, not 20
        assertThat(WeightedBarcode.isScaleLabel("20012340125O8")).isFalse(); // letter O
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"7290000000015", "200123401250", "20012340125080", "2101234012508"})
    void parseRejectsAnythingThatIsNotAScaleLabel(String barcode) {
        assertThatThrownBy(() -> WeightedBarcode.parse(barcode))
                .isInstanceOf(InvalidBarcodeException.class)
                .hasMessageContaining("Not a scale label");
    }
}
