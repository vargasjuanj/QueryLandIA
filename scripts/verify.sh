#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

echo "=== [1/4] Backend Spotless Check ==="
(cd "$ROOT_DIR/backend" && ./mvnw spotless:check)

echo "=== [2/4] Backend Unit + Slice + ArchUnit Tests ==="
(cd "$ROOT_DIR/backend" && ./mvnw test)

echo "=== [3/4] Frontend Vitest Unit Tests ==="
(cd "$ROOT_DIR/frontend" && npm test)

echo "=== [4/4] Frontend Production Build ==="
(cd "$ROOT_DIR/frontend" && npm run build)

echo "ALL VERIFY CHECKS PASSED (0 FAILURES)"
