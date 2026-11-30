package com.supersmart.scango.cart;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.supersmart.scango.IntegrationTestBase;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class WeightedScanIntegrationTest extends IntegrationTestBase {

    // Check digits computed by hand; WeightedBarcodeTest / Ean13Test verify them.
    static final String TOMATOES_1250G = "2001234012508";  // PLU 01234, 7.90/kg in store 1, 8.50/kg in store 2
    static final String TOMATOES_150G = "2001234001502";   // odd 2+0+2+4+0+5=13, even (0+1+3+0+1+0)x3=15, sum 28 -> 2
    static final String CHEESE_200G = "2004567002000";     // PLU 04567, 59.90/kg in store 1
    static final String UNKNOWN_PLU = "2009999010005";     // PLU 09999, 1000 g: odd 21, even 18x3=54, sum 75 -> 5
    static final String ZERO_WEIGHT = "2001234000000";     // valid check digit, 0 g
    static final String BAD_CHECK_DIGIT = "2001234012509";
    static final String BAMBA = "7290000000015";

    @Autowired
    TestRestTemplate http;
    @Autowired
    CartRepository carts;
    @Autowired
    CartItemRepository cartItems;

    @Test
    void scaleLabelCreatesWeightedLineWithStorePricePerKgRoundedHalfUp() {
        long cartId = newCart(1, CartStatus.OPEN);

        ResponseEntity<JsonNode> res = scan(cartId, TOMATOES_1250G);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.OK);
        JsonNode item = res.getBody().get("scannedItem");
        assertThat(item.get("barcode").asText()).isEqualTo(TOMATOES_1250G);
        assertThat(item.get("name").asText()).isEqualTo("Tomatoes");
        assertThat(item.get("type").asText()).isEqualTo("WEIGHTED");
        assertThat(item.get("weightKg").decimalValue()).isEqualByComparingTo("1.250");
        assertThat(item.has("quantity")).isFalse();
        assertThat(item.get("unitPrice").decimalValue()).isEqualByComparingTo("7.90");   // per kg
        assertThat(item.get("lineTotal").decimalValue()).isEqualByComparingTo("9.88");   // 9.875 -> 9.88
        assertThat(res.getBody().get("cart").get("total").decimalValue()).isEqualByComparingTo("9.88");
    }

    @Test
    void weightedPriceComesFromTheCartsStore() {
        long haifaCart = newCart(2, CartStatus.OPEN);

        JsonNode item = scan(haifaCart, TOMATOES_1250G).getBody().get("scannedItem");

        assertThat(item.get("unitPrice").decimalValue()).isEqualByComparingTo("8.50");
        assertThat(item.get("lineTotal").decimalValue()).isEqualByComparingTo("10.63"); // 10.625 -> 10.63
    }

    @Test
    void everyWeightedScanIsASeparateLineEvenWithTheSameLabel() {
        long cartId = newCart(1, CartStatus.OPEN);

        scan(cartId, TOMATOES_1250G);
        scan(cartId, BAMBA);
        scan(cartId, TOMATOES_1250G);   // a second bag that happens to weigh the same
        scan(cartId, TOMATOES_150G);
        scan(cartId, BAMBA);
        ResponseEntity<JsonNode> res = scan(cartId, CHEESE_200G);

        List<CartItem> lines = cartItems.findByCartIdOrderById(cartId);
        assertThat(lines).hasSize(5);  // 3 tomato lines + 1 cheese line + 1 merged Bamba line
        assertThat(lines.stream().filter(CartItem::isWeighted)).hasSize(4);
        assertThat(lines.stream().filter(l -> !l.isWeighted()).findFirst().orElseThrow().getQuantity()).isEqualTo(2);

        // 9.88 + 9.80 (2 x 4.90) + 9.88 + 1.19 + 11.98 = 42.73
        assertThat(res.getBody().get("cart").get("subtotal").decimalValue()).isEqualByComparingTo("42.73");
    }

    @Test
    void wrongCheckDigitIs400AndAddsNothing() {
        long cartId = newCart(1, CartStatus.OPEN);

        ResponseEntity<JsonNode> res = scan(cartId, BAD_CHECK_DIGIT);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(res.getBody().get("code").asText()).isEqualTo("INVALID_BARCODE");
        assertThat(cartItems.findByCartIdOrderById(cartId)).isEmpty();
    }

    @Test
    void zeroWeightIs400() {
        long cartId = newCart(1, CartStatus.OPEN);

        ResponseEntity<JsonNode> res = scan(cartId, ZERO_WEIGHT);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(res.getBody().get("code").asText()).isEqualTo("INVALID_BARCODE");
    }

    @Test
    void unknownPluIs404() {
        long cartId = newCart(1, CartStatus.OPEN);

        ResponseEntity<JsonNode> res = scan(cartId, UNKNOWN_PLU);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(res.getBody().get("code").asText()).isEqualTo("PRODUCT_NOT_FOUND");
    }

    @Test
    void weightedScanIntoCartInCheckoutIsRejected() {
        long cartId = newCart(1, CartStatus.CHECKOUT_IN_PROGRESS);

        ResponseEntity<JsonNode> res = scan(cartId, TOMATOES_1250G);

        assertThat(res.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(res.getBody().get("code").asText()).isEqualTo("CART_NOT_OPEN");
    }

    private long newCart(long storeId, CartStatus status) {
        return carts.save(new Cart(storeId, status)).getId();
    }

    private ResponseEntity<JsonNode> scan(long cartId, String barcode) {
        return http.postForEntity("/carts/" + cartId + "/items", Map.of("barcode", barcode), JsonNode.class);
    }
}
