package com.supersmart.scango.cart.api;

/** The line that was added or updated by this scan, plus the full updated cart. */
public record ScanItemResponse(CartLineView scannedItem, CartView cart) {
}
