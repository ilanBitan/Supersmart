package com.supersmart.scango.cart;

import com.supersmart.scango.catalog.Product;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/**
 * One line in a cart. Name, category and price are copied from the catalog at scan time,
 * so later catalog/price changes never change what the shopper already saw.
 */
@Entity
@Table(name = "cart_item")
public class CartItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "cart_id", nullable = false)
    private Long cartId;

    @Column(name = "product_id", nullable = false)
    private Long productId;

    @Column(nullable = false, length = 14)
    private String barcode;

    @Column(name = "product_name", nullable = false)
    private String productName;

    @Column(nullable = false)
    private String category;

    /** Per unit for UNIT lines, per kg for weighted lines. Fixed at scan time. */
    @Column(name = "unit_price", nullable = false, precision = 12, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false)
    private int quantity;

    /** Null for UNIT lines. */
    @Column(name = "weight_grams")
    private Integer weightGrams;

    @Column(name = "line_total", nullable = false, precision = 12, scale = 2)
    private BigDecimal lineTotal;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected CartItem() {
    }

    public static CartItem unitLine(Long cartId, Product product, BigDecimal unitPrice) {
        CartItem item = new CartItem();
        item.cartId = cartId;
        item.productId = product.getId();
        item.barcode = product.getBarcode();
        item.productName = product.getName();
        item.category = product.getCategory();
        item.unitPrice = unitPrice;
        item.quantity = 1;
        item.createdAt = Instant.now();
        item.updatedAt = item.createdAt;
        item.recalculate();
        return item;
    }

    /**
     * A weighted line: always a new line, quantity 1, unitPrice = price per kg.
     * Stores the scanned scale label as the barcode (it identifies this bag; the product's own
     * barcode is reachable via productId).
     */
    public static CartItem weightedLine(Long cartId, Product product, String scaleLabel, BigDecimal pricePerKg, int weightGrams) {
        if (weightGrams <= 0) {
            throw new IllegalArgumentException("weightGrams must be positive: " + weightGrams);
        }
        CartItem item = new CartItem();
        item.cartId = cartId;
        item.productId = product.getId();
        item.barcode = scaleLabel;
        item.productName = product.getName();
        item.category = product.getCategory();
        item.unitPrice = pricePerKg;
        item.quantity = 1;
        item.weightGrams = weightGrams;
        item.createdAt = Instant.now();
        item.updatedAt = item.createdAt;
        // Rounding: price per kg x grams / 1000 is computed exactly (BigDecimal, no rounding yet),
        // then rounded ONCE, per line, to agorot with HALF_UP. HALF_UP is the "school" rounding
        // shoppers expect and can check by hand: 1.250 kg x 7.90 = 9.875 -> 9.88.
        // Rounding per line (not per cart) means the receipt lines always add up to the subtotal.
        item.lineTotal = pricePerKg
                .multiply(BigDecimal.valueOf(weightGrams))
                .movePointLeft(3)
                .setScale(2, RoundingMode.HALF_UP);
        return item;
    }

    /** Adds units to a UNIT line, keeping the price captured on the first scan. */
    public void addUnits(int units) {
        if (weightGrams != null) {
            throw new IllegalStateException("Cannot add units to a weighted line " + id);
        }
        this.quantity += units;
        this.updatedAt = Instant.now();
        recalculate();
    }

    private void recalculate() {
        // price (2 decimals) x integer quantity is exact; setScale only fixes the scale to 2.
        this.lineTotal = unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(2, RoundingMode.UNNECESSARY);
    }

    public boolean isWeighted() {
        return weightGrams != null;
    }

    public Long getId() {
        return id;
    }

    public Long getCartId() {
        return cartId;
    }

    public Long getProductId() {
        return productId;
    }

    public String getBarcode() {
        return barcode;
    }

    public String getProductName() {
        return productName;
    }

    public String getCategory() {
        return category;
    }

    public BigDecimal getUnitPrice() {
        return unitPrice;
    }

    public int getQuantity() {
        return quantity;
    }

    public Integer getWeightGrams() {
        return weightGrams;
    }

    public BigDecimal getLineTotal() {
        return lineTotal;
    }
}
