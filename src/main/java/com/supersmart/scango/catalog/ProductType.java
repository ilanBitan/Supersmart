package com.supersmart.scango.catalog;

public enum ProductType {
    /** Sold per unit; price is per unit. */
    UNIT,
    /** Sold by weight; price is per kg, scanned via a scale label barcode (prefix 20). */
    WEIGHTED
}
