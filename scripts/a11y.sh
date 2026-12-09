#!/usr/bin/env bash
# axe-core plus structural checks on the Book Worm pages. Fails on any serious
# or critical axe violation, a missing h1, an unlabeled control, a missing main
# landmark, a positive tabindex, or a link or button with no accessible name.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
source scripts/env.sh
BASE_URL="${BASE_URL:-http://localhost:${PORT}}"
STAMP="$(date +%Y%m%d-%H%M%S)"
OUT="local_docs/evidence/accessibility/${STAMP}"
mkdir -p "$OUT"
OUT_ABS="$ROOT/$OUT"
VERIFY_PASSWORD="Test-$(date +%s)-$RANDOM"
printf '{"out":"%s","base":"%s","password":"%s"}\n' "$OUT_ABS" "$BASE_URL" "$VERIFY_PASSWORD" > /tmp/bookworm-ob.json

status="$(openbrowser-ai daemon status 2>&1 || true)"
case "$status" in *daemon_not_running*) OWNED=1 ;; *) OWNED=0 ;; esac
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

openbrowser-ai -c - <<'PY'
import os, json
cfg = json.load(open("/tmp/bookworm-ob.json"))
base = cfg["base"]
out = cfg["out"]
pages = []

async def inject_axe():
    await evaluate("""(function(){
      if (!window.axe) {
        const s = document.createElement('script');
        s.src = '/vendor/axe.min.js';
        s.async = false;
        document.head.appendChild(s);
      }
      return true;
    })()""")
    for _ in range(40):
        if await evaluate("typeof axe !== 'undefined'"):
            return
        await wait(0.25)
    raise AssertionError("axe did not load from /vendor/axe.min.js")

STRUCT = """(function(){
  const headings = Array.from(document.querySelectorAll('h1,h2,h3,h4,h5,h6'));
  const h1s = headings.filter(h => h.tagName === 'H1');
  let prev = 0, skips = [];
  headings.forEach(h => { const lvl = +h.tagName[1]; if (prev && lvl > prev + 1) skips.push(h.tagName + ' after h' + prev); prev = lvl; });
  const imgs = Array.from(document.querySelectorAll('img'));
  const labelsFor = id => id && document.querySelector('label[for="' + id + '"]');
  const controls = Array.from(document.querySelectorAll('input:not([type=hidden]),select,textarea'));
  const unlabeled = controls.filter(el => !(el.getAttribute('aria-label') || el.getAttribute('aria-labelledby') || labelsFor(el.id) || el.closest('label') || el.getAttribute('title')));
  const name = el => (el.getAttribute('aria-label') || el.textContent || '').trim();
  const namelessLinks = Array.from(document.querySelectorAll('a[href]')).filter(a => !a.getAttribute('aria-hidden') && !(name(a) || a.querySelector('img[alt]')));
  const namelessButtons = Array.from(document.querySelectorAll('button')).filter(b => !name(b));
  const positive = Array.from(document.querySelectorAll('[tabindex]')).filter(el => parseInt(el.getAttribute('tabindex'), 10) > 0);
  return {
    h1Count: h1s.length, headingCount: headings.length, skippedLevels: skips,
    images: imgs.length, imagesMissingAlt: imgs.filter(i => i.getAttribute('alt') === null).length,
    controls: controls.length, unlabeledControls: unlabeled.map(e => e.id || e.name || e.tagName),
    main: document.querySelectorAll('main').length,
    nav: document.querySelectorAll('nav,[role=navigation]').length,
    banner: document.querySelectorAll('header,[role=banner]').length,
    contentinfo: document.querySelectorAll('footer,[role=contentinfo]').length,
    positiveTabindex: positive.length,
    namelessLinks: namelessLinks.length, namelessButtons: namelessButtons.length
  };
})()"""

async def audit(name):
    await wait(1)
    await browser.take_screenshot(path=os.path.join(out, name + ".png"), full_page=True)
    await inject_axe()
    axe = await evaluate("""(async () => {
      const r = await axe.run(document, { runOnly: { type: 'tag', values: ['wcag2a','wcag2aa','wcag21a','wcag21aa','wcag22aa'] } });
      return { violations: r.violations.map(v => ({ id: v.id, impact: v.impact, help: v.help, nodes: v.nodes.length,
        targets: v.nodes.slice(0, 5).map(n => n.target.join(' ')), summary: v.nodes[0] && v.nodes[0].failureSummary })),
        passes: r.passes.length, incomplete: r.incomplete.length };
    })()""")
    structural = await evaluate(STRUCT)
    pages.append({"page": name, "axe": axe, "structural": structural})

async def logout():
    await navigate(base + "/#/account")
    await wait(1)
    if await evaluate("!!document.querySelector('[data-action=logout]')"):
        await click_selector("[data-action=logout]")
        await wait(2)

await navigate(base + "/?run=" + str(int(__import__("time").time())))
await wait(2)
await logout()
await navigate(base + "/#/")
await audit("home")
await navigate(base + "/#/book/the-art-of-focus")
await audit("detail")
await navigate(base + "/#/login")
await audit("login")

await click_selector('[data-action="auth-tab"][data-tab="register"]')
await wait(1)
email = "a11y-" + str(int(__import__("time").time())) + "@bookworm.test"
await fill_selector("#reg-name", "Accessibility Reader")
await fill_selector("#reg-email", email)
await fill_selector("#reg-password", cfg["password"])
await click_selector("#register-form button[type=submit]")
await wait(2)

await navigate(base + "/#/book/the-art-of-focus")
await wait(1)
await click_selector('[data-action="add"]')
await wait(1)
await navigate(base + "/#/book/joy-of-minimalism")
await wait(1)
await click_selector('[data-action="add"]')
await wait(1)
await navigate(base + "/#/cart")
await audit("cart")

await fill_selector("#ship-address1", "12 Queen St W")
await fill_selector("#ship-city", "Toronto")
await fill_selector("#ship-region", "ON")
await fill_selector("#ship-postal", "M5H 2N2")
await fill_selector("#ship-phone", "+1 416 555 0142")
await click_selector('[data-action="pay-now"]')
await wait_for_selector("#payment-form", timeout=8.0)
await audit("payment")
await click_selector("[data-action=close-overlay]")
await wait(2)
await evaluate("""(async () => {
  const r = await fetch('/api/orders'); const orders = await r.json();
  for (const o of orders) if (o.status === 'PENDING_PAYMENT') {
    await fetch('/api/orders/' + o.id + '/cancel', { method: 'POST' });
  }
  return true;
})()""")

await navigate(base + "/#/orders")
await audit("orders")
await navigate(base + "/#/account")
await audit("account")

await navigate(base + "/#/")
await wait(2)
first_focusable = await evaluate("""(function(){
  const els = [...document.querySelectorAll('a[href],button,input,select,textarea,[tabindex]')]
    .filter(el => el.offsetParent !== null && el.tabIndex >= 0);
  const el = els[0];
  return el ? (el.className + '|' + (el.textContent || '').trim()) : 'none';
})()""")
shot_before = await evaluate("document.activeElement.tagName")
await evaluate("document.querySelector('.skip-link').focus()")
first = await evaluate("document.activeElement.className + '|' + document.activeElement.textContent.trim()")
await send_keys("Enter")
await wait(0.5)
after = await evaluate("document.activeElement.id + '|' + document.activeElement.tagName")
assert "skip-link" in first_focusable, "first focusable is not the skip link: " + first_focusable
assert after.startswith("main"), "skip link did not move focus to main: " + after
keyboard = {"firstFocusable": first_focusable, "focusedSkipLink": first,
            "afterSkipLinkEnter": after, "initial": shot_before}

serious = sum(1 for p in pages for v in p["axe"]["violations"] if v["impact"] in ("serious", "critical"))
total = sum(len(p["axe"]["violations"]) for p in pages)
summary = {"baseUrl": base, "pages": pages, "keyboard": keyboard,
           "seriousOrCritical": serious, "totalViolations": total}
open(os.path.join(out, "summary.json"), "w").write(json.dumps(summary, indent=2) + "\n")
PY

SERIOUS="$(jq -r .seriousOrCritical "${OUT}/summary.json")"
TOTAL="$(jq -r .totalViolations "${OUT}/summary.json")"
BAD="$(jq -r '[.pages[] | select(.structural.h1Count != 1 or .structural.main != 1 or .structural.imagesMissingAlt > 0 or (.structural.unlabeledControls|length) > 0 or .structural.positiveTabindex > 0 or .structural.namelessLinks > 0 or .structural.namelessButtons > 0)] | length' "${OUT}/summary.json")"
echo "Accessibility evidence: ${OUT}"
jq -r '.pages[] | "\(.page): axe violations \(.axe.violations|length), serious \( [.axe.violations[]|select(.impact=="serious" or .impact=="critical")]|length )"' "${OUT}/summary.json"
jq -r '"keyboard: first focusable -> \(.keyboard.firstFocusable); after Enter -> \(.keyboard.afterSkipLinkEnter)"' "${OUT}/summary.json"
[ "$SERIOUS" = "0" ] || { echo "FAIL ${SERIOUS} serious or critical axe violations"; exit 1; }
[ "$BAD" = "0" ] || { echo "FAIL structural checks on ${BAD} page(s)"; exit 1; }
echo "PASS: no serious or critical axe violations and structural checks pass (${TOTAL} total minor/moderate findings)."
