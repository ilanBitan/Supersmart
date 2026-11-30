package com.supersmart.scango.catalog;

import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByBarcode(String barcode);

    /** Only WEIGHTED products have a PLU (DB CHECK constraint), so a hit is always weighted. */
    Optional<Product> findByPlu(String plu);
}
