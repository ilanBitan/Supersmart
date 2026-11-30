package com.supersmart.scango.cart;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.supersmart.scango.IntegrationTestBase;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class ScanUnitItemIntegrationTest extends IntegrationTestBase {

    // Seed data (src/main/resources/db/seed): Bamba = 4.90 in store 1, 5.20 in store 2.
    static final String BAMBA = "7290000000015";
    static final String MILK = "7290000000022";
    static final String BREAD = "7290000000046";      // priced only in store 1
    static final String TOMATOES = "7290000000053";   // WEIGHTED
    static final long STORE_TLV = 1;
    static final long STORE_HAIFA = 2;

    @Autowired
    TestRestTemplate http;
    @Autowired
    CartRepository carts;
    @Autowired
    CartItemRepository cartItems;

    @Test
    void firstScanCreatesLineWithStorePrice() {
        long cartId = newCart(STORE_TLV, CartStatus.OPEN);

        ResponseEntity<JsonNode> res = scan(cartId, BAMBA);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode item = res.getBody().get("scannedItem");
        assertThat(item.get("barcode").asText()).isEqualTo(BAMBA);
        assertThat(item.get("name").asText()).isEqualTo("Bamba 80g");
        assertThat(item.get("type").asText()).isEqualTo("UNIT");
        assertThat(item.get("quantity").asInt()).isEqualTo(1);
        assertThat(item.get("unitPrice").decimalValue()).isEqualByComparingTo("4.90");
        assertThat(item.get("lineTotal").decimalValue()).isEqualByComparingTo("4.90");

        JsonNode cart = res.getBody().get("cart");
        assertThat(cart.get("items")).hasSize(1);
        assertThat(cart.get("subtotal").decimalValue()).isEqualByComparingTo("4.90");
        assertThat(cart.get("totalDiscount").decimalValue()).isEqualByComparingTo("0.00");
        assertThat(cart.get("total").decimalValue()).isEqualByComparingTo("4.90");
    }

    @Test
    void sameProductUsesThePriceOfTheCartsStore() {
        long haifaCart = newCart(STORE_HAIFA, CartStatus.OPEN);

        JsonNode item = scan(haifaCart, BAMBA).getBody().get("scannedItem");

        assertThat(item.get("unitPrice").decimalValue()).isEqualByComparingTo("5.20");
    }

    @Test
    void rescanOfUnitProductIncrementsTheSameLine() {
        long cartId = newCart(STORE_TLV, CartStatus.OPEN);

        scan(cartId, BAMBA);
        scan(cartId, MILK);
        ResponseEntity<JsonNode> res = scan(cartId, BAMBA);

        JsonNode item = res.getBody().get("scannedItem");
        assertThat(item.get("quantity").asInt()).isEqualTo(2);
        assertThat(item.get("lineTotal").decimalValue()).isEqualByComparingTo("9.80");
        JsonNode cart = res.getBody().get("cart");
        assertThat(cart.get("items")).hasSize(2);
        assertThat(cart.get("subtotal").decimalValue()).isEqualByComparingTo("16.30"); // 9.80 + 6.50
    }

    /**
     * 20 scans of the same product race on the same cart. Without the cart row lock, two
     * transactions both see "no line yet" and both insert (unique index violation), or both read
     * quantity N and write N+1 (lost update). With the lock, all 20 succeed, one after the other.
     */
    @Test
    void twentyConcurrentScansOfSameProductSumToTwenty() throws Exception {
        long cartId = newCart(STORE_TLV, CartStatus.OPEN);
        int scans = 20;
        ExecutorService pool = Executors.newFixedThreadPool(scans);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<ResponseEntity<JsonNode>>> results = new ArrayList<>();
        try {
            for (int i = 0; i < scans; i++) {
                results.add(pool.submit(() -> {
                    start.await();          // release all threads at once to maximize overlap
                    return scan(cartId, BAMBA);
                }));
            }
            start.countDown();
            for (Future<ResponseEntity<JsonNode>> r : results) {
                assertThat(r.get(30, TimeUnit.SECONDS).getStatusCode()).isEqualTo(HttpStatus.OK);
            }
        } finally {
            pool.shutdownNow();
        }

        // Check the database itself, not just the API responses.
        List<CartItem> lines = cartItems.findByCartIdOrderById(cartId);
        assertThat(lines).hasSize(1);
        assertThat(lines.get(0).getQuantity()).isEqualTo(20);
        assertThat(lines.get(0).getLineTotal()).isEqualByComparingTo(new BigDecimal("98.00")); // 20 x 4.90

        JsonNode cart = http.getForEntity("/carts/" + cartId, JsonNode.class).getBody();
        assertThat(cart.get("subtotal").decimalValue()).isEqualByComparingTo("98.00");
        // Seeded promotion 1 "3 Bamba for 12" (store 1): 6 packs x 2.70 = 16.20 off, 2 units at full price.
        assertThat(cart.get("totalDiscount").decimalValue()).isEqualByComparingTo("16.20");
        assertThat(cart.get("total").decimalValue()).isEqualByComparingTo("81.80");
    }

    @Test
    void scanIntoCartInCheckoutIsRejected() {
        long cartId = newCart(STORE_TLV, CartStatus.CHECKOUT_IN_PROGRESS);

        ResponseEntity<JsonNode> res = scan(cartId, BAMBA);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(res.getBody().get("code").asText()).isEqualTo("CART_NOT_OPEN");
        assertThat(cartItems.findByCartIdOrderById(cartId)).isEmpty();
    }

    @Test
    void unknownCartIs404() {
        ResponseEntity<JsonNode> res = scan(999_999, BAMBA);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(res.getBody().get("code").asText()).isEqualTo("CART_NOT_FOUND");
    }

    @Test
    void unknownBarcodeIs404() {
        long cartId = newCart(STORE_TLV, CartStatus.OPEN);

        ResponseEntity<JsonNode> res = scan(cartId, "7290000009999");

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(res.getBody().get("code").asText()).isEqualTo("PRODUCT_NOT_FOUND");
    }

    @Test
    void productWithoutPriceInTheCartsStoreIs404() {
        long haifaCart = newCart(STORE_HAIFA, CartStatus.OPEN);

        ResponseEntity<JsonNode> res = scan(haifaCart, BREAD);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(res.getBody().get("code").asText()).isEqualTo("PRODUCT_NOT_SOLD_IN_STORE");
    }

    @Test
    void weightedProductOwnBarcodeIsRejected() {
        long cartId = newCart(STORE_TLV, CartStatus.OPEN);

        ResponseEntity<JsonNode> res = scan(cartId, TOMATOES);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(res.getBody().get("code").asText()).isEqualTo("WEIGHT_REQUIRED");
    }

    @Test
    void malformedBarcodeIs400WithFieldError() {
        long cartId = newCart(STORE_TLV, CartStatus.OPEN);

        ResponseEntity<JsonNode> res = scan(cartId, "abc");

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(res.getBody().get("code").asText()).isEqualTo("VALIDATION_ERROR");
        assertThat(res.getBody().get("fieldErrors").get(0).get("field").asText()).isEqualTo("barcode");
    }

    private long newCart(long storeId, CartStatus status) {
        return carts.save(new Cart(storeId, status)).getId();
    }

    private ResponseEntity<JsonNode> scan(long cartId, String barcode) {
        return http.postForEntity("/carts/" + cartId + "/items", Map.of("barcode", barcode), JsonNode.class);
    }
}
