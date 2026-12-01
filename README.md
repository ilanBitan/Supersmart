# Supersmart Scan & Go – Scan Item API

Spring Boot 3.3.5 · Java 17 · JPA/Hibernate · PostgreSQL 16 · Flyway · Testcontainers · Maven wrapper (Maven 3.9.9)

This is a backend service for adding a scanned product to a shopping cart. It handles scanning **unit items** and
**weighted items (scale label barcodes)** into an existing OPEN cart. It applies the best combination of active
**promotions** to the cart.

## Current status

| | |
|---|---|
| **Passed: full suite** | `.\mvnw.cmd clean test` in PowerShell with Docker running, on 2026-12-01: **77 tests, 0 failures, 0 errors, 0 skipped**, according to the reports in `target/surefire-reports`. |
| **Unit tests (57)** | `Ean13Test` (14), `WeightedBarcodeTest` (11), `WeightedLineRoundingTest` (12), `PromotionEngineTest` (20). These need no Docker. |
| **Integration tests (20)** | Run against PostgreSQL 16 in Testcontainers: `ScanUnitItemIntegrationTest` (10), `WeightedScanIntegrationTest` (7), `PromotionIntegrationTest` (3). This includes the **20 concurrent scans** test (passed in 4.5 s) and promotions end to end with the seeded promotions. |
| **Observed in that run's logs** | Flyway applied `V1 - schema`, `V2 - promotions` and the repeatable `seed demo data` ("Successfully applied 3 migrations… now at version v2"). Hibernate `ddl-auto=validate` accepted every entity mapping, including `promotion.params` as `jsonb`, because the Spring context started and the promotion tests read the seeded promotions. There were no `CART_BUSY` lock timeouts and no data-integrity errors. |
| **Manual demo (passed)** | On 2026-12-01, with the app running from PowerShell, `POST /carts/1/items` with Bamba (`7290000000015`) was sent three times using the `Invoke-RestMethod` command under "Try one scan". All three responses had **`lineId` 1**, and `quantity` went **1 → 2 → 3**. Line totals were **4.90, 9.80 and 14.70**, and cart totals were **4.90, 9.80 and 12.00**. The third scan applied "3 Bamba for 12" **once**, with a **2.70** discount, bringing the subtotal of 14.70 to 12.00. |
| **Manual run (started)** | On 2026-12-01, `.\mvnw.cmd spring-boot:run` in PowerShell started the compose Postgres as `127.0.0.1:5433->5432`. Flyway logged `Database: jdbc:postgresql://127.0.0.1:5433/scango (PostgreSQL 16.16)` and applied `V1`, `V2` and the seed. The app started on port 8080, and `GET /carts/1` returned `200` with an empty OPEN cart. The first attempt had failed because host port 5432 was already taken by another project's Postgres container, which is why the host port is now 5433. |
| **Final review scans (passed)** | On 2026-12-01, a clean checkout of `f12db34` passed the full suite (77/77). Run from that checkout on port 8081, because 8080 was taken by another running instance, it also passed these scans. **Weighted:** label `2001234012508` into cart 3 (store 2) gave a `WEIGHTED` line, 1.250 kg × 8.50/kg = **10.63**. **Rejected:** a scan into cart 2 returned **HTTP 409** with `"code":"CART_NOT_OPEN"` and the message *"Cart 2 is CHECKOUT_IN_PROGRESS; items can only be scanned into an OPEN cart"*, and cart 2 stayed empty. Also seen: a unit scan in store 2 at 5.20, and "10% off dairy" saving 0.69 on milk. |
| **README startup and examples (passed)** | On 2026-12-01, from a clean checkout of `f12db34` with this README, the steps under "Run it" started PostgreSQL (`127.0.0.1:5433`) and the app on **port 8080**. The examples were then copied from this README and run without changes. **Weighted scan into cart 1:** added one new line, `WEIGHTED` 1.250 kg × 7.90/kg = **9.88**; the cart's existing line was unchanged and its subtotal rose by exactly 9.88. **Rejected scan into cart 2:** printed `HTTP 409` and the `CART_NOT_OPEN` body, and cart 2 stayed empty. |
| **Lock check (passed)** | The 20-concurrent-scans test was run 3 times on 2026-12-01. **With the lock:** passed. **With only `@Lock(PESSIMISTIC_WRITE)` removed:** failed with `expected: 200 OK but was: 409 CONFLICT`; the log shows 9 scans rejected by the unique index `uq_cart_item_unit_line`. **Lock restored:** passed. |
| **Mutation checks (passed)** | Each mistake below was introduced on purpose, caught by the tests, then reverted. **Weighted rounding switched to `HALF_EVEN`:** `WeightedLineRoundingTest` failed on the 150 g case. **Engine stops rounding packs before comparing:** 10 engine tests failed, including all 4 rounding tests. **Engine lets a later option win a tie:** the tie-break test failed. |

Timing: `ScanUnitItemIntegrationTest` took 177 s, while its 10 test cases took about 17 s. The difference is one-off
setup on the first run: downloading the `postgres:16-alpine` image (110 MB), starting the container (11 s) and
starting Spring. Later runs reuse the image.

Not verified yet:

- A lock wait longer than 3 seconds returning `409 CART_BUSY`. No test covers this.
- The repeatable seed rerunning on a database that already has its rows. Tests always start from an empty database. The `V100` cleanup steps are also untested, and no database has ever had `V100`.
- The rest of the error codes in the table below. The integration tests cover 400 `VALIDATION_ERROR` and `INVALID_BARCODE`, 404 `CART_NOT_FOUND`, `PRODUCT_NOT_FOUND` and `PRODUCT_NOT_SOLD_IN_STORE`, 409 `CART_NOT_OPEN`, and 422 `WEIGHT_REQUIRED`. The others come from the code only.

## What was built

- **Project setup:** Spring Boot 3 with Java 17 (`<java.version>17</java.version>`), the Maven wrapper (`mvnw`, `mvnw.cmd`, `.mvn/wrapper`), PostgreSQL in `compose.yaml`, and Flyway migrations.
- **Data model:** stores, products, per-store prices, carts and cart lines, with demo seed data.
- **`POST /carts/{cartId}/items`:** scans a product into a cart, using the price of that cart's store, inside a database transaction that locks the cart row.
  - A regular barcode is a **unit item**: one line per product, and a repeat scan adds 1 to its quantity.
  - A scale label (13 digits starting with `20`) is a **weighted item**. The service checks the EAN-13 check digit and that the weight is positive, finds the product by PLU and its price per kg in the store, and adds a **new line for every scan**.
- **Promotions:** `QUANTITY_FOR_PRICE` ("3 Bamba for 12") and `PERCENT_OFF_CATEGORY` ("10% off dairy").
  - Promotions can be per store or for all stores, and each has a validity window.
  - The engine picks the combination that saves the shopper the most, with each unit in at most one promotion.
  - The cart response lists the applied promotions, the total discount and the amount to pay.
- **`GET /carts/{cartId}`:** returns the cart, for manual checks and tests.
- **One error format** for all failures, plus input validation.
- **Unit tests** for the barcode parser, weighted rounding and the promotion engine. **Integration tests** against a real PostgreSQL started by Testcontainers.

### Code layout

```
src/main/java/com/supersmart/scango/
  cart/api/CartController.java   HTTP endpoints + request validation
  cart/CartService.java          the scan transaction (lock, rules, price lookup)
  cart/CartRepository.java       findByIdForUpdate = SELECT ... FOR UPDATE
  cart/Cart, CartItem            JPA entities (CartItem.weightedLine holds the rounding)
  catalog/Product, StorePrice    JPA entities + repositories
  barcode/WeightedBarcode        scale label parser (pure Java, no Spring)
  barcode/Ean13                  EAN-13 check digit
  promotion/PromotionEngine      chooses the best promotions (dynamic programming) - the core
  promotion/PromotionRule        interface, one implementation per promotion type
  promotion/rules/QuantityForPriceRule, PercentOffCategoryRule
  promotion/Promotion            JPA entity (read-only) + PromotionRepository.findActive
  config/ClockConfig             the Clock used for "now" (replaceable in tests)
  error/GlobalExceptionHandler   maps exceptions to the error body
src/main/resources/
  db/migration/V1__schema.sql    tables, constraints, indexes
  db/migration/V2__promotions.sql  promotion table
  db/seed/R__seed_demo_data.sql  demo stores, products, prices, carts, promotions (idempotent, repeatable)
src/test/java/com/supersmart/scango/
  barcode/Ean13Test, WeightedBarcodeTest        unit tests (no Docker)
  cart/WeightedLineRoundingTest                 unit tests (no Docker)
  promotion/PromotionEngineTest                 unit tests (no Docker)
  cart/ScanUnitItemIntegrationTest              Testcontainers
  cart/WeightedScanIntegrationTest              Testcontainers
  promotion/PromotionIntegrationTest            Testcontainers
```

### How a scan works

The diagram renders on GitHub. VS Code's built-in preview needs a Mermaid extension, but the numbered list below it stands on its own.

```mermaid
sequenceDiagram
    autonumber
    participant C as Client app
    participant API as CartController
    participant S as CartService
    participant DB as PostgreSQL
    C->>API: POST /carts/{cartId}/items with barcode
    API->>API: Validate request body
    API->>S: scan(cartId, barcode)
    S->>DB: BEGIN
    rect rgba(255, 170, 0, 0.15)
    Note over S,DB: Cart row lock: taken by arrow 5, released by arrow 17
    S->>DB: SELECT cart WHERE id = ? FOR UPDATE
    DB-->>S: Cart row (store_id, status)
    S->>S: Check status is OPEN
    S->>DB: SELECT product WHERE barcode = ?
    DB-->>S: Product
    S->>DB: SELECT store_price WHERE store_id = ? AND product_id = ?
    DB-->>S: Price in this store
    S->>DB: SELECT unit line WHERE cart_id = ? AND product_id = ?
    DB-->>S: Existing line, or none
    S->>DB: INSERT new line, or UPDATE quantity and total, plus cart.updated_at
    S->>DB: SELECT all lines, and the promotions active now
    DB-->>S: Lines and promotions
    S->>DB: COMMIT
    end
    S-->>API: ScanItemResponse
    API-->>C: 200 with JSON body
```

1. **Request.** The client sends the barcode. Nothing has touched the database yet.
2. **Validation.** A missing barcode, or one that isn't 8-14 digits, returns `400 VALIDATION_ERROR`. Bad JSON returns `400 MALFORMED_REQUEST`, and a non-numeric `cartId` returns `400 INVALID_PARAMETER`. The database is never called.
3. **Into the service.** The call goes through Spring's `@Transactional` proxy.
4. **Transaction starts.** The proxy borrows a pooled connection, which already has `lock_timeout = 3s`, and opens a transaction. No lock is held yet.
5. **Lock starts here.** `SELECT ... FOR UPDATE` locks the cart row. If another transaction, on any pod, holds that lock, this statement waits. After 3 s it fails with `409 CART_BUSY`. If the cart doesn't exist, no row is locked and the scan returns `404 CART_NOT_FOUND`.
6. **Cart row returned.** After a wait, PostgreSQL (READ COMMITTED) returns the version committed by the transaction it waited for, so `status` is current.
7. **Status check.** Anything other than `OPEN` returns `409 CART_NOT_OPEN`, and the rollback releases the lock. Any change of status, such as a future checkout, must `UPDATE` this row. That update waits for this lock, or this scan waits for it, so a scan can never land after the cart is locked for payment.
8. **Product lookup** by barcode, using the unique index.
9. **Product returned.** No match returns `404 PRODUCT_NOT_FOUND`. A weighted product's own barcode returns `422 WEIGHT_REQUIRED`.
10. **Price lookup** for the store taken from the locked cart, using the unique `(store_id, product_id)` index.
11. **Price returned.** No price in this store returns `404 PRODUCT_NOT_SOLD_IN_STORE`.
12. **Look for an existing line** for this product in this cart. Checking first and then writing is only safe because no other scan of this cart can run between arrows 12 and 14.
13. **Line or none** comes back.
14. **Write.**
    - A new line is `INSERT`ed at `save()`, because IDENTITY ids are assigned on insert. It copies the name, category and price.
    - An existing line gets quantity + 1 and a recomputed `line_total`, written at `flush()`. `cart.updated_at` is written at the same time.
    - The partial unique index is a backstop: a duplicate unit line would fail here with `409 CONFLICT`.
15. **Read all lines** of the cart, plus the promotions for this store (or all stores) that are active right now.
16. **Totals.** The subtotal is computed in Java, and `PromotionEngine` picks the discounts (see [Promotions](#promotions)). Then total = subtotal − discount. This happens inside the lock, so the response shows exactly what is about to be committed.
17. **Lock ends here.** `COMMIT` makes the changes visible and releases the lock, and the next waiting scan continues from arrow 6. If anything throws during arrows 5-16, Spring issues `ROLLBACK` instead, which also releases the lock.
18. **Response returned.** The response object goes back to the controller, already outside the transaction.
19. **HTTP response.** Jackson serializes it and the client gets `200`.

**Weighted path.** The diagram shows a unit scan. For a scale label, two things change:

- **Before the lock**, between arrows 4 and 5, `CartService` parses the label in memory. A wrong check digit or a zero weight returns `400 INVALID_BARCODE` without waiting for or taking the cart lock.
- **Arrows 8-14:**
  - The product is looked up by PLU (`404 PRODUCT_NOT_FOUND` if unknown), then its price per kg in the cart's store.
  - There is no "existing line" lookup (arrows 12-13).
  - Arrow 14 is always an `INSERT`, storing the scanned label, the price per kg, the weight in grams and the rounded line total.

The lock covers arrows 5-17: a few indexed queries and one or two writes, with no calls to other services.
Anything slow added to this section, such as an HTTP call, would make every other scan of the same cart wait.

### Data model

```
store 1──* store_price *──1 product
  1                            1
  │                            │
  *                            *
 cart 1──────────────────* cart_item
```

- **product**: `barcode` is unique. `type` is UNIT or WEIGHTED. `plu` is unique and must be set exactly when the type is WEIGHTED (a CHECK constraint enforces this).
- **store_price**: one price per (store, product). The unique key `(store_id, product_id)` is also the index for the price lookup.
- **cart**: `store_id` and `status`. The cart's store decides which price applies.
- **cart_item**: one line in a cart. Name, category and `unit_price` are copied at scan time. `weight_grams` is NULL for unit lines. A partial unique index `(cart_id, product_id) WHERE weight_grams IS NULL` allows only one unit line per product per cart.
- **promotion**: `name`, `type`, `store_id` (NULL = all stores), `valid_from` (inclusive), `valid_to` (exclusive), and `params` as JSONB.
  - `type` has no CHECK list, so a new promotion type needs no migration.
  - Index `(store_id, valid_to)` serves the "active promotions for this store" query.
  - Not linked to `cart`: promotions are computed every time, never stored on the cart.
- Flyway owns the schema. Hibernate only validates against it (`ddl-auto=validate`).

## Why this design

### Concurrency: a database row lock on the cart

The service runs on several pods against one database, so a lock inside the JVM (`synchronized`) can't work.
The scan takes a PostgreSQL row lock on the cart (`SELECT ... FOR UPDATE`) and holds it until the transaction ends.
Every scan of the same cart, from any pod, waits for that lock. The OPEN check, the "is there already a line?"
read and the insert or increment therefore happen as one step. Different carts never block each other.
Changing the cart's status (e.g. a future checkout) is an `UPDATE` of the same row, so it serializes with scans
automatically. See arrow 7 in [How a scan works](#how-a-scan-works).

Alternatives considered:

- **Optimistic locking (`@Version`)**: concurrent scans of one cart (a double tap, a client retry) would fail and need
  a retry loop. Each scan holds the lock for milliseconds and contention is on one cart, so a short wait is simpler.
- **`INSERT ... ON CONFLICT DO UPDATE`**: prevents a lost update on the line, but doesn't make the OPEN check atomic
  with the insert. The promotion calculation also needs a consistent view of the whole cart, which the lock gives it.
- **Distributed lock (e.g. Redis)**: adds another system when the database already provides a correct lock.

Two safeguards around the lock:

- `lock_timeout = 3s` on every database connection: a scan that waits too long fails with `409 CART_BUSY` instead of hanging.
- The partial unique index on unit lines: if locking ever broke, the result would be a loud error, not a silent duplicate line.

### Money

Prices are `BigDecimal` in Java and `NUMERIC(12,2)` in PostgreSQL: shekels with 2 decimals, so agorot are exact.
`float` and `double` are never used. Binary floating point can't represent values like 0.10 exactly, so sums drift
(`0.1 + 0.2 = 0.30000000000000004`). For unit lines, price × quantity is always exact, and the code enforces this
with `RoundingMode.UNNECESSARY`.

**Weighted lines** (`CartItem.weightedLine`): `line_total = price_per_kg × grams / 1000`.
- The multiplication is exact in `BigDecimal`. The result is rounded **once, per line, to 2 decimals with `HALF_UP`**.
- Example: 1.250 kg × 7.90 = 9.875 → **9.88**.
- **Why HALF_UP:** it's the rounding shoppers learned in school and can check by hand. Banker's rounding (`HALF_EVEN`) would make 0.150 kg × 7.90 = 1.185 into 1.18, which looks wrong on a receipt.
- **Why per line:** the receipt lines always add up exactly to the subtotal.
- A line is never rounded to 0.00 if it has a weight and a price: 1 g × 7.90 = 0.0079 → 0.01.
- Weights are kept as integer grams and shown as `weightKg` with 3 decimals.

**Promotion discounts:** each discount pack is rounded to agorot with `HALF_UP` *before* options are compared.
See [Promotions → Rounding policy](#rounding-policy).

### Promotions

**The two rules.** Each rule turns a promotion into *packs* on a single cart line: "use k units of this line to save S".

| Type | `params` | Pack offered |
|---|---|---|
| `QUANTITY_FOR_PRICE` | `{"productId": 1, "quantity": 3, "price": 12.00}` | On that product's unit line: `quantity` units save `quantity × unitPrice − price`. Never on weighted lines. |
| `PERCENT_OFF_CATEGORY` | `{"category": "DAIRY", "percent": 10}` | On every line in the category. A unit line gets 1 unit saving `percent × unitPrice`. A weighted line is 1 indivisible bag saving `percent × lineTotal`, the amount the shopper sees. |

A pack can be used several times on the same line, for example "3 for 12" twice on 7 units.

**Assumption: stored cart prices, repeat-scan behavior unchanged.**
- Promotions use the price **stored on the cart line at scan time**, never today's catalog price.
- A repeat scan of a unit product still keeps the price of the line's first scan, so **all units of a line have the same price**.
- The algorithm below depends on that. If repeat scans could ever add units at a different price, units in a line would no longer be interchangeable, and the engine would need a different model.

**Algorithm (dynamic programming).**
1. Every pack uses units of one line only, so lines never compete for units. The best cart is the best choice for each line, added up.
2. Within a line, all units are identical, so only the *number* of units given to each pack matters.
3. For a line with `n` units, `PromotionEngine` fills a table:

   ```
   best[0] = 0
   best[q] = max( best[q-1],                                  // unit q gets no promotion
                  best[q-k] + S   for every pack (k, S) with k ≤ q )
   ```
4. `best[n]` is the largest saving for that line. Walking the choices back gives how many times each pack is used.
5. The cost is O(units × packs) per line.

**Is the result always the best?** Yes, in every case for these two types. It is exact, not a heuristic.
- Example where a greedy approach fails: "3 for 12" saves 2.70 (0.90 per unit) and "4 for 15" saves 4.60 (1.15 per unit). With 6 units, greedy takes the better-per-unit 4-pack once and saves 4.60. The engine uses the 3-pack twice and saves 5.40. This is tested.
- The guarantee holds for any future type that keeps to the `PromotionRule` contract: packs within a single line. Examples: "buy 2 get 1 free", "second unit half price", "5 off a product".
- A type that combines different products, such as "bread + milk for 15", breaks that contract. It would need a different core algorithm, which is not built.

#### Rounding policy

- A rule returns the exact saving. The **engine** rounds every pack to agorot with `HALF_UP` before it compares options. A new rule can't skip this step.
- Example: 10% of 4.95 = 0.495 → **0.50** per unit, so 3 units save 1.50. Rounding once at the end would give 1.49.
- `totalDiscount` is the sum of these already-rounded amounts, with no further rounding. The amount the engine maximizes is therefore exactly the discount on the receipt.
- Rounding first can change which promotion wins, and that's intended. Take 3 units at 4.95:
  - "3 for 7.42" saves exactly 7.43.
  - "50% off" saves 2.475 → 2.48 per unit, so 7.44.
  - On exact amounts, the 3-pack would win, since 7.43 > 7.425. On the amounts actually given, 50% wins. This is tested.
- A pack whose rounded saving is 0.00 or negative is dropped, for example a bundle that isn't cheaper, or 10% of 0.04.
- A discount can't exceed what it discounts:
  - A percentage is at most 100% of an amount already in agorot.
  - A bundle price can't be negative.

**Stable results.**
- The same lines and promotions always give the same result, whatever the scan order or the order promotions were loaded in.
- Unit lines are merged, so scan order doesn't change them. Each line is optimized on its own, and the sums don't depend on order.
- On equal savings, the option found first wins. Leaving a unit without a promotion comes first, then promotions in increasing id. A later option replaces the current best only if it is strictly better.
- `appliedPromotions` is sorted by promotion id.
- Tested with 50 shuffled orders of a mixed cart, and with two identical promotions loaded in both orders.

**When promotions apply.**
- **Validity:** a promotion applies when `valid_from ≤ now < valid_to`, for the cart's store or for all stores. The repository query filters on this, and the engine checks again, which keeps the engine testable without a database.
- **"Now":** comes from an injected `Clock`.
- **Recomputed every time:** promotions are recomputed on every scan and every `GET`, so a promotion that ends while someone is shopping drops out of their total. That's the spec's "whatever is active at calculation time". Checkout (out of scope) would freeze the final amounts.
- **Bad promotion rows:** a promotion with an unknown `type`, or `params` that are invalid (missing fields, unknown fields such as a typo, percent outside 0–100, malformed JSON) is **skipped and logged as an error**. One bad row can't stop shoppers scanning in a store.

**Adding a promotion type:** implement `PromotionRule` as a Spring bean that returns packs for a line. The engine and the schema don't change.

### Other decisions

- Price is fixed at scan time. A repeat scan keeps the price from the line's first scan. Promotions rely on this (see [Promotions](#promotions)).
- `POST` returns `200` both for a new line and for an increased quantity, with the same body.
- Any 13-digit barcode starting with `20` is treated as a scale label. GS1 reserves the 20-29 prefixes for in-store use, so no regular product barcode starts with `20`.
- The EAN-13 check digit is validated for scale labels only. Regular barcodes are checked only for shape (8-14 digits); a wrong one just isn't found (`404`).
- A weighted line stores the **scanned label** as its barcode, not the product's own barcode, so the line shows what was actually scanned.
- Scanning the same label twice adds two lines, because two bags can genuinely weigh the same. Guarding against accidental double scans would need an idempotency key from the client, which isn't built.
- Seed data lives in its own Flyway location (`db/seed`), so a production profile can leave it out.
  - It is a **repeatable** migration (`R__seed_demo_data.sql`), not a versioned one. Flyway runs it after all versioned migrations, so new `V2__`, `V3__` … migrations never clash with it.
  - Every insert uses `ON CONFLICT DO NOTHING`, so a rerun never duplicates rows or overwrites existing ones.
  - The trade-off: editing an existing seed row doesn't change a database that already has it. Add a new row, or reset the local database.
- PostgreSQL keeps running after the app stops (`spring.docker.compose.lifecycle-management: start-only`).

## Before production (hundreds of stores)

The design stays the same: one Postgres primary, stateless pods, and a row lock per cart. Carts never block each other,
so more stores means more parallel carts, not more contention. What changes is the operational work around it, in
priority order.

### 1. Scan latency

While holding the cart lock, a scan today does 5 indexed reads (cart, product, price, existing line, all lines), 1–2 writes, and the active-promotions query.
- **Cache the hot reads:**
  - product by barcode
  - price by (store, product), but only with a short, agreed staleness window, because a stale price at scan time is the price the shopper pays (see [Keeping cached prices and promotions fresh](#keeping-cached-prices-and-promotions-fresh))
  - active promotions by store

  Use an in-process cache on each pod, e.g. Caffeine. After warm-up, a scan only touches the database for the cart row and its lines.
- **Shorten the locked section:**
  - Do the product and price lookups *before* taking the cart lock. A cart's store never changes, so the store id can be read without the lock.
  - The lock then covers only: check OPEN, update the line, and read the lines.
  - Never add a network call inside the lock.
- **Set a latency target and test it:** for example, p99 under 100 ms at the server, measured with a load test that matches peak-hour traffic (thousands of shoppers across hundreds of stores) before go-live.

### 2. Database connection pool sizing

- **Keep the total under Postgres's limit:** pods × pool size must stay below `max_connections`. With many pods, put **PgBouncer** in transaction-pooling mode in front of Postgres, and keep each pod's pool small (roughly 10–20 connections).
- **Move the lock timeout:** with transaction pooling, a session-level `SET` doesn't stick to your session, so today's `connection-init-sql: SET lock_timeout` stops working. Set it per transaction (`SET LOCAL lock_timeout`) or on the database role (`ALTER ROLE … SET lock_timeout`).
- **Fail fast when the pool is exhausted:** set Hikari's `connectionTimeout` to about 1 s and return a clear error, rather than letting requests pile up.
- **Remember waiting scans hold connections:** a scan waiting for a cart lock keeps its connection. Size the pool from measured lock waits, not only from request rate.

### 3. Cart lock contention

- **Where contention comes from:** only one shopper's own overlapping requests (double taps, client retries), never other shoppers.
- **Lower the timeout:** reduce `lock_timeout` from 3 s to about 1 s, and have the app retry `409 CART_BUSY` with a short backoff.
- **Watch lock waits:** turn on `log_lock_waits`, and track lock-wait time and `CART_BUSY` responses as metrics. A rise means something is holding locks too long, such as a slow query or a long transaction.
- **When to look further:** if one cart ever becomes truly hot, consider queueing that cart's scans. There's no sign this is needed.

### 4. Idempotency for client retries

A retried request after a timeout currently adds a second unit, and the server can't tell a retry from a genuine
second scan of an identical item.
- **The client sends a key:** an `Idempotency-Key` header, one UUID per physical scan, kept the same across retries.
- **The server stores it:** in `scan_request(cart_id, idempotency_key UNIQUE, response, created_at)`, inside the same transaction and under the cart lock.
- **A repeated key gets the stored response,** without adding anything.
- **Old keys are cleaned up:** delete them after, e.g., 24 hours.

This also fixes the documented limitation for weighted labels: two bags with the same weight have different keys,
while a retried request for one bag has the same key.

### 5. Monitoring

- **Metrics** (Micrometer and Prometheus):
  - scan latency (p50, p95, p99) by outcome code
  - error rate per code (`CART_BUSY`, `CONFLICT`, 5xx)
  - Hikari active and pending connections, and timeouts
  - lock-wait time
  - cache hit rate and how stale the cache is
  - the number of skipped promotions
- **Logs:**
  - Structured JSON logs carrying a request id, `cartId` and `storeId`.
  - Log rejected scans (4xx) at INFO with their error code: today they aren't logged at all, so "my scan was refused" can't be traced.
  - Reduce Hibernate's duplicate SQL error lines.
- **Alerts:**
  - p99 latency or 5xx rate above target
  - pool exhaustion
  - any "Skipping promotion" error, which means a bad promotion row in some store
- **Tracing** across the client, the API and the database.

### 6. Disabling demo seeds, and other production settings

- **Drop the seed:** a `prod` profile with `spring.flyway.locations=classpath:db/migration`, so `db/seed` never runs.
- **Turn off Compose support:** `spring.docker.compose.enabled=false`.
- **Use real credentials:** from a secret store or environment variables, not `application.yml` (today it has the dev password `scango`).
- **Run migrations once per release,** from a separate job, not from every pod at startup.

### Keeping cached prices and promotions fresh

Prices and promotions carry different risks, because of how the code uses them:

- **A cached price can be stale at scan time, and the stale price is what the shopper pays.**
  - The price is copied onto the cart line when the item is scanned, and the business rule is that the shopper pays what they saw. Nothing recomputes it later.
  - So if a pod's cache still holds an old price when an item is scanned, the line keeps that old price. Checking the database at checkout can't correct it.
  - Staleness doesn't spread, though: lines already in the cart are never changed by the cache.
- **Promotions are recomputed on every read, and the engine re-checks each promotion's validity window against "now".** A stale promotion cache only affects the total until the next refresh, and the final calculation can bypass the cache.

How each cache stays fresh:
- **Prices:** the freshness of the cache *is* the freshness of the price charged, so the window has to be small and agreed with the business.
  - **Invalidate on change:** when price updates from the POS (out of scope) are written to the database, publish a "prices changed for store X" event. Postgres `LISTEN/NOTIFY` is enough at this scale; a message broker works if one already exists. Every pod drops that store's entries.
  - **Short TTL as a safety net:** e.g. 30–60 s, so a missed event can only leave a price stale for that long.
  - **Agree the limit:** "a price change can take up to one TTL to reach the scanners, and items scanned in that window keep the old price". In practice this means scheduling price changes for quiet hours.
  - **Stricter option:** don't cache prices at all. The price lookup is one primary-key read on `(store_id, product_id)`, so it's cheap enough to always read from the database, while still caching products and promotions. Choose this if even a short window of wrong prices is unacceptable.
- **Promotions:**
  - **Cache by store, including future ones:** cache all promotions that are active *or start within the next 24 hours*, not just those active right now. The engine already filters by `valid_from ≤ now < valid_to` on every calculation, so a promotion starts or ends at exactly the right moment even with a cached list.
  - **New or changed promotions:** use the same event and TTL as prices.
- **Checkout** (out of scope): bypass the promotion cache, recompute promotions from the database, and freeze the final amounts.
  - This makes the *discounts* fresh.
  - The line prices stay as they were captured at scan time, including any that came from a stale cache.

### Also worth doing

- **Data growth:**
  - Archive or partition closed carts (`PAID`, `ABANDONED`) by date, so `cart` and `cart_item` stay small and hot.
  - Add a job that abandons stale OPEN carts.
- **Read replicas:** only if catalog reads still reach the database despite the cache. Scans must stay on the primary, because they need the lock.

## Run it (PowerShell)

Requirements: JDK 17 or newer in `JAVA_HOME`, and Docker Desktop with its engine running.
Run every command from the repository root.

### 1. Check Docker and start PostgreSQL

```powershell
docker info                   # must print server details, not "docker daemon is not running"
docker compose up -d          # PostgreSQL 16 on 127.0.0.1:5433, db/user/password = scango
docker compose ps             # the postgres service should be "running"
```

`spring-boot:run` also starts this container if it isn't running yet. Starting it yourself makes problems easier to spot.

**Port.**
- `compose.yaml` publishes PostgreSQL on host port **5433**, bound to `127.0.0.1` only, so it doesn't clash with another Postgres already on 5432.
- You never configure the port in the app: Spring Boot's Docker Compose support reads the published port from Docker and connects to it. The startup log shows it: `Database: jdbc:postgresql://127.0.0.1:5433/scango`.
- The URL in `application.yml` is only a fallback for when Compose support is turned off. It points to 5433 too.
- To connect with a SQL client, use `127.0.0.1:5433`, user and password `scango`.
- If 5433 is also taken, change the host part of the mapping (e.g. `"127.0.0.1:5434:5432"`). The app follows it automatically.

Check what is using a port:

```powershell
Get-NetTCPConnection -LocalPort 5433 -State Listen -ErrorAction SilentlyContinue   # no output = free
docker ps --format '{{.Names}}  {{.Ports}}'                                          # which container publishes what
```

### 2. Run the app

```powershell
.\mvnw.cmd spring-boot:run
```

On startup, Flyway creates the schema and loads the seed data. The app listens on `http://localhost:8080`.
Ready means the log shows `Started ScanAndGoApplication`. The first start takes about 40 s.

Use PowerShell (`mvnw.cmd`) to run the app. Started from Git Bash, `spring-boot:run` failed on this machine with
`Cannot run program "docker"`: the Java process didn't get a usable `PATH`, even though `docker` works in Git Bash itself.
Stop it with `Ctrl+C`.

### 3. Run the tests

```powershell
.\mvnw.cmd test
```

The integration tests start their own throwaway PostgreSQL via Testcontainers and don't use the compose database.
They need Docker running, but not step 1. To run only the unit tests, which need no Docker:

```powershell
.\mvnw.cmd test "-Dtest=Ean13Test,WeightedBarcodeTest,WeightedLineRoundingTest,PromotionEngineTest*"
```

### 4. Try one scan

In a second PowerShell window, while the app is running:

```powershell
$body = @{ barcode = '7290000000015' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://localhost:8080/carts/1/items -ContentType 'application/json' -Body $body |
    ConvertTo-Json -Depth 10
```

Running it three times on a fresh database. Observed on 2026-12-01:

| Scan | `lineId` | `quantity` | `lineTotal` | Promotion | Cart `total` |
|---|---|---|---|---|---|
| 1 | 1 | 1 | 4.90 | none | 4.90 |
| 2 | 1 | 2 | 9.80 | none | 9.80 |
| 3 | 1 | 3 | 14.70 | "3 Bamba for 12" applied **once**, `saving` 2.70 | **12.00** |

On the third scan, `lineTotal` stays at the full 14.70. The 2.70 discount shows only at cart level: 14.70 − 2.70 = 12.00.

- All three scans updated **one** line: a repeat scan of a unit product increases the quantity, it doesn't add a line.
- The promotion applies only once there are 3 units. It is applied once, taking 14.70 down to 12.00.
- `lineTotal` stays at the full price. The discount shows only in `appliedPromotions`, `totalDiscount` and `total`.
- The cart is stored in the database, so the numbers keep growing across app restarts. `docker compose down -v` resets them.

A weighted scan, using the task's example label (tomatoes, 1.250 kg):

```powershell
$label = @{ barcode = '2001234012508' } | ConvertTo-Json
Invoke-RestMethod -Method Post -Uri http://localhost:8080/carts/1/items -ContentType 'application/json' -Body $label |
    ConvertTo-Json -Depth 10
```

Expected: a new `WEIGHTED` line with `weightKg` 1.250, `unitPrice` 7.90 (per kg) and `lineTotal` 9.88.
Each run adds another line.

To see the cart:

```powershell
Invoke-RestMethod http://localhost:8080/carts/1 | ConvertTo-Json -Depth 10
```

A rejected scan into cart 2, which is in `CHECKOUT_IN_PROGRESS`:

```powershell
$body = @{ barcode = '7290000000015' } | ConvertTo-Json
try {
    Invoke-RestMethod -Method Post -Uri http://localhost:8080/carts/2/items -ContentType 'application/json' -Body $body
} catch {
    # Windows PowerShell 5.1 leaves $_.ErrorDetails.Message empty here, so read the body from the response stream.
    "HTTP $([int]$_.Exception.Response.StatusCode)"
    (New-Object System.IO.StreamReader($_.Exception.Response.GetResponseStream())).ReadToEnd()
}
```

Expected: `HTTP 409`, then `{"status":409,"code":"CART_NOT_OPEN","message":"Cart 2 is CHECKOUT_IN_PROGRESS; items can only be scanned into an OPEN cart",...}`.
Nothing is added to cart 2.

In Windows PowerShell 5.1, `curl` is an alias for `Invoke-WebRequest`, so these examples use `Invoke-RestMethod`.

### Reset or stop the database

```powershell
docker compose down -v        # removes the container and its data; the next start reloads the seed
```

### A database that already ran the old `V100` seed

Earlier versions loaded the seed as the versioned migration `V100__seed_demo_data.sql`. A database that ran it has
a `version = 100` row in `flyway_schema_history`. Once any `V2__` migration exists, Flyway will refuse to start
on that database, because `V2` is pending but older than the applied `V100`. Fix it once, without deleting any
data, with the app stopped:

```powershell
# 1. See whether the database has the V100 row
docker compose exec postgres psql -U scango -d scango -c "SELECT installed_rank, version, script FROM flyway_schema_history ORDER BY installed_rank;"

# 2. If it does, remove only that bookkeeping row
docker compose exec postgres psql -U scango -d scango -c "DELETE FROM flyway_schema_history WHERE version = '100' AND script = 'V100__seed_demo_data.sql';"

# 3. Start the app as usual
.\mvnw.cmd spring-boot:run
```

- **What it changes:** only Flyway's record of `V100`. The stores, products, prices, carts and cart lines stay.
- **On the next start:** Flyway applies any new versioned migrations, then runs `R__seed_demo_data.sql`. Its rows already exist, so `ON CONFLICT DO NOTHING` skips them.
- **Why not the alternatives:**
  - `docker compose down -v` deletes the data.
  - `spring.flyway.out-of-order=true` would permanently relax ordering checks in every environment.
  - Editing a checksum by hand is error-prone.
- **When it matters:** until a `V2__` exists, a database with the `V100` row still starts, because Flyway ignores applied versions newer than any it knows. Running the cleanup now is harmless.

No database has ever run `V100`: the seed was already the repeatable `R__` script by the first time PostgreSQL ran (the 2026-12-01 test run).

## Seed data

| Cart | Store | Status |
|---|---|---|
| 1 | 1 (Tel Aviv) | OPEN |
| 2 | 1 (Tel Aviv) | CHECKOUT_IN_PROGRESS |
| 3 | 2 (Haifa) | OPEN |

| Barcode | Product | Type | Store 1 | Store 2 |
|---|---|---|---|---|
| 7290000000015 | Bamba 80g | UNIT | 4.90 | 5.20 |
| 7290000000022 | Milk 3% 1L | UNIT | 6.50 | 6.90 |
| 7290000000039 | Cottage Cheese 5% 250g | UNIT | 5.90 | 6.10 |
| 7290000000046 | Bread Whole Wheat | UNIT | 12.00 | – |
| 7290000000053 | Tomatoes (PLU 01234) | WEIGHTED | 7.90/kg | 8.50/kg |
| 7290000000060 | Yellow Cheese (PLU 04567) | WEIGHTED | 59.90/kg | 64.90/kg |

All barcodes are fictional.

| Promotion | Type | Store | Valid (Israel time) |
|---|---|---|---|
| 1 "3 Bamba for 12" | QUANTITY_FOR_PRICE | 1 | 2026-01-01 – 2030-01-01 |
| 2 "10% off dairy" | PERCENT_OFF_CATEGORY | all | 2026-01-01 – 2030-01-01 |
| 3 "Expired: 50% off snacks" | PERCENT_OFF_CATEGORY | all | 2025-01-01 – 2025-02-01 (never applies) |

## API

`POST /carts/{cartId}/items` with body `{"barcode": "7290000000015"}` returns `200`.
Example after the 7th Bamba scan in store 1:

```json
{
  "scannedItem": { "lineId": 1, "barcode": "7290000000015", "name": "Bamba 80g", "type": "UNIT",
                   "quantity": 7, "unitPrice": 4.90, "lineTotal": 34.30 },
  "cart": { "cartId": 1, "storeId": 1, "status": "OPEN", "items": [ ... ],
            "subtotal": 34.30,
            "appliedPromotions": [
              { "promotionId": 1, "name": "3 Bamba for 12", "timesApplied": 2, "saving": 5.40 }
            ],
            "totalDiscount": 5.40, "total": 28.90 }
}
```

`lineTotal` is always the full price. Discounts appear only in `appliedPromotions`, `totalDiscount` and `total`.

A weighted line has `weightKg` instead of `quantity`, and `unitPrice` is the price per kg:

```json
{ "lineId": 2, "barcode": "2001234012508", "name": "Tomatoes", "type": "WEIGHTED",
  "weightKg": 1.250, "unitPrice": 7.90, "lineTotal": 9.88 }
```

`GET /carts/{cartId}` returns the `cart` object above, with promotions recomputed for the current time.

Every error has the same body: `{ "status", "code", "message", "path", "timestamp", "fieldErrors"? }`

| HTTP | code | When |
|---|---|---|
| 400 | VALIDATION_ERROR | barcode is missing or not 8-14 digits |
| 400 | INVALID_BARCODE | scale label with a wrong EAN-13 check digit, or weight 0 |
| 400 | MALFORMED_REQUEST | the body is not valid JSON |
| 400 | INVALID_PARAMETER | cartId is not a number |
| 404 | CART_NOT_FOUND | no such cart |
| 404 | PRODUCT_NOT_FOUND | no product has this barcode, or no weighted product has the label's PLU |
| 404 | PRODUCT_NOT_SOLD_IN_STORE | the product has no price in the cart's store |
| 409 | CART_NOT_OPEN | the cart is not OPEN (e.g. CHECKOUT_IN_PROGRESS) |
| 409 | CART_BUSY | waited more than 3 s for the cart lock; safe to retry |
| 409 | CONFLICT | a database constraint rejected a concurrent write |
| 422 | WEIGHT_REQUIRED | a weighted product's own barcode was scanned; use the scale label |
| 404 | NOT_FOUND | unknown endpoint |
| 405 | METHOD_NOT_ALLOWED | e.g. `PUT /carts/1/items` |
| 415 | UNSUPPORTED_MEDIA_TYPE | the body is not `application/json` |
| 500 | INTERNAL_ERROR | unexpected error; details are logged, never returned |

## Tests

**Unit tests (no Docker, passing):**

- **`Ean13Test`:**
  - Check digits for a published EAN-13 example and for the task's label.
  - A sum that is already a multiple of 10 gives check digit 0, not 10.
  - Every wrong check digit is rejected.
  - Malformed input is rejected.
  - Every label used by the integration tests has a valid check digit, so a mistake in those hand-computed barcodes shows up without Docker.
- **`WeightedBarcodeTest`:**
  - The task's example parses to PLU `01234`, keeping the leading zero, and 1250 g.
  - The maximum weight, 99999 g, parses.
  - A wrong check digit is rejected, and so is a zero weight even when its check digit is valid.
  - Anything that isn't 13 digits starting with `20` is rejected.
- **`WeightedLineRoundingTest`:**
  - `HALF_UP` on ties: 9.875 → 9.88, and 1.185 → 1.19, where `HALF_EVEN` would give 1.18.
  - Rounding down and rounding up when not on a tie.
  - An exact value, 1 g → 0.01, the maximum weight, and a free item.
  - The test data itself is checked: each row's "exact" value really is price × grams / 1000.
- **`PromotionEngineTest`** (20 tests, pure Java):
  - **Basic rules:**
    - 7 units with "3 for 12" gives 2 packs, saving 5.40.
    - A bundle that isn't cheaper is never applied.
    - Bundles never apply to weighted lines.
    - Percent off a weighted line is taken from its line total.
    - Percent off applies only to its own category.
  - **Overlapping offers:**
    - Two bundles where greedy fails: 6 units save 5.40, not 4.60.
    - Two bundles mixed when that's best: 7 units save 7.30.
    - A bundle and a percent on the same product, each unit used at most once: 5.89, not 8.83.
    - A percent that beats the bundle.
    - Two percents on the same category: the bigger one wins.
  - **Rounding:**
    - 0.495 → 0.50 per pack, so 1.50, not 1.49.
    - Rounding before comparing makes 50% (7.44) beat the bundle (7.43).
    - A saving that rounds to 0.00 is dropped.
    - Every amount has scale 2.
  - **Stable results:**
    - 50 shuffled orders of lines and promotions give identical results.
    - On a tie, the lower id wins in both load orders.
  - **Which promotions take part:**
    - Validity window edges: the start is inclusive, the end exclusive.
    - Store-only versus all-stores promotions.
    - An unknown type, a typo in params, 150%, and broken JSON are all skipped while a valid promotion still applies.
    - No promotions gives 0.00.

**Integration tests (Testcontainers, all 20 passing as of 2026-12-01):**

`PromotionIntegrationTest` (seeded promotions, through the API) covers:
- 7 Bamba in store 1 cost 28.90: `timesApplied` 2, saving 5.40.
- In store 2:
  - Only the all-stores dairy promotion applies, to milk and to weighted cheese (0.69 + 1.30 = 1.99).
  - The store-1 bundle doesn't apply there, and the expired promotion never applies.
- The same items scanned in two different orders give identical promotions and totals (discount 4.55, total 33.53).

`WeightedScanIntegrationTest` covers:
- A weighted line with the store's price per kg and the rounded total.
- Haifa's price: 8.50 × 1.250 = 10.625 → 10.63.
- Every scan of a label, even the same one, gives its own line, while unit lines still merge. The subtotal is 42.73.
- A wrong check digit returns 400 and adds no line.
- A zero weight returns 400.
- An unknown PLU returns 404.
- A weighted scan into a cart in checkout returns 409.

`ScanUnitItemIntegrationTest` boots the whole app against PostgreSQL in Testcontainers and calls it over HTTP. It covers:

- **20 concurrent scans of one product into one cart:** expects one line with quantity 20 and line total 98.00, read straight from the database. The cart `total` is 81.80, because the seeded "3 Bamba for 12" gives 6 packs × 2.70 = 16.20 off.
- A scan into a cart in `CHECKOUT_IN_PROGRESS` is rejected, and no line is created.
- The first scan uses the price of the cart's store: 4.90 in store 1, 5.20 in store 2.
- A repeat scan increases the same line.
- Unknown cart, unknown barcode, a product not sold in the store, a weighted product's barcode, and a malformed barcode.

**The concurrency test fails without the lock.** On 2026-12-01 the test was run with the lock, then with only
`@Lock(LockModeType.PESSIMISTIC_WRITE)` removed from `CartRepository.findByIdForUpdate`, then with the lock restored:

| Run | Result |
|---|---|
| 1. With lock | **Passed:** 20 × 200, one line, quantity 20 |
| 2. Lock removed | **Failed:** `expected: 200 OK but was: 409 CONFLICT`. 9 of the 20 scans each found "no line yet" and tried to insert one, and the unique index `uq_cart_item_unit_line` rejected them. |
| 3. Lock restored | **Passed** |

This also shows the unique-index safeguard working: without the lock, the race turned into loud `409`s instead of
duplicate lines. It doesn't prove anything about lost quantity *increments* (two scans both reading quantity N and
writing N+1). In this run the insert collision happened first, and the test stops at the first non-200 response.

To repeat it: remove that one annotation line, run
`.\mvnw.cmd test "-Dtest=ScanUnitItemIntegrationTest#twentyConcurrentScansOfSameProductSumToTwenty"`, then restore it.

## Not built yet

- Promotion types that combine different products (e.g. "bread + milk for 15"). See [Promotions](#promotions).
- Showing each discount on its line (the API shows discounts per promotion only).
- Caching, idempotency keys, monitoring and a production profile. See [Before production](#before-production-hundreds-of-stores).
- Out of scope for the task: opening carts, checkout and payment, price updates from the POS, reporting to the POS, and user authentication.
