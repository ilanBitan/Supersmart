package com.supersmart.scango.promotion;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.supersmart.scango.IntegrationTestBase;
import com.supersmart.scango.cart.Cart;
import com.supersmart.scango.cart.CartRepository;
import com.supersmart.scango.cart.CartStatus;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.client.TestRestTemplate;

/**
 * Promotions through the real API and DB, using the seeded promotions:
 *   1 "3 Bamba for 12"          store 1 only
 *   2 "10% off dairy"           all stores (includes the weighted deli cheese)
 *   3 "Expired: 50% off snacks" ended in 2025, must never apply
 */
class PromotionIntegrationTest extends IntegrationTestBase {

    static final String BAMBA = "7290000000015";
    static final String MILK = "7290000000022";
    static final String CHEESE_200G = "2004567002000";

    @Autowired
    TestRestTemplate http;
    @Autowired
    CartRepository carts;

    @Test
    void sevenBamba_twoPacksPlusOneAtFullPrice() {
        long cartId = newCart(1);

        JsonNode cart = null;
        for (int i = 0; i < 7; i++) {
            cart = scan(cartId, BAMBA).get("cart");
        }

        assertThat(cart.get("subtotal").decimalValue()).isEqualByComparingTo("34.30");
        assertThat(cart.get("appliedPromotions")).hasSize(1);
        JsonNode promo = cart.get("appliedPromotions").get(0);
        assertThat(promo.get("promotionId").asLong()).isEqualTo(1);
        assertThat(promo.get("name").asText()).isEqualTo("3 Bamba for 12");
        assertThat(promo.get("timesApplied").asInt()).isEqualTo(2);
        assertThat(promo.get("saving").decimalValue()).isEqualByComparingTo("5.40");
        assertThat(cart.get("totalDiscount").decimalValue()).isEqualByComparingTo("5.40");
        assertThat(cart.get("total").decimalValue()).isEqualByComparingTo("28.90");   // 2 x 12.00 + 4.90
    }

    @Test
    void store2_onlyAllStoresPromotionApplies_includingWeightedCheese_expiredNever() {
        long cartId = newCart(2);

        scan(cartId, BAMBA);
        scan(cartId, BAMBA);
        scan(cartId, BAMBA);                         // store-1 bundle and expired 50% must not apply
        scan(cartId, MILK);                          // 6.90 -> 10% = 0.69
        JsonNode cart = scan(cartId, CHEESE_200G).get("cart"); // 64.90 x 0.2 = 12.98 -> 10% = 1.298 -> 1.30

        assertThat(cart.get("appliedPromotions")).hasSize(1);
        JsonNode promo = cart.get("appliedPromotions").get(0);
        assertThat(promo.get("promotionId").asLong()).isEqualTo(2);
        assertThat(promo.get("timesApplied").asInt()).isEqualTo(2);
        assertThat(promo.get("saving").decimalValue()).isEqualByComparingTo("1.99");
        // subtotal 3 x 5.20 + 6.90 + 12.98 = 35.48
        assertThat(cart.get("subtotal").decimalValue()).isEqualByComparingTo("35.48");
        assertThat(cart.get("total").decimalValue()).isEqualByComparingTo("33.49");
    }

    @Test
    void scanOrderDoesNotChangeTheResult() {
        long first = newCart(1);
        long second = newCart(1);

        for (String barcode : List.of(BAMBA, BAMBA, BAMBA, BAMBA, MILK, CHEESE_200G)) {
            scan(first, barcode);
        }
        for (String barcode : List.of(CHEESE_200G, BAMBA, MILK, BAMBA, BAMBA, BAMBA)) {
            scan(second, barcode);
        }

        JsonNode a = getCart(first);
        JsonNode b = getCart(second);
        // Bamba 4 x 4.90 = 19.60, one pack -> 2.70; milk 0.65; cheese 11.98 -> 1.198 -> 1.20. Discount 4.55.
        assertThat(a.get("totalDiscount").decimalValue()).isEqualByComparingTo("4.55");
        assertThat(a.get("total").decimalValue()).isEqualByComparingTo("33.53");   // 38.08 - 4.55
        assertThat(b.get("appliedPromotions")).isEqualTo(a.get("appliedPromotions"));
        assertThat(b.get("subtotal")).isEqualTo(a.get("subtotal"));
        assertThat(b.get("totalDiscount")).isEqualTo(a.get("totalDiscount"));
        assertThat(b.get("total")).isEqualTo(a.get("total"));
    }

    private long newCart(long storeId) {
        return carts.save(new Cart(storeId, CartStatus.OPEN)).getId();
    }

    private JsonNode scan(long cartId, String barcode) {
        return http.postForEntity("/carts/" + cartId + "/items", Map.of("barcode", barcode), JsonNode.class).getBody();
    }

    private JsonNode getCart(long cartId) {
        return http.getForEntity("/carts/" + cartId, JsonNode.class).getBody();
    }
}
