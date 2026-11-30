package com.supersmart.scango.cart;

import com.supersmart.scango.barcode.WeightedBarcode;
import com.supersmart.scango.cart.api.CartLineView;
import com.supersmart.scango.cart.api.CartView;
import com.supersmart.scango.cart.api.ScanItemResponse;
import com.supersmart.scango.catalog.Product;
import com.supersmart.scango.catalog.ProductRepository;
import com.supersmart.scango.catalog.ProductType;
import com.supersmart.scango.catalog.StorePrice;
import com.supersmart.scango.catalog.StorePriceRepository;
import com.supersmart.scango.error.ApiException;
import com.supersmart.scango.promotion.PricedLine;
import com.supersmart.scango.promotion.PromotionEngine;
import com.supersmart.scango.promotion.PromotionRepository;
import com.supersmart.scango.promotion.PromotionResult;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class CartService {

    private final CartRepository carts;
    private final CartItemRepository cartItems;
    private final ProductRepository products;
    private final StorePriceRepository prices;
    private final PromotionRepository promotions;
    private final PromotionEngine promotionEngine;
    private final Clock clock;

    public CartService(CartRepository carts, CartItemRepository cartItems,
                       ProductRepository products, StorePriceRepository prices,
                       PromotionRepository promotions, PromotionEngine promotionEngine, Clock clock) {
        this.carts = carts;
        this.cartItems = cartItems;
        this.products = products;
        this.prices = prices;
        this.promotions = promotions;
        this.promotionEngine = promotionEngine;
        this.clock = clock;
    }

    /**
     * Scans one item into a cart.
     * <p>
     * Concurrency: the first statement locks the cart row (SELECT ... FOR UPDATE). Any other scan
     * (or a checkout that changes the status) for the same cart, on any pod, waits here until this
     * transaction commits. So the status check, the "find existing line" read and the
     * insert/increment below happen as one atomic step per cart, and no update is lost.
     * Different carts never block each other.
     */
    @Transactional
    public ScanItemResponse scan(long cartId, String barcode) {
        // Pure input validation (check digit, weight) runs before the lock: a bad label never waits for
        // or holds the cart lock, and is reported as 400 INVALID_BARCODE regardless of the cart's state.
        WeightedBarcode label = WeightedBarcode.isScaleLabel(barcode) ? WeightedBarcode.parse(barcode) : null;

        Cart cart = carts.findByIdForUpdate(cartId).orElseThrow(() -> ApiException.cartNotFound(cartId));
        if (!cart.isOpen()) {
            throw ApiException.cartNotOpen(cartId, cart.getStatus());
        }

        CartItem line = (label != null)
                ? addWeightedLine(cart, barcode, label)
                : addOrIncrementUnitLine(cart, barcode);

        cart.touch();
        cartItems.flush(); // surface constraint violations here, inside the transaction, not at commit

        return new ScanItemResponse(CartLineView.from(line), buildView(cart));
    }

    /** Scale label: every scan is a new line (two bags of tomatoes = two lines). */
    private CartItem addWeightedLine(Cart cart, String barcode, WeightedBarcode label) {
        Product product = products.findByPlu(label.plu())
                .orElseThrow(() -> ApiException.pluNotFound(label.plu(), barcode));
        StorePrice pricePerKg = priceInStore(cart, product, barcode);
        return cartItems.save(CartItem.weightedLine(cart.getId(), product, barcode, pricePerKg.getPrice(), label.weightGrams()));
    }

    /** Regular barcode: one line per product, a repeat scan adds 1 to its quantity. */
    private CartItem addOrIncrementUnitLine(Cart cart, String barcode) {
        Product product = products.findByBarcode(barcode).orElseThrow(() -> ApiException.productNotFound(barcode));
        if (product.getType() == ProductType.WEIGHTED) {
            // A weighted product's own barcode carries no weight; it must be scanned via its scale label.
            throw ApiException.weightedProductNeedsScaleLabel(barcode);
        }
        StorePrice price = priceInStore(cart, product, barcode);
        return cartItems.findUnitLine(cart.getId(), product.getId())
                .map(existing -> {
                    existing.addUnits(1);
                    return existing;
                })
                .orElseGet(() -> cartItems.save(CartItem.unitLine(cart.getId(), product, price.getPrice())));
    }

    /** The price in the cart's store right now; it is copied onto the line. */
    private StorePrice priceInStore(Cart cart, Product product, String barcode) {
        return prices.findByStoreIdAndProductId(cart.getStoreId(), product.getId())
                .orElseThrow(() -> ApiException.productNotSoldInStore(barcode, cart.getStoreId()));
    }

    @Transactional(readOnly = true)
    public CartView getCart(long cartId) {
        Cart cart = carts.findById(cartId).orElseThrow(() -> ApiException.cartNotFound(cartId));
        return buildView(cart);
    }

    private CartView buildView(Cart cart) {
        List<CartItem> items = cartItems.findByCartIdOrderById(cart.getId());
        BigDecimal subtotal = items.stream()
                .map(CartItem::getLineTotal)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        // Promotions active right now, applied to the prices STORED on the lines (not today's catalog prices).
        // Computed on every read, never stored. Inside scan() this still runs under the cart lock, so the
        // response matches exactly what is committed.
        Instant now = clock.instant();
        PromotionResult promo = promotionEngine.apply(
                cart.getStoreId(), now,
                items.stream().map(PricedLine::from).toList(),
                promotions.findActive(cart.getStoreId(), now));
        List<CartView.AppliedPromotionView> applied = promo.applied().stream()
                .map(a -> new CartView.AppliedPromotionView(a.promotionId(), a.name(), a.timesApplied(), a.saving()))
                .toList();
        return new CartView(
                cart.getId(),
                cart.getStoreId(),
                cart.getStatus(),
                items.stream().map(CartLineView::from).toList(),
                subtotal,
                applied,
                promo.totalDiscount(),
                subtotal.subtract(promo.totalDiscount()));
    }
}
