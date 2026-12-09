#!/usr/bin/env bash
# Read-only readiness check for the verification skill.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
source scripts/env.sh
FAIL=0
if ! curl -fsS "http://localhost:${PORT}/actuator/health" > /tmp/bookworm-health.json 2>/dev/null; then
  echo "FAIL health endpoint is not reachable on port ${PORT}"; FAIL=1
else
  if grep -q '"status":"UP"' /tmp/bookworm-health.json; then
    echo "OK health endpoint is UP"
  else
    echo "FAIL health payload: $(cat /tmp/bookworm-health.json)"; FAIL=1
  fi
fi
if pg_isready -q; then echo "OK PostgreSQL is accepting connections"; else echo "FAIL PostgreSQL is down"; FAIL=1; fi
COUNT="$(psql -U "${DB_USER}" -d bookworm -tAc 'select count(*) from books' 2>/dev/null || echo 0)"
if [ "$COUNT" -ge 26 ]; then echo "OK catalogue seed is present (${COUNT} books)"; else echo "FAIL catalogue seed is missing (${COUNT} books)"; FAIL=1; fi
if [ -f "${APP_PID_FILE}" ] && kill -0 "$(cat "${APP_PID_FILE}")" 2>/dev/null; then
  echo "OK this run owns pid $(cat "${APP_PID_FILE}")"
else
  echo "INFO no pid file; the instance was started outside this run"
fi
CODE="$(curl -s -o /tmp/bookworm-session.json -w '%{http_code}' "http://localhost:${PORT}/api/session" || true)"
if [ "$CODE" = "200" ] || [ "$CODE" = "401" ]; then
  echo "OK session endpoint answers (${CODE})"
else
  echo "FAIL session endpoint returned ${CODE}"; FAIL=1
fi
exit "$FAIL"
