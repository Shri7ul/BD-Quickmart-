#!/usr/bin/env bash
# check-code-guide.sh - validate the five CODE_GUIDE.md files.
#
# Checks:
#   1. every backticked repository path exists
#   2. every controller endpoint is documented in docs/CODE_GUIDE.md and backend/CODE_GUIDE.md
#   3. every ```mermaid block is structurally valid
#
# Usage: scripts/check-code-guide.sh
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/.." && pwd)"

if command -v python3 >/dev/null 2>&1; then
  PY=python3
elif command -v python >/dev/null 2>&1; then
  PY=python
else
  echo "ERROR: python3/python is required to run the CODE_GUIDE checker" >&2
  exit 1
fi

exec "$PY" "$SCRIPT_DIR/check_code_guide.py" "$REPO_ROOT"
