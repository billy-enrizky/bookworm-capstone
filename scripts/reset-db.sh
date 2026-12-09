#!/usr/bin/env bash
# Destructive: recreate only the two Book Worm databases. Never touches other databases.
set -euo pipefail
source "$(dirname "$0")/env.sh"
dropdb --if-exists bookworm
dropdb --if-exists bookworm_test
createdb bookworm
createdb bookworm_test
echo "Recreated bookworm and bookworm_test. Start the app to run Flyway again."
