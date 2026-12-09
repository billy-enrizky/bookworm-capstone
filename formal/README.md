# Formal verification of the checkout state machine

The model is a bounded TLA+ description of the checkout in `OrderService` and
`PaymentService`. It checks every interleaving of place, pay, retry, cancel and
expiry for three orders and three copies of one book.

## What each action maps to

| TLA+ action | Java code |
| --- | --- |
| `Place(o)` | `OrderService.create`: insert `PENDING_PAYMENT`, call `InventoryService.reserve` |
| `Pay(o)` | `PaymentService.complete`: guard `PENDING_PAYMENT`, `InventoryService.commitSale` |
| `IdempotentRetry(o)` | `PaymentService.begin`: existing `(order_id, idempotency_key)` returns the stored result |
| `Cancel(o)` | `OrderService.cancel`: `release(order, CANCELLED, ...)` |
| `Expire(o)` | `OrderService.expireDueOrders`: `release(order, EXPIRED, ...)` |

## Properties

| Property | Plain sentence | Java and database check |
| --- | --- | --- |
| `StockNonNegative` | Stock never goes below zero. | `books.stock_on_hand >= 0` check constraint |
| `ReservedNonNegative` | Reserved stock never goes below zero. | `books.stock_reserved >= 0` check constraint |
| `NoOversell` | Reserved stock never exceeds on-hand stock. | `books_reserved_le_hand` check constraint and `InventoryService.lockBooks` |
| `ReservationExact` | Reserved stock equals the number of pending orders. | `CheckoutInvariantTest.assertInvariants` |
| `Conservation` | On-hand stock plus paid copies equals the initial stock. | `inventory_ledger` sums in `CheckoutInvariantTest` |
| `AtMostOneCharge` | One order is charged at most once. | Unique `(order_id, idempotency_key)`, one `SUCCEEDED` payment, `CheckoutConcurrencyTest` |

## Scope and limits

- Each order reserves one copy. The arithmetic for two or more copies is covered
  by `CheckoutApiTest` and `CheckoutConcurrencyTest` against PostgreSQL.
- The model does not include time, the gateway, gift points, wallet funds or
  multiple books. Those are tested against the real services.
- The model checks every reachable state inside three orders and three copies.
  It does not prove the whole system.

## Run

```sh
./formal/run.sh
```

The script downloads `tla2tools.jar` v1.8.0, verifies its SHA-256, runs the
correct model, then runs the broken model. The correct model must exit 0 with no
violation. The broken model must exit with `AtMostOneCharge is violated`.

The expected correct run is 376 generated states, 125 distinct states and a
graph depth of 7. The broken run finds the double charge after four states:
place, pay, pay again.

Read a TLC counterexample with the `/statechart` skill, which turns the trace
into a short sequence in plain words.
