package com.supersmart.scango.error;

import org.springframework.http.HttpStatus;

/** Business error with a stable machine-readable code and an HTTP status. */
public class ApiException extends RuntimeException {

    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getCode() {
        return code;
    }

    public static ApiException cartNotFound(long cartId) {
        return new ApiException(HttpStatus.NOT_FOUND, "CART_NOT_FOUND", "Cart " + cartId + " not found");
    }

    public static ApiException cartNotOpen(long cartId, Object status) {
        return new ApiException(HttpStatus.CONFLICT, "CART_NOT_OPEN",
                "Cart " + cartId + " is " + status + "; items can only be scanned into an OPEN cart");
    }

    public static ApiException productNotFound(String barcode) {
        return new ApiException(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND", "No product with barcode " + barcode);
    }

    public static ApiException pluNotFound(String plu, String barcode) {
        return new ApiException(HttpStatus.NOT_FOUND, "PRODUCT_NOT_FOUND",
                "No weighted product with PLU " + plu + " (barcode " + barcode + ")");
    }

    public static ApiException productNotSoldInStore(String barcode, long storeId) {
        return new ApiException(HttpStatus.NOT_FOUND, "PRODUCT_NOT_SOLD_IN_STORE",
                "Product " + barcode + " has no price in store " + storeId);
    }

    public static ApiException weightedProductNeedsScaleLabel(String barcode) {
        return new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "WEIGHT_REQUIRED",
                "Product " + barcode + " is sold by weight; scan the scale label barcode instead");
    }
}
