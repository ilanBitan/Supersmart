-- A promotion offered in one store (store_id) or in all stores (store_id NULL),
-- active from valid_from (inclusive) to valid_to (exclusive).
-- type selects the PromotionRule that understands params; there is deliberately no CHECK on type,
-- so adding a new promotion type needs a new rule class, not a schema change.
CREATE TABLE promotion (
    id         BIGSERIAL PRIMARY KEY,
    name       VARCHAR(200) NOT NULL,
    type       VARCHAR(40)  NOT NULL,
    store_id   BIGINT REFERENCES store (id),
    valid_from TIMESTAMPTZ  NOT NULL,
    valid_to   TIMESTAMPTZ  NOT NULL,
    params     JSONB        NOT NULL,
    CONSTRAINT ck_promotion_window CHECK (valid_from < valid_to)
);
-- "Promotions for store X (or all stores) that have not ended yet".
CREATE INDEX ix_promotion_store_valid_to ON promotion (store_id, valid_to);
