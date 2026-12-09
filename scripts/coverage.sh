#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
source scripts/env.sh
./scripts/db-up.sh >/dev/null
mvn -q test jacoco:report
mkdir -p local_docs/evidence/coverage
cp target/site/jacoco/jacoco.csv local_docs/evidence/coverage/jacoco.csv
uv run --quiet python - <<'PY'
import csv, logging
logging.basicConfig(level=logging.INFO, format="%(message)s")
rows=list(csv.DictReader(open('target/site/jacoco/jacoco.csv')))
def pct(covered, missed):
    total=covered+missed
    return 0 if total==0 else 100*covered/total
for r in rows:
    if r['PACKAGE'].startswith('com.bookworm'):
        line=pct(int(r['LINE_COVERED']), int(r['LINE_MISSED']))
        branch=pct(int(r['BRANCH_COVERED']), int(r['BRANCH_MISSED']))
        logging.info("%-34s lines %5.1f%%  branches %5.1f%%", r['PACKAGE']+'.'+r['CLASS'], line, branch)
PY
