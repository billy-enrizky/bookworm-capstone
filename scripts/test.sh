#!/usr/bin/env bash
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT"
source scripts/env.sh
./scripts/db-up.sh >/dev/null
mvn -q test
echo "PASS: all JUnit, concurrency and jqwik tests"
