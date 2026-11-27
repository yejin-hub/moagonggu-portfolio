# PostgreSQL catalog search benchmark

## Scope and reproduction

Run `./gradlew test --tests com.moagonggu.backend.groupbuy.PostgresQueryPlanTests` from `backend` with Docker Desktop running. The test creates a disposable PostgreSQL 16 container, applies Flyway V1–V19, inserts 50,000 group buys and 30,000 orders, runs `ANALYZE`, captures `EXPLAIN (ANALYZE, BUFFERS)`, applies V20, and repeats against the same rows. Every timed query has one warm-up execution followed by three measurements; the table reports their median. The search term matches 500 group buys. All 30,000 orders belong to one participant to expose the unbounded history path. Measurements are from 2026-11-02 on the local Docker Desktop setup; they are PostgreSQL execution times, not HTTP response times.

| Query | V1–V19 median | V20 median | Before plan | After plan | Shared buffer hits |
| --- | ---: | ---: | --- | --- | ---: |
| Search page, 20 rows | 13.539 ms | 0.753 ms | Seq Scan, top-N sort | Bitmap Index Scan on `ix_group_buys_public_title_trgm`, top-N sort | 863 → 511 |
| Search total count | 13.251 ms | 0.581 ms | Seq Scan, aggregate | Bitmap Index Scan, aggregate | 863 → 511 |
| Participant order history, 30,000 rows | 6.694 ms | 7.229 ms | Seq Scan, sort | Seq Scan, sort | 429 → 429 |

The search query uses `deleted_at IS NULL`, `status <> 'CANCELLED'`, and `lower(title) LIKE '%special%'`, matching the catalog's default substring search. The old plan examined all 50,000 group buys and discarded 49,500. V20 adds one partial trigram GIN index, and the new plan fetches the 500 matches before sorting. The test verifies the same first-page IDs, total count, and order-history ID order before and after migration.

The order-history path did not improve; V20 does not change it. Its current API returns the entire list, so the result size and subsequent entity/DTO work remain a cost. The `progressStatus` catalog filter also loads all matching group buys, computes progress through related rows, and applies pagination in memory. Autocomplete and similar-search paths do the same when `progressStatus` is supplied. These paths need a separate design that preserves their computed status and ranking semantics before moving filtering into SQL. No index was added for them without a measured query benefit.

The timings are a small, warm-cache synthetic benchmark. Recheck with representative data distribution and HTTP-level profiling before claiming production latency improvements. V20 requires the `pg_trgm` extension to be installable by the migration role.
