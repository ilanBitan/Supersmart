package com.supersmart.scango.barcode;

/** EAN-13 check digit. */
public final class Ean13 {

    private Ean13() {
    }

    /**
     * Check digit for the first 12 digits: weight the digits 1,3,1,3,... from the left,
     * sum them, and return the amount that brings the sum up to the next multiple of 10.
     */
    public static int checkDigit(String first12) {
        if (first12 == null || !first12.matches("\\d{12}")) {
            throw new IllegalArgumentException("Expected 12 digits, got: " + first12);
        }
        int sum = 0;
        for (int i = 0; i < 12; i++) {
            int digit = first12.charAt(i) - '0';
            sum += (i % 2 == 0) ? digit : digit * 3;
        }
        return (10 - sum % 10) % 10;
    }

    public static boolean isValid(String barcode) {
        return barcode != null
                && barcode.matches("\\d{13}")
                && checkDigit(barcode.substring(0, 12)) == barcode.charAt(12) - '0';
    }
}
