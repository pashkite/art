#!/usr/bin/env bash
# Called only after a release smoke failure involving this app's ANR.
# Best effort diagnostics on the disposable CI emulator; never modify app data.
set -uo pipefail
PKG=com.pashkite.artium
MAPPING="${1:-}"
OUT=smoke-anr-app.txt
STATUS=smoke-anr-status.txt
: > "$OUT"
: > "$STATUS"
scratch=$(mktemp -d)
trap 'rm -rf -- "$scratch"' EXIT

# Retain only Artium's last-ANR reason if available, not the system state dump.
timeout 15s adb shell dumpsys activity lastanr > "$scratch/lastanr" 2>/dev/null || true
grep -F "$PKG" "$scratch/lastanr" | head -30 >> "$STATUS" || true

# The OS records the exact trace path in logcat. Try normal adb access first.
# Only on the debuggable, ephemeral test emulator may adb root be used.
paths=$(grep -oE '/data/anr/anr_[0-9-]+' smoke-logcat.txt | sort -u | tail -8 || true)
copy_traces() {
  local path
  for path in $paths; do
    timeout 15s adb shell cat "$path" > "$scratch/${path##*/}" 2>/dev/null || true
  done
}
copy_traces
if ! grep -qlF "Cmd line: $PKG" "$scratch"/anr_* 2>/dev/null; then
  if [ "$(timeout 5s adb shell getprop ro.kernel.qemu 2>/dev/null | tr -d '\r')" = 1 ] &&
     [ "$(timeout 5s adb shell getprop ro.debuggable 2>/dev/null | tr -d '\r')" = 1 ]; then
    timeout 15s adb root >> "$STATUS" 2>&1 || true
    timeout 25s adb wait-for-device >> "$STATUS" 2>&1 || true
    if [ -z "$paths" ]; then
      paths=$(timeout 10s adb shell ls -1t /data/anr 2>/dev/null | tr -d '\r' | grep -E '^anr_[0-9-]+$' | head -8 | sed 's#^#/data/anr/#' || true)
    fi
    copy_traces
  else
    echo "Trace access unavailable; no root attempt outside a debuggable emulator." >> "$STATUS"
  fi
fi

# Android ANR files can contain stacks of other processes. Never upload the
# unfiltered source. Only emit complete, exact package-name process blocks.
python3 - "$scratch" "$PKG" > "$OUT" <<'PY'
import pathlib, re, sys
directory, package = pathlib.Path(sys.argv[1]), sys.argv[2]
start = re.compile(r'^----- pid (\d+) at .* -----\s*$', re.M)
for path in sorted(directory.glob('anr_*')):
    data = path.read_text(errors='replace')
    matches = list(start.finditer(data))
    for i, match in enumerate(matches):
        block = data[match.start():matches[i+1].start() if i+1 < len(matches) else len(data)]
        end = re.search(r'^----- end ' + re.escape(match.group(1)) + r' -----\s*$', block, re.M)
        if end is None:
            continue
        block = block[:end.end()]
        if re.search(r'^Cmd line:\s*' + re.escape(package) + r'\s*$', block, re.M):
            print(f'=== {path.name} ===')
            print(block)
PY
if [ -s "$OUT" ]; then
  echo "Captured Artium process thread trace(s)." >> "$STATUS"
  # Preserve the original stack even if retracing cannot resolve a native frame.
  tool="$(ls "$ANDROID_HOME"/cmdline-tools/*/bin/retrace 2>/dev/null | sort -V | tail -1)"
  if [ -n "$MAPPING" ] && [ -f "$MAPPING" ] && [ -n "$tool" ]; then
    timeout 30s "$tool" "$MAPPING" < "$OUT" > smoke-anr-retraced.txt 2>> "$STATUS" || true
  fi
else
  echo "No complete Artium thread block obtained; cause remains unconfirmed." >> "$STATUS"
fi
cat "$STATUS"
