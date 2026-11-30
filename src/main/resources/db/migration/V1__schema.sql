-- Money: NUMERIC(12,2) in shekels (exact decimal, 2 places = agorot). Mapped to BigDecimal.

CREATE TABLE store (
    id   BIGINT PRIMARY KEY,
    name VARCHAR(100) NOT NULL
);

CREATE TABLE product (
    id       BIGSERIAL PRIMARY KEY,
    barcode  VARCHAR(14)  NOT NULL,
    name     VARCHAR(200) NOT NULL,
    category VARCHAR(50)  NOT NULL,
    type     VARCHAR(10)  NOT NULL CHECK (type IN ('UNIT', 'WEIGHTED')),
    plu      VARCHAR(5) CHECK (plu ~ '^[0-9]{5}$'),
    CONSTRAINT uq_product_barcode UNIQUE (barcode),
    -- Every weighted product must have a PLU, unit products must not.
    CONSTRAINT ck_product_plu CHECK ((type = 'WEIGHTED') = (plu IS NOT NULL))
);
CREATE UNIQUE INDEX uq_product_plu ON product (plu) WHERE plu IS NOT NULL;

-- Price is per store. For UNIT products it is the price per unit, for WEIGHTED it is per kg.
CREATE TABLE store_price (
    id         BIGSERIAL PRIMARY KEY,
    store_id   BIGINT        NOT NULL REFERENCES store (id),
    product_id BIGINT        NOT NULL REFERENCES product (id),
    price      NUMERIC(12,2) NOT NULL CHECK (price >= 0),
    -- Also the index behind the hot lookup "price of product X in store Y".
    CONSTRAINT uq_store_price UNIQUE (store_id, product_id)
);

CREATE TABLE cart (
    id         BIGSERIAL PRIMARY KEY,
    store_id   BIGINT      NOT NULL REFERENCES store (id),
    status     VARCHAR(30) NOT NULL CHECK (status IN ('OPEN', 'CHECKOUT_IN_PROGRESS', 'PAID', 'ABANDONED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX ix_cart_store ON cart (store_id);

-- One row per cart line. Name and price are copied at scan time: the shopper pays what they saw,
-- even if the catalog price changes later.
CREATE TABLE cart_item (
    id           BIGSERIAL PRIMARY KEY,
    cart_id      BIGINT        NOT NULL REFERENCES cart (id),
    product_id   BIGINT        NOT NULL REFERENCES product (id),
    barcode      VARCHAR(14)   NOT NULL,
    product_name VARCHAR(200)  NOT NULL,
    category     VARCHAR(50)   NOT NULL,
    unit_price   NUMERIC(12,2) NOT NULL CHECK (unit_price >= 0),
    quantity     INT           NOT NULL CHECK (quantity > 0),
    weight_grams INT                    CHECK (weight_grams > 0),  -- NULL for UNIT lines
    line_total   NUMERIC(12,2) NOT NULL CHECK (line_total >= 0),
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at   TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX ix_cart_item_cart ON cart_item (cart_id);
-- Safety net under the cart lock: a cart can never hold two lines for the same UNIT product.
-- If the locking were ever broken, a lost update would surface as a constraint error instead
-- of a silent duplicate line.
CREATE UNIQUE INDEX uq_cart_item_unit_line ON cart_item (cart_id, product_id) WHERE weight_grams IS NULL;
