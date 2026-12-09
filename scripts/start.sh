#!/usr/bin/env bash
# Build the jar and start one verified instance. Reuses a healthy instance on
# the same port and records no pid, so stop.sh never kills a server it did not start.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
source scripts/env.sh
mkdir -p local_docs/run
./scripts/db-up.sh >/dev/null

if curl -fsS "http://localhost:${PORT}/actuator/health" >/dev/null 2>&1; then
  echo "A healthy Book Worm instance is already running on port ${PORT}."
  exit 0
fi

echo "Building the jar"
mvn -q -DskipTests package
echo "Starting Book Worm on port ${PORT}"
if [ "${FOREGROUND:-0}" = "1" ]; then
  # The harness or terminal keeps this shell alive; exec makes the Java process
  # the owner of the recorded pid, so stop.sh still stops only this instance.
  echo "$$" > "${APP_PID_FILE}"
  exec java -jar target/bookworm-1.0.0.jar --server.port="${PORT}"
fi
nohup java -jar target/bookworm-1.0.0.jar --server.port="${PORT}" > "${APP_LOG}" 2>&1 &
PID=$!
echo "$PID" > "${APP_PID_FILE}"
for _ in $(seq 1 60); do
  if curl -fsS "http://localhost:${PORT}/actuator/health" >/dev/null 2>&1; then
    echo "Book Worm is ready (pid ${PID})."
    [ -f local_docs/run/demo-password.txt ] && echo "Demo reader password: local_docs/run/demo-password.txt"
    exit 0
  fi
  if ! kill -0 "$PID" 2>/dev/null; then
    echo "The process exited during startup. Last log lines:"
    tail -30 "${APP_LOG}"
    exit 1
  fi
  sleep 1
done
echo "Startup timed out. Last log lines:"
tail -30 "${APP_LOG}"
exit 1
