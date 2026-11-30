package com.supersmart.scango.promotion;

import java.time.Instant;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface PromotionRepository extends JpaRepository<Promotion, Long> {

    /** Promotions of this store or of all stores, active at {@code now} (valid_from inclusive, valid_to exclusive). */
    @Query("""
            select p from Promotion p
            where (p.storeId = :storeId or p.storeId is null)
              and p.validFrom <= :now and p.validTo > :now
            order by p.id""")
    List<Promotion> findActive(@Param("storeId") long storeId, @Param("now") Instant now);
}
