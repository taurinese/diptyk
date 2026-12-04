#!/usr/bin/env bash
# Pre-commit / pre-push safety & OSS hygiene check for oss-project-blueprint
set -euo pipefail
ROOT="${1:-.}"
cd "$ROOT"

echo "=== 1. Large files (>1 MB, excluding .git) ==="
large=$(find . -path './.git' -prune -o -type f -size +1M -print 2>/dev/null || true)
if [ -n "$large" ]; then
  echo "WARN: Large files found (decide: docs/media/, Git LFS, or .gitignore):"
  echo "$large" | while read -r f; do ls -lh "$f" | awk '{print "  " $5 "  " $9}'; done
else
  echo "OK: No files >1 MB."
fi

echo "=== 2. Potential secrets / private IPs scan ==="
if command -v gitleaks >/dev/null 2>&1; then
  gitleaks detect --no-git --source . --redact || { echo "BLOCK: gitleaks found secrets!"; exit 1; }
else
  hits=$(grep -rnI --exclude-dir=.git --exclude-dir=.agents -E \
    '(AKIA[0-9A-Z]{16}|ghp_[A-Za-z0-9]{36}|sk-[A-Za-z0-9]{20,}|BEGIN (RSA|OPENSSH|EC) PRIVATE KEY|192\.168\.[0-9]+\.[0-9]+|10\.[0-9]+\.[0-9]+\.[0-9]+)' . 2>/dev/null || true)
  if [ -n "$hits" ]; then
    echo "WARN/BLOCK: Potential secrets or private LAN IPs detected:"
    echo "$hits" | head -25
  else
    echo "OK: No obvious secrets or private LAN IPs found."
  fi
fi

echo "=== 3. Third-party license headers check ==="
lic_hits=$(grep -rnI --exclude-dir=.git --exclude-dir=.agents -E '(GNU General Public License|GPL-3|AGPL|Apache License|Copyright \(c\))' . 2>/dev/null | head -15 || true)
if [ -n "$lic_hits" ]; then
  echo "INFO: Third-party license/copyright headers found (inventory in THIRD_PARTY_NOTICES.md before choosing LICENSE):"
  echo "$lic_hits"
else
  echo "OK: No embedded third-party license headers detected."
fi
