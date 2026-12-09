#!/usr/bin/env bash
# Stop only the instance started by start.sh. Evidence is never touched.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
source scripts/env.sh
if [ ! -f "${APP_PID_FILE}" ]; then
  echo "No pid file; this run did not start an instance."
  exit 0
fi
PID="$(cat "${APP_PID_FILE}")"
if kill -0 "$PID" 2>/dev/null; then
  kill "$PID"
  for _ in $(seq 1 30); do
    kill -0 "$PID" 2>/dev/null || break
    sleep 1
  done
  if kill -0 "$PID" 2>/dev/null; then
    kill -9 "$PID"
  fi
  echo "Stopped Book Worm (pid ${PID})."
else
  echo "Process ${PID} is not running."
fi
rm -f "${APP_PID_FILE}"
