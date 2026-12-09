# Book Worm

Book Worm is the AI Specialist Cloud FullStack capstone: an e-bookstore that
proves one checkout vertical slice end to end. The brief asks for a backend built
with an agentic IDE. This build uses **Codex** as the agentic IDE. IBM BOB and
AWS Kiro are not used.

The store has a catalogue, search and filters, book detail with reviews and a
wishlist, a server-side cart, coupons, gift points, address checkout, card, UPI
and wallet payment, a confirmation, order history, cancel and buy again.

The correctness work is the point:

- stock is reserved at checkout and captured at payment;
- one idempotency key produces one charge and one stock decrement;
- a bounded TLA+ model checks the checkout state machine, and a deliberately
  broken model must fail;
- 35 Java tests run against PostgreSQL, including 12 concurrent retries with one
  key, 8 customers competing for one copy, and 24 generated operation sequences;
- a browser purchase is proven with screenshots, a JSON result and database
  side-effect checks;
- axe-core reports zero violations on seven pages, including the payment dialog.

## Stack

| Layer | Choice |
| --- | --- |
| Runtime | Java 21, Spring Boot 3.5.16 |
| Data | PostgreSQL 16, Flyway, Spring Data JPA |
| Contract | OpenAPI 3.1.0, hand written, parsed in the test build |
| UI | Accessible single-page app, IBM Plex, no framework |
| Tests | JUnit 5, MockMvc, jqwik, JaCoCo |
| Formal | TLA+ and TLC 1.8.0 |
| Browser proof | openbrowser-ai, axe-core 4.10.3 |
| Agent | Codex, contract first, with the prompts and decisions saved in `local_docs/` |

## Quick start

Prerequisites: Java 21, Maven 3.10, PostgreSQL 16. On macOS:

```sh
brew install openjdk@21 maven postgresql@16
```

Run:

```sh
./scripts/db-up.sh        # start PostgreSQL and create bookworm and bookworm_test
./scripts/start.sh        # build the jar and start the store on port 8090
./scripts/doctor.sh       # health, seed, session and pid checks
```

Open <http://localhost:8090>. The API reference is at
<http://localhost:8090/api-docs/> and the contract at `/openapi.yaml`.

Port 8080 is used by another local service on this machine, so the scripts
default to 8090. To use another port:

```sh
PORT=8081 ./scripts/start.sh
```

Stop only the instance this run started:

```sh
./scripts/stop.sh
```

### Demo data

| Item | Value |
| --- | --- |
| Reader | `reader@bookworm.test` |
| Password | Generated at first start, written to `local_docs/run/demo-password.txt`. Set `DEMO_PASSWORD` before start to choose it. |
| Gift points | 500 |
| Wallet | $250.00 |
| Catalogue | 26 books, 16 categories, 16 reviews |
| Coupons | `READMORE10` (10%, minimum $15, maximum $10), `FIRSTORDER5` ($5 off, minimum $15), `SHELF20` (20%, minimum $50, maximum $20) |

Payment test values:

| Method | Success | Decline |
| --- | --- | --- |
| Card | `4242 4242 4242 4242`, any future expiry, any 3 digit CVV | `4000 0000 0000 0002` |
| UPI | `reader@upi` | `fail@upi` |
| Wallet | Demo reader balance | A new account has $0.00 |

## Rules that the server enforces

- Prices and totals are integer cents, calculated from the database. A price
  sent by the browser is ignored.
- Coupon, then gift points, then 13% HST, then delivery. Delivery is free when
  the subtotal is $50.00 or more.
- Gift points are redeemed in blocks of 100, at 100 points = $1.00, capped at
  20% of the subtotal. A paid order earns 1 point per full dollar.
- Checkout reserves stock and gift points for 15 minutes. Cancel, expiry or a
  failed order releases them.
- `Idempotency-Key` is required for a payment. The unique
  `(order_id, idempotency_key)` row returns the first result on a retry.
- The payment gateway is simulated. It validates card length, Luhn, expiry, CVV
  and UPI syntax, and it declines the documented test values.
- Order history, wishlist and reviews are scoped to the signed-in account. A
  different account receives 404 for an order id.

## Pull request

The capstone pull request is open at
<https://github.com/billy-enrizky/bookworm-capstone/pull/1>. The repository is
private. Invite the manager from the repository settings.

## Verification

| Command | What it runs | Expected result |
| --- | --- | --- |
| `./scripts/test.sh` | 34 JUnit tests plus 1 jqwik property, against PostgreSQL | 35 pass |
| `./scripts/coverage.sh` | JaCoCo line and branch coverage | report in `local_docs/evidence/coverage/` |
| `./formal/run.sh` | TLC on the correct and broken checkout models | correct: 376 generated, 125 distinct states, depth 7; broken: `AtMostOneCharge` violation after 4 states |
| `./scripts/verify-ui.sh` | one browser purchase, screenshots, JSON, database checks | order paid once, stock falls by one per book, reservations are 0 |
| `./scripts/a11y.sh` | axe-core and structural checks on 7 pages | zero violations, skip link moves focus to main |

The project verification skill is in `.cursor/skills/verify-bookworm/`. It is a
working artifact for agents and is not committed, because `.cursor/` is a
protected folder in the global git rules. The feature map covers catalogue,
detail, cart and checkout, payment, and orders.

Evidence is written under `local_docs/evidence/`, which is also intentionally
private and gitignored:

- `verify-ui/<timestamp>/`: screenshots, `result.json`, database values;
- `accessibility/<timestamp>/`: `summary.json`, screenshots;
- `formal/`: TLC runs and the jar SHA-256;
- `coverage/`: JaCoCo CSV.

## Architecture

```mermaid
flowchart LR
  B[Browser SPA] -->|JSON and BW_SESSION cookie| A[Spring Boot API]
  A --> S[Checkout, payment, catalog services]
  S --> P[(PostgreSQL 16)]
  S --> G[Simulated payment gateway]
  P --> L[inventory_ledger and order_events]
```

The checkout state machine:

```mermaid
stateDiagram-v2
  [*] --> PENDING_PAYMENT: place order, reserve stock and points
  PENDING_PAYMENT --> PAID: payment captured, commit sale
  PENDING_PAYMENT --> CANCELLED: customer cancels, release
  PENDING_PAYMENT --> EXPIRED: 15 minute window closes, release
  PAID --> SHIPPED
  SHIPPED --> DELIVERED
```

More detail is in [`docs/architecture.md`](docs/architecture.md) and
[`docs/runbook.md`](docs/runbook.md). The wireframe-to-code matrix is in
[`docs/traceability.md`](docs/traceability.md).

## Agent use

Codex did the work through these steps, all saved in `local_docs/specs/`:

1. Read the 12-slide brief and the six wireframes.
2. Sharpened the task and reframed it with the vocabulary of checkout
   correctness: reservation, idempotency, saga, invariant, model checking.
3. Wrote the schema and the OpenAPI contract before the controllers.
4. Built the service, then wrote failing tests for pricing, stock, idempotency
   and authorization.
5. Used the tests to find and fix two real bugs:
   - the recommendation fallback added to an immutable list for a new account;
   - a cart query loaded the book row before the write lock, so concurrent
     checkouts read stale stock and three orders could reserve one copy. The fix
     refreshes each locked book inside the transaction; the 8-customer
     concurrency test now passes.
6. Ran TLC on the correct model and on a broken model, and saved both traces.
7. Drove the real browser through a purchase and an accessibility audit, fixed
   the ARIA tab structure and the definition list, and reran both.

The brief's slide 12 workflow maps to this repository:

| Brief step | Where it is |
| --- | --- |
| Analyze wireframes | `local_docs/source/`, `docs/traceability.md` |
| Open the agentic IDE | Codex |
| Generate the OpenAPI spec | `openapi/openapi.yaml` |
| Generate Spring Boot code | `src/main/java/com/bookworm/` |
| Set up the project | Maven wrapper not used; `scripts/start.sh`, `README.md` |
| Configure PostgreSQL | `scripts/db-up.sh`, `src/main/resources/application.yml` |
| Run the application | `./scripts/start.sh` |
| Test APIs | `src/test/java/`, `scripts/verify-ui.sh` |
| Git check-in and PR | `docs/pull-request.md`, branch `feature/bookworm-capstone` |

## Capstone deliverables

| Deliverable | Path |
| --- | --- |
| Slide deck, HTML | `local_docs/presentation/bookworm-capstone/Book Worm.html` |
| Slide deck, editable PPTX | `local_docs/presentation/bookworm-capstone/Book Worm.pptx` |
| Narrated video, 3:03, 1080p | `local_docs/presentation/bookworm-capstone/Book Worm Demo 3 Minutes.mp4` |
| Full walkthrough, 11:56, 1080p | `local_docs/presentation/bookworm-capstone/Book Worm Demo.mp4` |
| Pull request | <https://github.com/billy-enrizky/bookworm-capstone/pull/1> |

The 3:03 video is the capstone submission cut: live checkout, the API reference, the TLC and concurrency proof, the test, accessibility and latency slides, and the repository link. The 11:56 video is the full walkthrough of the 34-slide deck.

## Limits

- The payment gateway is a deterministic simulation, not a card network. It
  proves the store's side of the contract, not settlement.
- Shipping and delivery are represented by order states and a delivery estimate.
  There is no carrier integration.
- Email receipts are represented by the confirmation screen and the order email
  field. No email is sent.
- One PostgreSQL node and one application instance. The design uses row locks
  and local transactions; a multi-region saga and an outbox are out of scope.
- Authentication is a session cookie with bcrypt passwords, a login rate limit
  and an origin check. It is not a full identity provider.
- The TLA+ model uses one copy per order and three orders. Multi-copy arithmetic
  is covered by the Java tests.

## License

The source is provided for the capstone review. IBM Plex is licensed under the
SIL Open Font License; the licence text is in `src/main/resources/static/fonts/`.
