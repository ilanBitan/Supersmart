package com.supersmart.scango.promotion;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Objects;
import org.hibernate.annotations.Immutable;

/**
 * A promotion row. Read-only for this service (promotions are managed elsewhere).
 * params is the type-specific JSON, parsed and validated by the matching {@link PromotionRule}.
 */
@Entity
@Immutable
@Table(name = "promotion")
public class Promotion {

    @Id
    private Long id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private String type;

    /** Null = all stores. */
    @Column(name = "store_id")
    private Long storeId;

    @Column(name = "valid_from", nullable = false)
    private Instant validFrom;

    /** Exclusive. */
    @Column(name = "valid_to", nullable = false)
    private Instant validTo;

    /** JSONB in the DB; read as its JSON text. */
    @Column(nullable = false, columnDefinition = "jsonb")
    private String params;

    protected Promotion() {
    }

    public Promotion(Long id, String name, String type, Long storeId, Instant validFrom, Instant validTo, String params) {
        this.id = Objects.requireNonNull(id);
        this.name = name;
        this.type = type;
        this.storeId = storeId;
        this.validFrom = validFrom;
        this.validTo = validTo;
        this.params = params;
    }

    /** Active for this store at this moment: valid_from <= now < valid_to, and this store or all stores. */
    public boolean isActiveFor(long storeId, Instant now) {
        boolean storeMatches = this.storeId == null || this.storeId == storeId;
        return storeMatches && !now.isBefore(validFrom) && now.isBefore(validTo);
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getType() {
        return type;
    }

    public Long getStoreId() {
        return storeId;
    }

    public Instant getValidFrom() {
        return validFrom;
    }

    public Instant getValidTo() {
        return validTo;
    }

    public String getParams() {
        return params;
    }
}
