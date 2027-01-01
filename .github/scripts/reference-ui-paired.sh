#!/usr/bin/env bash
# Only for the disposable GitHub Actions emulator. Never run on a user device.
set -euo pipefail
if [[ "${GITHUB_ACTIONS:-}" != true || "$(adb shell getprop ro.kernel.qemu | tr -d '\r')" != 1 ]]; then
  echo "Disposable CI emulator required" >&2
  exit 1
fi
package=com.pashkite.artium
base="${1:?baseline APK directory}"
candidate="${2:?candidate APK directory}"
for dir in "$base" "$candidate"; do
  test -s "$dir/smoke.apk"
  test -s "$dir/mapping.txt"
done
mkdir -p paired-reference
sha256sum "$base/smoke.apk" "$candidate/smoke.apk" | tee paired-reference/apk-sha256.txt
# Counterbalance order under the same runner and emulator. Reset app data only
# by uninstalling this isolated test package; no other package is changed.
for arm in A1 B1 B2 A2; do
  case "$arm" in
    A*) dir="$base" ;;
    B*) dir="$candidate" ;;
    *) exit 2 ;;
  esac
  mkdir -p "paired-reference/$arm"
  if adb shell pm path "$package" | grep -q '^package:'; then
    adb uninstall "$package"
  fi
  # Reject any surviving install; each arm starts from a clean package.
  if adb shell pm path "$package" | grep -q '^package:'; then
    echo "Test package was not removed" >&2
    exit 1
  fi
  rm -f reference-ui-result.txt reference-ui-frames-*.txt smoke-logcat.txt smoke-anr-app.txt smoke-anr-retraced.txt smoke-anr-status.txt
  echo "=== paired arm $arm ==="
  rc=0
  bash .github/scripts/reference-ui-smoke.sh "$dir/smoke.apk" "$dir/mapping.txt" || rc=$?
  for file in reference-ui-result.txt reference-ui-frames-*.txt smoke-logcat.txt smoke-anr-app.txt smoke-anr-retraced.txt smoke-anr-status.txt; do
    if [[ -f "$file" ]]; then mv "$file" "paired-reference/$arm/"; fi
  done
  if [[ "$rc" != 0 ]]; then echo "Arm $arm failed: $rc" >&2; exit "$rc"; fi
done
python3 .github/scripts/reference-ui-paired-summary.py paired-reference | tee paired-reference/summary.txt
