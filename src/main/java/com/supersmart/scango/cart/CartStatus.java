package com.supersmart.scango.cart;

public enum CartStatus {
    OPEN,
    /** Locked for payment: no more scans allowed. */
    CHECKOUT_IN_PROGRESS,
    PAID,
    ABANDONED
}
