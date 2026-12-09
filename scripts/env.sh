#!/usr/bin/env bash
# Shared environment for local runs. Source this file; do not execute it.
export JAVA_HOME="${JAVA_HOME:-/opt/homebrew/opt/openjdk@21}"
export PATH="$JAVA_HOME/bin:/opt/homebrew/opt/postgresql@16/bin:$PATH"
export DB_USER="${DB_USER:-$(whoami)}"
export DB_PASSWORD="${DB_PASSWORD:-}"
export DB_URL="${DB_URL:-jdbc:postgresql://localhost:5432/bookworm}"
export TEST_DB_URL="${TEST_DB_URL:-jdbc:postgresql://localhost:5432/bookworm_test}"
export PORT="${PORT:-8090}"
export APP_LOG="${APP_LOG:-local_docs/run/app.log}"
export APP_PID_FILE="${APP_PID_FILE:-local_docs/run/app.pid}"
