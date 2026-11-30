package com.supersmart.scango.cart;

import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CartItemRepository extends JpaRepository<CartItem, Long> {

    List<CartItem> findByCartIdOrderById(Long cartId);

    /** The single UNIT line for a product in a cart (weighted lines are never merged). */
    @Query("select i from CartItem i where i.cartId = :cartId and i.productId = :productId and i.weightGrams is null")
    Optional<CartItem> findUnitLine(@Param("cartId") Long cartId, @Param("productId") Long productId);
}
