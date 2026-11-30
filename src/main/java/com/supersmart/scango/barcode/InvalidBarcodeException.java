package com.supersmart.scango.barcode;

/** The barcode has the right shape to be parsed but its content is invalid (check digit, weight). */
public class InvalidBarcodeException extends RuntimeException {

    public InvalidBarcodeException(String message) {
        super(message);
    }
}
