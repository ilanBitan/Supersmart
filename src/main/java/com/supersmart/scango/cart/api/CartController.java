package com.supersmart.scango.cart.api;

import com.supersmart.scango.cart.CartService;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/carts")
public class CartController {

    private final CartService cartService;

    public CartController(CartService cartService) {
        this.cartService = cartService;
    }

    /** Returns 200 both when a new line is created and when an existing line's quantity grows. */
    @PostMapping("/{cartId}/items")
    public ScanItemResponse scan(@PathVariable long cartId, @Valid @RequestBody ScanItemRequest request) {
        return cartService.scan(cartId, request.barcode());
    }

    @GetMapping("/{cartId}")
    public CartView get(@PathVariable long cartId) {
        return cartService.getCart(cartId);
    }
}
