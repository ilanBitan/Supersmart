package com.supersmart.scango.barcode;

/**
 * A scale label barcode, printed when a product is weighed:
 * <pre>
 *  digits 1-2   "20"             fixed prefix
 *  digits 3-7   PLU              5 digits, keeps leading zeros
 *  digits 8-12  weight in grams  5 digits (max 99.999 kg)
 *  digit  13    EAN-13 check digit
 * </pre>
 * Example: 2001234012508 = PLU 01234, 1250 g.
 */
public record WeightedBarcode(String plu, int weightGrams) {

    static final String PREFIX = "20";

    /**
     * True if the barcode has the shape of a scale label (13 digits starting with 20).
     * GS1 reserves prefix 20-29 for in-store use, so no regular product barcode starts with 20.
     * Says nothing about whether the label is valid; {@link #parse} checks that.
     */
    public static boolean isScaleLabel(String barcode) {
        return barcode != null && barcode.length() == 13 && barcode.startsWith(PREFIX) && barcode.chars().allMatch(Character::isDigit);
    }

    public static WeightedBarcode parse(String barcode) {
        if (!isScaleLabel(barcode)) {
            throw new InvalidBarcodeException("Not a scale label barcode (expected 13 digits starting with 20): " + barcode);
        }
        if (!Ean13.isValid(barcode)) {
            throw new InvalidBarcodeException("Invalid EAN-13 check digit in barcode " + barcode);
        }
        String plu = barcode.substring(2, 7);
        int grams = Integer.parseInt(barcode.substring(7, 12));
        if (grams <= 0) {
            throw new InvalidBarcodeException("Weight must be positive in barcode " + barcode);
        }
        return new WeightedBarcode(plu, grams);
    }
}
