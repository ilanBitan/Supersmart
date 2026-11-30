-- Demo data for local runs. Fictional barcodes.
--
-- Repeatable Flyway migration (R__): it runs after all versioned migrations, and again whenever
-- this file's content changes. So it must be idempotent: every INSERT uses ON CONFLICT DO NOTHING.
--   * Re-running never duplicates rows and never overwrites data that already exists, including
--     carts and cart lines created while using the app.
--   * Consequence: editing an existing row here (e.g. changing a price) does NOT update a database
--     that already has that row. Add new rows instead, or reset the local DB (docker compose down -v).

INSERT INTO store (id, name) VALUES
    (1, 'Tel Aviv - Dizengoff'),
    (2, 'Haifa - Carmel')
ON CONFLICT DO NOTHING;

INSERT INTO product (id, barcode, name, category, type, plu) VALUES
    (1, '7290000000015', 'Bamba 80g',             'SNACKS', 'UNIT',     NULL),
    (2, '7290000000022', 'Milk 3% 1L',            'DAIRY',  'UNIT',     NULL),
    (3, '7290000000039', 'Cottage Cheese 5% 250g','DAIRY',  'UNIT',     NULL),
    (4, '7290000000046', 'Bread Whole Wheat',     'BAKERY', 'UNIT',     NULL),
    (5, '7290000000053', 'Tomatoes',              'PRODUCE','WEIGHTED', '01234'),
    (6, '7290000000060', 'Yellow Cheese (deli)',  'DAIRY',  'WEIGHTED', '04567')
ON CONFLICT DO NOTHING;   -- no target: skips a clash on the id, the barcode or the PLU

-- Same product, different price per store.
INSERT INTO store_price (store_id, product_id, price) VALUES
    (1, 1, 4.90), (2, 1, 5.20),
    (1, 2, 6.50), (2, 2, 6.90),
    (1, 3, 5.90), (2, 3, 6.10),
    (1, 4, 12.00),                 -- bread not sold in Haifa
    (1, 5, 7.90), (2, 5, 8.50),
    (1, 6, 59.90), (2, 6, 64.90)
ON CONFLICT (store_id, product_id) DO NOTHING;

INSERT INTO cart (id, store_id, status) VALUES
    (1, 1, 'OPEN'),
    (2, 1, 'CHECKOUT_IN_PROGRESS'),
    (3, 2, 'OPEN')
ON CONFLICT (id) DO NOTHING;

-- Promotions. Windows are fixed dates in Israel time: valid_from inclusive, valid_to exclusive.
INSERT INTO promotion (id, name, type, store_id, valid_from, valid_to, params) VALUES
    (1, '3 Bamba for 12', 'QUANTITY_FOR_PRICE', 1,
        '2026-01-01 00:00 Asia/Jerusalem', '2030-01-01 00:00 Asia/Jerusalem',
        '{"productId": 1, "quantity": 3, "price": 12.00}'),
    (2, '10% off dairy', 'PERCENT_OFF_CATEGORY', NULL,     -- all stores, includes weighted deli cheese
        '2026-01-01 00:00 Asia/Jerusalem', '2030-01-01 00:00 Asia/Jerusalem',
        '{"category": "DAIRY", "percent": 10}'),
    (3, 'Expired: 50% off snacks', 'PERCENT_OFF_CATEGORY', NULL,  -- ended; must never apply
        '2025-01-01 00:00 Asia/Jerusalem', '2025-02-01 00:00 Asia/Jerusalem',
        '{"category": "SNACKS", "percent": 50}')
ON CONFLICT (id) DO NOTHING;

-- Rows above were inserted with explicit ids, which does not advance the sequences.
-- Move each sequence past the highest id, but never backwards (carts created by the app may be higher).
SELECT setval('product_id_seq',   GREATEST((SELECT max(id) FROM product),   (SELECT last_value FROM product_id_seq)));
SELECT setval('cart_id_seq',      GREATEST((SELECT max(id) FROM cart),      (SELECT last_value FROM cart_id_seq)));
SELECT setval('promotion_id_seq', GREATEST((SELECT max(id) FROM promotion), (SELECT last_value FROM promotion_id_seq)));
