#!/usr/bin/env bash
# Run the TLA+ model twice: the correct model must pass, the broken model must
# fail on AtMostOneCharge. Results are written to local_docs/evidence/formal/.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
JAR="tools/tla2tools.jar"
URL="https://github.com/tlaplus/tlaplus/releases/download/v1.8.0/tla2tools.jar"
SHA="28db9aefb82351b746c3d87cfab58a9c82ae704ebcc9ee7544b79e68462d6f1b"

if [ ! -f "$JAR" ]; then
  mkdir -p tools
  echo "Downloading TLC ${URL}"
  curl -L --fail --silent --show-error -o "$JAR" "$URL"
fi
echo "${SHA}  ${JAR}" | shasum -a 256 -c -

OUT="local_docs/evidence/formal"
mkdir -p "$OUT"
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21}"
export PATH="$JAVA_HOME/bin:$PATH"

set +e
java -cp "$JAR" tlc2.TLC -config formal/BookwormCheckout.cfg -workers 4 formal/BookwormCheckout.tla > "$OUT/tlc-correct.txt" 2>&1
CORRECT=$?
java -cp "$JAR" tlc2.TLC -config formal/broken/BookwormCheckoutBroken.cfg -workers 4 formal/broken/BookwormCheckoutBroken.tla > "$OUT/tlc-broken.txt" 2>&1
BROKEN=$?
set -e

if [ "$CORRECT" -ne 0 ]; then
  echo "FAIL: the correct model did not pass. See $OUT/tlc-correct.txt"
  tail -30 "$OUT/tlc-correct.txt"
  exit 1
fi
if [ "$BROKEN" -eq 0 ] || ! grep -q "Invariant AtMostOneCharge is violated" "$OUT/tlc-broken.txt"; then
  echo "FAIL: the broken model did not fail on AtMostOneCharge. See $OUT/tlc-broken.txt"
  tail -30 "$OUT/tlc-broken.txt"
  exit 1
fi
echo "PASS: correct model has no violation."
grep -E "states generated|distinct states|depth of the complete" "$OUT/tlc-correct.txt" | tail -3
echo "PASS: broken model fails on AtMostOneCharge."
grep -E "Error: Invariant|State [0-9]|charges =" "$OUT/tlc-broken.txt" | tail -8
