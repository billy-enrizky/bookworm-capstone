#!/usr/bin/env bash
set -euo pipefail
source "$(dirname "$0")/env.sh"
if ! pg_isready -q; then
  brew services start postgresql@16 >/dev/null
  for _ in $(seq 1 30); do pg_isready -q && break; sleep 1; done
fi
pg_isready -q
createdb bookworm 2>/dev/null || true
createdb bookworm_test 2>/dev/null || true
echo "PostgreSQL is ready; bookworm and bookworm_test exist."
