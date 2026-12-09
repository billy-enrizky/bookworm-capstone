# Runbook

## Start and stop

```sh
./scripts/db-up.sh       # PostgreSQL 16, creates bookworm and bookworm_test
./scripts/start.sh       # jar and one instance (default port 8090)
./scripts/doctor.sh      # read-only readiness
./scripts/stop.sh        # stops only the pid this run started
```

In a harness that kills background children:

```sh
FOREGROUND=1 ./scripts/start.sh
```

## Health

| Check | Command |
| --- | --- |
| Liveness and database | `curl -s localhost:8090/actuator/health` |
| Build info | `curl -s localhost:8090/actuator/info` |
| API contract | `curl -s localhost:8090/openapi.yaml` |
| API reference | <http://localhost:8090/api-docs/> |

`doctor.sh` checks health, PostgreSQL, 26 seed books, the pid file and the
session endpoint.

## Database checks

```sql
-- Row and ledger conservation for a book
select id, stock_on_hand, stock_reserved from books where id = 1;
select sum(delta_on_hand), sum(delta_reserved) from inventory_ledger where book_id = 1;

-- One successful payment per order
select order_id, count(*) from payments where status = 'SUCCEEDED' group by order_id having count(*) > 1;

-- Pending reservations and their hold
select order_number, expires_at from orders where status = 'PENDING_PAYMENT';
```

## Recreate the databases

```sh
./scripts/reset-db.sh
```

This drops only `bookworm` and `bookworm_test`. Stop the app first. The next
start runs Flyway V1, V2 and V3 again.

## Common failures

| Symptom | Cause | Action |
| --- | --- | --- |
| Port 8080 answers with a Flask 404 | Another local service owns 8080 | Use the scripts, which default to 8090, or set `PORT` |
| `/api/catalog/home` returns 500 for a new account | A stale jar or a fallback bug | Rebuild with `start.sh`; the regression test is `homeForANewAccountFallsBackToFeaturedBooks` |
| Three orders reserve one copy | Stale book row read before the lock | `InventoryService.lockBooks` must call `EntityManager.refresh(..., PESSIMISTIC_WRITE)` |
| Browser keeps old JavaScript | Long-lived browser session | Start a fresh document, keep `Cache-Control: no-store` on static assets, bump the `?v=` query |
| Flyway checksum mismatch | An applied migration was edited | Restore the migration, or recreate the two Book Worm databases |
| A test returns 500 on review aggregate | Aggregate query shape | Use the two typed queries `averageRating` and `countForBook` |
| Payment is declined unexpectedly | Using a test card that fails Luhn | Use `4242 4242 4242 4242` |
| Order is pending after closing payment | The order was created before the dialog | Resume from My Orders or cancel it |

## Evidence

Keep these after a run:

- `local_docs/evidence/formal/tlc-correct.txt` and `tlc-broken.txt`;
- `local_docs/evidence/verify-ui/<timestamp>/result.json` and screenshots;
- `local_docs/evidence/accessibility/<timestamp>/summary.json`;
- `local_docs/evidence/coverage/jacoco.csv`.

`local_docs/` is private and gitignored by design. The deck and the video live
under `local_docs/presentation/`.
