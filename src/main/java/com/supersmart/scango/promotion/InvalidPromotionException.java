package com.supersmart.scango.promotion;

public class InvalidPromotionException extends RuntimeException {

    public InvalidPromotionException(String message) {
        super(message);
    }

    public InvalidPromotionException(String message, Throwable cause) {
        super(message, cause);
    }
}
