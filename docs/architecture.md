# Architecture

Book Worm is one Spring Boot process with a PostgreSQL database and a static
single-page app. The browser uses the same origin for the UI, the API and the
generated SVG covers.

## Context

```mermaid
flowchart TB
  Reader[Reader in a browser]
  Admin[Reviewer or manager]
  App[Book Worm Spring Boot 3.5]
  DB[(PostgreSQL 16)]
  Gateway[Simulated gateway]
  Reader -->|HTML, CSS, JS, JSON| App
  Admin -->|OpenAPI, health, evidence| App
  App -->|JPA, row locks, Flyway| DB
  App -->|card and UPI validation| Gateway
```

## Checkout sequence

```mermaid
sequenceDiagram
  autonumber
  participant U as Reader
  participant API as Order API
  participant DB as PostgreSQL
  participant P as Payment API
  participant G as Gateway
  U->>API: POST /api/orders with address, coupon, points
  API->>DB: lock customer, lock books, read committed stock
  API->>DB: insert order PENDING_PAYMENT and reserve stock and points
  API-->>U: order number and total, hold expires in 15 minutes
  U->>P: POST payments with Idempotency-Key
  P->>DB: insert one PENDING payment for (order, key)
  P->>G: validate and authorize card or UPI
  G-->>P: approved or declined
  alt approved
    P->>DB: lock books, commit sale, consume points, award points
    P->>DB: order PAID, payment SUCCEEDED, clear cart
    P-->>U: confirmation
  else declined
    P->>DB: payment DECLINED, order stays PENDING_PAYMENT
    P-->>U: message, reservation held until expiry
  end
```

## Tables

```mermaid
erDiagram
  CUSTOMERS ||--o{ SESSIONS : owns
  CUSTOMERS ||--o{ CART_ITEMS : has
  CUSTOMERS ||--o{ WISHLIST_ITEMS : saves
  CUSTOMERS ||--o{ ORDERS : places
  CUSTOMERS ||--o{ REVIEWS : writes
  AUTHORS ||--o{ BOOKS : writes
  CATEGORIES ||--o{ BOOKS : groups
  BOOKS ||--o{ BOOK_TAGS : tagged
  BOOKS ||--o{ CART_ITEMS : in
  BOOKS ||--o{ WISHLIST_ITEMS : saved
  BOOKS ||--o{ REVIEWS : receives
  BOOKS ||--o{ ORDER_ITEMS : sold_as
  BOOKS ||--o{ INVENTORY_LEDGER : audited_by
  ORDERS ||--o{ ORDER_ITEMS : contains
  ORDERS ||--o{ ORDER_EVENTS : records
  ORDERS ||--o{ PAYMENTS : paid_by
  ORDERS ||--o{ INVENTORY_LEDGER : causes
```

The 15 domain tables are `customers`, `sessions`, `categories`, `authors`,
`books`, `book_tags`, `wishlist_items`, `cart_items`, `coupons`, `orders`,
`order_items`, `order_events`, `payments`, `inventory_ledger` and `reviews`.

### Why the ledger exists

`books.stock_on_hand` and `books.stock_reserved` are the fast read model.
`inventory_ledger` records every change:

| Reason | delta_on_hand | delta_reserved | When |
| --- | --- | --- | --- |
| `SEED` | +initial | 0 | Flyway seed |
| `RESERVE` | 0 | +quantity | Order created |
| `RELEASE` | 0 | -quantity | Cancel or expiry |
| `SALE` | -quantity | -quantity | Payment captured |
| `REFUND` | +quantity | 0 | A future refund path |

The invariant `sum(delta_on_hand) = stock_on_hand` and
`sum(delta_reserved) = stock_reserved` is asserted in
`CheckoutInvariantTest` after every generated operation. The database also has
check constraints for non-negative stock and `stock_reserved <= stock_on_hand`.

## Locking

Every checkout path locks in the same order:

1. The customer row, when gift points or the wallet are involved.
2. The book rows in ascending id order.
3. The order row.

`InventoryService.lockBooks` reads through `findAllById`, then calls
`EntityManager.refresh(book, PESSIMISTIC_WRITE)`. The refresh matters: a cart
query can already have loaded the book into the persistence context, and a plain
`SELECT ... FOR UPDATE` would return the stale managed instance without the
committed stock from the transaction that released the lock first. The
8-customer test failed before this refresh and passes after it.

## Money and tax

All amounts are integer cents. The order is:

1. `subtotal = sum(unit price x quantity)`
2. coupon discount, floored for a percentage and capped by the coupon maximum
3. gift point discount, capped at 20% of the subtotal and at the available balance
4. `taxable = subtotal - coupon - points`
5. `tax = (taxable x 13 + 50) / 100` (half up to the cent)
6. delivery: $6.99, or free when the subtotal is at least $50.00
7. `total = taxable + tax + delivery`

The card is charged exactly `total`. The server ignores any price in the request.

## Order states

```mermaid
stateDiagram-v2
  [*] --> PENDING_PAYMENT
  PENDING_PAYMENT --> PAID: capture
  PENDING_PAYMENT --> CANCELLED: customer cancel
  PENDING_PAYMENT --> EXPIRED: timer
  PAID --> SHIPPED
  SHIPPED --> DELIVERED
```

Declines are payment attempts, not order states. This lets a reader retry a
declined card while the reservation is held.

## API surface

The OpenAPI 3.1 contract has 21 paths and 28 operations. `OpenApiContractTest`
parses it with swagger-parser and asserts the journey paths and the required
`Idempotency-Key` header. The controllers are hand written to the contract.

## Security

- Session tokens are 32 random bytes, stored as a SHA-256 hash, sent in an
  HttpOnly, SameSite=Lax cookie, rotated at login and registration.
- Passwords use bcrypt with cost 10.
- Login and registration are rate limited to 20 attempts per minute per address.
- State-changing API calls reject a foreign `Origin`.
- Every order, wishlist and review query is scoped by customer id.
- Response headers set CSP, `nosniff`, `DENY` framing and a strict referrer policy.
- Prices and totals are server-side; request fields are validated with Jakarta
  Bean Validation and errors use RFC 9457 problem JSON.

## What is out of scope

The model and tests prove the store's checkout contract. They do not prove a
card network, settlement, carrier delivery, a multi-node saga, or a full identity
provider. The TLA+ model covers three orders and one copy per order. The Java
tests cover multi-copy orders, gateway declines, wallet and gift points against
real PostgreSQL.
