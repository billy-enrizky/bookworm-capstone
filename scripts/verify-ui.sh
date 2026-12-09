#!/usr/bin/env bash
# One real purchase through the browser, with screenshots, a JSON result and
# database side-effect checks. Starts and stops the OpenBrowser daemon only if
# this run started it.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
source scripts/env.sh
BASE_URL="${BASE_URL:-http://localhost:${PORT}}"
STAMP="$(date +%Y%m%d-%H%M%S)"
OUT="local_docs/evidence/verify-ui/${STAMP}"
mkdir -p "$OUT"
OUT_ABS="$ROOT/$OUT"
VERIFY_PASSWORD="Test-$(date +%s)-$RANDOM"
printf '{"out":"%s","base":"%s","password":"%s"}\n' "$OUT_ABS" "$BASE_URL" "$VERIFY_PASSWORD" > /tmp/bookworm-ob.json

status="$(openbrowser-ai daemon status 2>&1 || true)"
case "$status" in
  *daemon_not_running*) OWNED=1 ;;
  *) OWNED=0 ;;
esac

cleanup() {
  if [ "${OWNED:-0}" = "1" ]; then
    openbrowser-ai daemon stop >/dev/null 2>&1 || true
    for _ in $(seq 1 30); do
      status="$(openbrowser-ai daemon status 2>&1 || true)"
      case "$status" in *daemon_not_running*) break ;; esac
      sleep 1
    done
    openbrowser-ai daemon force-stop >/dev/null 2>&1 || true
  fi
}
trap cleanup EXIT

./scripts/doctor.sh >/dev/null
BEFORE1="$(psql -U "${DB_USER}" -d bookworm -tAc 'select stock_on_hand from books where id=1')"
BEFORE7="$(psql -U "${DB_USER}" -d bookworm -tAc 'select stock_on_hand from books where id=7')"

openbrowser-ai -c - <<'PY'
import os, json
cfg = json.load(open("/tmp/bookworm-ob.json"))
base = cfg["base"]
out = cfg["out"]

async def shot(name):
    await browser.take_screenshot(path=os.path.join(out, name), full_page=True)

# Start from a clean session and a fresh document, so a cached app.js cannot
# hide a change.
await navigate(base + "/?run=" + str(int(__import__("time").time())))
await wait(2)
await navigate(base + "/#/account")
await wait(1)
if await evaluate("!!document.querySelector('[data-action=logout]')"):
    await click_selector("[data-action=logout]")
    await wait(2)

await navigate(base + "/#/login")
await wait(1)
await click_selector('[data-action="auth-tab"][data-tab="register"]')
await wait(1)
email = "verify-" + str(int(__import__("time").time())) + "@bookworm.test"
await fill_selector("#reg-name", "Verification Reader")
await fill_selector("#reg-email", email)
await fill_selector("#reg-password", cfg["password"])
await click_selector("#register-form button[type=submit]")
await wait(2)
assert "Hi," in await evaluate("document.getElementById('account-link').textContent"), "registration did not sign in"

await navigate(base + "/#/")
await wait(2)
await shot("01-home.png")
assert await evaluate("document.querySelectorAll('.book-card').length") == 9

await navigate(base + "/#/book/the-art-of-focus")
await wait(2)
await shot("02-detail.png")
assert await evaluate("document.querySelector('h1').textContent") == "The Art of Focus"

# Wishlist: add, see it on the wishlist page, remove it.
await click_selector('[data-action="wishlist"]')
await wait(1)
assert "In wishlist" in await evaluate("document.querySelector('[data-action=wishlist]').textContent")
await navigate(base + "/#/wishlist")
await wait(1)
assert await evaluate("document.querySelectorAll('.wish-card').length") == 1
await shot("02b-wishlist.png")
await click_selector("[data-action=remove-wish]")
await wait(1)
assert await evaluate("document.querySelectorAll('.wish-card').length") == 0

# Review: one review from this new account, then confirm it appears.
await navigate(base + "/#/book/the-art-of-focus")
await wait(1)
await click_selector('label[for="rating-5"]')
await fill_selector("#review-body", "The focus routine is short enough to keep every morning.")
await click_selector("#review-form button[type=submit]")
await wait(2)
assert "The focus routine is short enough" in await evaluate("document.body.textContent")
await shot("02c-review.png")

await click_selector('[data-action="add"]')
await wait(1)

await navigate(base + "/#/book/joy-of-minimalism")
await wait(2)
await click_selector('[data-action="add"]')
await wait(1)

await navigate(base + "/#/cart")
await wait(2)
await fill_selector("#coupon", "READMORE10")
await click_selector('[data-action="apply-offer"]')
await wait(1)
assert await evaluate("document.querySelector('.summary .row.total dd').textContent") == "$47.66", "unexpected cart total"
await shot("03-cart.png")

await fill_selector("#ship-address1", "12 Queen St W")
await fill_selector("#ship-city", "Toronto")
await fill_selector("#ship-region", "ON")
await fill_selector("#ship-postal", "M5H 2N2")
await fill_selector("#ship-phone", "+1 416 555 0142")
await click_selector('[data-action="pay-now"]')
await wait_for_selector("#payment-form", timeout=8.0)
await fill_selector("#cc-number", "4242 4242 4242 4242")
await fill_selector("#cc-name", "Verification Reader")
await fill_selector("#cc-expiry", "12/29")
await fill_selector("#cc-cvv", "123")
await shot("04-payment.png")
await click_selector("#pay-submit")
await wait_for_selector(".confirm-dialog", timeout=10.0)
assert await evaluate("document.querySelector('#confirm-title').textContent") == "Your purchase is complete"
order_number = await evaluate("document.querySelector('.confirm-dialog .note strong').textContent")
await shot("05-confirmation.png")

await click_selector('[data-action="view-orders"]')
await wait(2)
assert await evaluate("document.querySelector('h1').textContent") == "My Orders"
assert await evaluate("!!document.querySelector('.badge.paid')")
await shot("06-orders.png")

result = {
    "email": email,
    "orderNumber": order_number,
    "cartTotal": "$47.66",
    "payment": "SUCCEEDED",
    "screenshots": sorted([f for f in os.listdir(out) if f.endswith(".png")]),
    "checked": [
        "registration signs in a new reader",
        "home shows 9 cards",
        "detail shows The Art of Focus",
        "wishlist add and remove round trip",
        "review submitted and rendered",
        "two books added to the cart",
        "READMORE10 applied to a $39.98 subtotal",
        "address accepted and order created",
        "card 4242 paid and confirmation shown",
        "order history shows a Paid badge"
    ]
}
open(os.path.join(out, "result.json"), "w").write(json.dumps(result, indent=2) + "\n")
PY

ORDER_NUMBER="$(jq -r .orderNumber "${OUT}/result.json")"
ORDER_ID="$(psql -U "${DB_USER}" -d bookworm -tAc "select id from orders where order_number='${ORDER_NUMBER}'")"
AFTER1="$(psql -U "${DB_USER}" -d bookworm -tAc 'select stock_on_hand from books where id=1')"
AFTER7="$(psql -U "${DB_USER}" -d bookworm -tAc 'select stock_on_hand from books where id=7')"
PAYMENTS="$(psql -U "${DB_USER}" -d bookworm -tAc "select count(*) from payments where order_id='${ORDER_ID}'::uuid and status='SUCCEEDED'")"
RESERVED1="$(psql -U "${DB_USER}" -d bookworm -tAc 'select stock_reserved from books where id=1')"
RESERVED7="$(psql -U "${DB_USER}" -d bookworm -tAc 'select stock_reserved from books where id=7')"

[ "$((BEFORE1 - AFTER1))" -eq 1 ] || { echo "FAIL book 1 stock did not fall by 1"; exit 1; }
[ "$((BEFORE7 - AFTER7))" -eq 1 ] || { echo "FAIL book 7 stock did not fall by 1"; exit 1; }
[ "$PAYMENTS" = "1" ] || { echo "FAIL expected one successful payment, found ${PAYMENTS}"; exit 1; }
[ "$RESERVED1" = "0" ] && [ "$RESERVED7" = "0" ] || { echo "FAIL reservations were not released"; exit 1; }

jq --arg before1 "$BEFORE1" --arg after1 "$AFTER1" --arg before7 "$BEFORE7" --arg after7 "$AFTER7" \
   --arg payments "$PAYMENTS" --arg orderId "$ORDER_ID" \
   '.database = {book1StockBefore: ($before1|tonumber), book1StockAfter: ($after1|tonumber),
                 book7StockBefore: ($before7|tonumber), book7StockAfter: ($after7|tonumber),
                 successfulPayments: ($payments|tonumber), orderId: $orderId}' \
   "${OUT}/result.json" > "${OUT}/result.tmp" && mv "${OUT}/result.tmp" "${OUT}/result.json"

echo "PASS: browser purchase completed."
echo "Evidence: ${OUT}"
jq -c '{orderNumber, payment, database}' "${OUT}/result.json"
