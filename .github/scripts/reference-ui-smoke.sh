#!/usr/bin/env bash
# Separate fresh-emulator diagnostic; original release monkey is unchanged.
set -uo pipefail
rc=0
python3 .github/scripts/reference-ui-smoke.py "$1" > reference-ui-result.txt 2>&1 || rc=$?
cat reference-ui-result.txt
if ! timeout 30s adb logcat -d > smoke-logcat.txt; then rc=1; fi
if grep -q 'ANR in com.pashkite.artium' smoke-logcat.txt; then
  bash .github/scripts/capture-smoke-anr.sh "${2:-}" || true
  rc=1
fi
if grep -A 2 'FATAL EXCEPTION' smoke-logcat.txt | grep -q 'Process: com.pashkite.artium'; then rc=1; fi
exit "$rc"
