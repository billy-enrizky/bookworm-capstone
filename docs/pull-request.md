# Pull request: Book Worm capstone

Pull request: <https://github.com/billy-enrizky/bookworm-capstone/pull/1>

## Summary

Adds the Book Worm vertical slice for the AI Specialist Cloud FullStack capstone,
built with Codex: catalogue, detail, reviews, wishlist, cart, coupons, gift
points, address checkout, card, UPI and wallet payment, confirmation, order
history, cancel and buy again.

## Correctness

- Stock reservation and capture with row locks and an immutable ledger.
- Required `Idempotency-Key` with a unique `(order_id, idempotency_key)` row.
- Bounded TLA+ model: 376 generated states, 125 distinct, depth 7, no violation.
- Broken model: `AtMostOneCharge` violated after place, pay, pay again.
- 35 Java tests against PostgreSQL: pricing, API, 12-way concurrent retry,
  8 customers for one copy, 24 generated operation sequences, authorization.
- Browser purchase evidence: order paid once, stock falls by one per book,
  reservations return to zero.
- axe-core: zero violations on seven pages, including the payment dialog.

## How Codex was used

Contract first, then service, then tests. Codex found and fixed two real bugs:
an immutable-list fallback for new accounts and a stale read before the stock
lock that allowed three orders to reserve one copy. The prompts and decisions are
in `local_docs/specs/`.

## Test plan

```sh
./scripts/db-up.sh
./scripts/test.sh
./formal/run.sh
./scripts/verify-ui.sh
./scripts/a11y.sh
```

## Deliverables

The 34-slide IBM Carbon deck, its editable PPTX and the 11:56 narrated video are in `local_docs/presentation/bookworm-capstone/`. The evidence pack is in `local_docs/evidence/`.

## Notes

- The payment gateway is simulated. This change proves the store's contract.
- Port 8080 is used by another local service; the scripts default to 8090.
- `.cursor/`, `local_docs/` and presentation files are intentionally untracked.
