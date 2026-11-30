package com.supersmart.scango.catalog;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StorePriceRepository extends JpaRepository<StorePrice, Long> {

    Optional<StorePrice> findByStoreIdAndProductId(Long storeId, Long productId);
}
