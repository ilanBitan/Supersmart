# AI usage

## Tools

| Tool | What I used it for |
|---|---|
| **ChatGPT** | Planning, reviewing design decisions and test results, and drafting the prompts I gave Claude Code. |
| **Claude Code** (Claude Opus 5.5, VS Code extension) | Git setup; project setup (Spring Boot, the Maven wrapper, `compose.yaml`, Flyway); writing the code and tests for unit scans, weighted barcodes and the promotion engine; running checks; drafting the README and this file. |

**Transcript:** the Claude Code sessions are in [`ai-session/transcript.md`](ai-session/transcript.md), with personal
details removed. Tool calls appear as labelled summaries, not full output. The ChatGPT conversation is not included
in this repository. The prompts I drafted with ChatGPT appear in the Claude Code transcript, where I sent them.

## How I worked
- For weighted items and promotions, I asked for a design and a list of open decisions *before* any code, and chose between the options myself.
- I ran the integration tests and the manual demo myself in PowerShell.
- I asked for tests that prove something: deliberately breaking the code to show a test fails, and removing the lock to show the concurrency test fails.
- The README states only results we actually observed.
- **Commit history was grouped after development.** Nothing was committed while the work was in progress, which went unit scan → weighted items → promotions. The five commits group the final files by area so that each one compiles. They are not a record of the order things were written in. The cart code and the promotion code depend on each other, so they share one commit.

## Suggestions I rejected or corrected

1. **Promotion rounding: I rejected Claude Code's recommendation, after reviewing it with ChatGPT.**
   - Claude Code proposed computing discounts exactly, choosing the best combination, and then rounding once per promotion.
   - I chose to round each discount pack to agorot (`HALF_UP`) *before* comparing options. That way the engine maximizes the discount the shopper is actually charged.
   - A test shows this can change the winner: 50% off gives 7.44 after rounding, which beats a bundle at 7.43, even though on exact amounts the bundle would win (7.43 > 7.425).
2. **Postgres port.**
   - The generated `compose.yaml` published Postgres on host port 5432. My manual run failed because another local Postgres container already used it.
   - I had it changed to `127.0.0.1:5433:5432`, and checked from the startup log that the app connects to the mapped port.
3. **A passing concurrency test proves nothing on its own.**
   - I had the cart lock (`@Lock(PESSIMISTIC_WRITE)`) removed temporarily and the 20-concurrent-scans test rerun.
   - It failed: 9 scans were rejected with `409` by the unique index. With the lock restored it passed. So the test really depends on the lock.

## Mistakes in the tool's output found during review

These were found in review and fixed before they caused a failure. I checked each fix.

- **Seed migration:** the seed was a versioned migration (`V100`), which would block any later `V2` migration on an existing database. Replaced with an idempotent repeatable `R__` seed.
- **Test naming:** integration test classes named `*IT` are not run by `./mvnw test` with this setup. Renamed to `*IntegrationTest`.
- **Schema type:** a `CHAR(5)` PLU column would likely fail Hibernate's schema validation. Changed to `VARCHAR(5)` with a digits CHECK.
- **Tests:** an assertion that could never fail was removed, and a wrong code comment about record equality was fixed.
- **Build output:** an old copy of the removed `V100` seed was left in `target/` and would have run too. Fixed with a clean build.
- **README claims:** the first write-up of my manual demo listed amounts I hadn't reported yet, such as the line totals of scans 1 and 2. They were marked as expected until I confirmed them from my PowerShell output (4.90, 9.80, 14.70). Only then were they recorded as observed.
