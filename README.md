# Supersmart Scan & Go – Scan Item API

A backend service for supermarket **Scan & Go**. A shopper scans products into an open cart and gets back the updated
line and the cart total, with the best combination of active promotions applied. It supports unit items, weighted
items (scale-label barcodes), per-store prices, and safe concurrent scans across several service instances.

**Stack:** Java 17 · Spring Boot 3.3 · Spring Data JPA / Hibernate · PostgreSQL 16 · Flyway · JUnit 5 ·
Testcontainers · Maven wrapper

## Quick start

Requirements: **JDK 17+** and **Docker** (running).

```bash
./mvnw spring-boot:run          # Windows (PowerShell): .\mvnw.cmd spring-boot:run
```

This starts PostgreSQL from `compose.yaml` on `127.0.0.1:5433`, runs the Flyway migrations, loads demo data, and
serves the API on `http://localhost:8080`. On Windows, run it from PowerShell. Started from Git Bash, the app may not
find `docker`. To reset the demo data, run `docker compose down -v`.

**Demo data:**
- **Carts:** cart 1 (OPEN, store 1), cart 2 (`CHECKOUT_IN_PROGRESS`), cart 3 (OPEN, store 2).
- **Barcodes:** Bamba `7290000000015` (4.90 in store 1, 5.20 in store 2), milk `7290000000022`.
- **Scale label:** `2001234012508` is tomatoes, 1.250 kg.
- **Promotions:** "3 Bamba for 12" (store 1) and "10% off dairy" (all stores).

## Running the tests

```bash
./mvnw test                     # Windows: .\mvnw.cmd test
```

This runs 77 tests: 57 unit tests (barcode parsing, weighted rounding, the promotion engine) and 20 integration tests
against a real PostgreSQL started by Testcontainers, so Docker is required. To run the unit tests without Docker:

```bash
./mvnw test -Dtest='Ean13Test,WeightedBarcodeTest,WeightedLineRoundingTest,PromotionEngineTest*'
```

## API example

`POST /carts/{cartId}/items` scans one barcode into a cart. `GET /carts/{cartId}` returns the cart.

```bash
curl -s -X POST http://localhost:8080/carts/1/items \
  -H 'Content-Type: application/json' \
  -d '{"barcode":"7290000000015"}'
```

On Windows PowerShell:
`Invoke-RestMethod -Method Post -Uri http://localhost:8080/carts/1/items -ContentType 'application/json' -Body '{"barcode":"7290000000015"}' | ConvertTo-Json -Depth 10`

Response on a fresh database:

```json
{
  "scannedItem": { "lineId": 1, "barcode": "7290000000015", "name": "Bamba 80g", "type": "UNIT",
                   "quantity": 1, "unitPrice": 4.90, "lineTotal": 4.90 },
  "cart": { "cartId": 1, "storeId": 1, "status": "OPEN", "items": [ { "lineId": 1, "...": "..." } ],
            "subtotal": 4.90, "appliedPromotions": [], "totalDiscount": 0.00, "total": 4.90 }
}
```

Scan the same barcode two more times and the total becomes **12.00**, with
`appliedPromotions: [{ "name": "3 Bamba for 12", "timesApplied": 1, "saving": 2.70 }]`.

Every error has the same body: `{ "status", "code", "message", "path", "timestamp", "fieldErrors"? }`.

| HTTP | `code` | When |
|---|---|---|
| 400 | `VALIDATION_ERROR` / `INVALID_BARCODE` | Barcode missing or malformed, or a scale label with a bad check digit or zero weight |
| 404 | `CART_NOT_FOUND` / `PRODUCT_NOT_FOUND` / `PRODUCT_NOT_SOLD_IN_STORE` | Unknown cart, unknown barcode or PLU, or no price in the cart's store |
| 409 | `CART_NOT_OPEN` | Cart is not OPEN, e.g. `CHECKOUT_IN_PROGRESS` |
| 409 | `CART_BUSY` | Waited more than 3 s for the cart lock; safe to retry |
| 422 | `WEIGHT_REQUIRED` | A weighted product's own barcode was scanned instead of its scale label |

## Key design decisions

### Concurrency: a database row lock on the cart

Each scan runs in one transaction that starts with `SELECT … FROM cart WHERE id = ? FOR UPDATE`. Scans for the same
cart may reach different pods, so JVM locks wouldn't work, but this row lock serializes every writer to that cart
from any pod. Different carts never block each other. Under the lock, the service checks that the cart is OPEN, looks
up the product and the store price, writes the line, and recomputes the total. `COMMIT` or rollback releases the lock.

- **Why not optimistic locking:** contention is only within one cart (double taps, retries), and transactions take
  milliseconds, so a short wait is simpler than a retry loop. A Redis lock would add a whole extra system.
- **Safeguards:** `lock_timeout = 3s` returns `409 CART_BUSY` instead of hanging, and a partial unique index (one
  unit line per product per cart) turns any locking bug into an error rather than a duplicate line.

### Money and rounding

- `BigDecimal` in Java and `NUMERIC(12,2)` in PostgreSQL, never `float`/`double`.
- Weighted lines are rounded **once per line, `HALF_UP`, to agorot** (1.250 kg × 7.90 = 9.875 → 9.88), so receipt
  lines always add up to the subtotal.
- Each promotion discount is rounded before options are compared, so the engine maximizes the discount actually charged.

### Promotion selection

- Two types: `QUANTITY_FOR_PRICE` ("3 Bamba for 12") and `PERCENT_OFF_CATEGORY` ("10% off dairy").
- Each rule turns a promotion into "use k units to save S" packs on a single line. A dynamic-programming pass per
  line finds the **optimal** combination, with each unit in at most one promotion. Example: with "3 for 12" and
  "4 for 15" on 6 units, a greedy choice saves 4.60, and the engine saves 5.40.
- Results are deterministic regardless of scan order, and ties go to the lower promotion id. Promotions are computed
  on read and never stored.
- To add a type, implement `PromotionRule`. The engine and the schema don't change.

### Data model

`store`, `product`, `store_price` (one price per store and product), `cart`, `cart_item`, and `promotion` (store-specific
or global, with type-specific JSONB `params`). Name, category and price are **copied onto the cart line at scan
time**, so a repeat scan keeps the first scan's price. Flyway owns the schema, and Hibernate only validates it.

### Assumptions and scope

- Any 13-digit barcode starting with `20` is a scale label (GS1 in-store range), and its check digit is validated.
  Each weighted scan is its own line.
- A promotion row with invalid settings is skipped and logged, so it can't block scanning.
- Out of scope: opening carts, checkout and payment, POS integration, authentication, cross-product promotions,
  idempotency keys.

## Scaling to hundreds of stores

1. **Latency:** cache products and active promotions per pod, do catalog lookups before taking the cart lock, and
   load-test against a p99 target.
2. **Connections:** put PgBouncer (transaction mode) in front of Postgres, and set `lock_timeout` with `SET LOCAL`.
3. **Contention:** lower `lock_timeout` to about 1 s, and have clients retry `CART_BUSY` with backoff.
4. **Idempotency:** an `Idempotency-Key` per physical scan, stored under the cart lock, replays the stored response for retries.
5. **Monitoring:** latency and error-code metrics, pool usage, lock waits, and logs tagged with `cartId`/`storeId`.
6. **Production settings:** a `prod` profile without the demo seed, secrets from a vault, and migrations run once per release.

**Price caching needs care:** the price is copied onto the line at scan time, so a stale cached price is the price the
shopper pays. Either invalidate prices on change with a short TTL, or don't cache prices at all (it's one primary-key read).

## AI workflow

This project was built with AI assistance (ChatGPT and Claude Code). See [AI_USAGE.md](AI_USAGE.md) for the tools,
how they were used, which suggestions were rejected or corrected, and a link to the Claude Code session transcript.

© Ilan Bitan
