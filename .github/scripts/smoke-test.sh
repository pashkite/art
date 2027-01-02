#!/usr/bin/env bash
# Release smoke test (docs/RELEASE.md): install, launch, monkey across the app, fail on crash or ANR.
set -uo pipefail
APK="$1"
MAPPING="${2:-}"
PKG=com.pashkite.artium

# Release builds are obfuscated by R8: print crash traces with the original names.
retrace_section() {
  local tool
  tool="$(ls "$ANDROID_HOME"/cmdline-tools/*/bin/retrace 2>/dev/null | sort -V | tail -1)"
  if [ -n "$MAPPING" ] && [ -f "$MAPPING" ] && [ -n "$tool" ]; then
    "$tool" "$MAPPING" || cat
  else
    cat
  fi
}

adb wait-for-device
adb install -r "$APK" || exit 1
adb logcat -c

# Cold launch: the main activity must come up and stay up.
adb shell am start -W -n "$PKG/.MainActivity" || exit 1
sleep 8
if ! adb shell pidof "$PKG" >/dev/null; then
  echo "::error::Artium exited right after launch"
  adb logcat -d > smoke-logcat.txt
  exit 1
fi

# Fixed-seed random touches, swipes and navigation across the app (no system keys that leave it).
# Several seeds reach different screens; the run stops at the first crash or ANR.
SEEDS="${SMOKE_SEEDS:-4242 1717 9090}"
EVENTS="${SMOKE_EVENTS:-4000}"
: > smoke-monkey.txt
MONKEY=0
for seed in $SEEDS; do
  echo "== monkey seed $seed, $EVENTS events" | tee -a smoke-monkey.txt
  # --ignore-timeouts: an ANR in another process (e.g. Google Play services starved by the emulator)
  # must not stop the run; Artium's own ANRs are caught below from monkey's output and logcat.
  adb shell monkey -p "$PKG" -s "$seed" --throttle 60 --ignore-timeouts \
    --pct-syskeys 0 --pct-appswitch 2 --pct-anyevent 0 \
    -v -v "$EVENTS" >> smoke-monkey.txt 2>&1
  MONKEY=$?
  if grep -qE "// CRASH: $PKG|NOT RESPONDING: $PKG" smoke-monkey.txt; then break; fi
done
adb logcat -d > smoke-logcat.txt
grep -E "== monkey seed|Events injected|Monkey finished|Dropped|NOT RESPONDING" smoke-monkey.txt || true
# Every seed must run to the end: a short run means monkey stopped early for a reason not caught above.
RUNS=$(grep -c "Events injected: $EVENTS" smoke-monkey.txt || true)

FAIL=0
if grep -qE "// CRASH: $PKG|NOT RESPONDING: $PKG" smoke-monkey.txt; then
  echo "::error::Monkey run reported a crash or ANR in Artium (exit $MONKEY)"
  grep -A 30 -E "// CRASH: $PKG|NOT RESPONDING: $PKG" smoke-monkey.txt | head -80 | sed 's#^// ##' | retrace_section
  FAIL=1
fi
if [ "$FAIL" -eq 0 ] && [ "$RUNS" -ne "$(echo $SEEDS | wc -w)" ]; then
  echo "::error::Only $RUNS of $(echo $SEEDS | wc -w) monkey runs reached $EVENTS events (exit $MONKEY)"
  tail -40 smoke-monkey.txt
  FAIL=1
fi
# Only Artium's own crashes count: a FATAL EXCEPTION is followed by the line naming its process.
if grep -A 2 "FATAL EXCEPTION" smoke-logcat.txt | grep -q "Process: $PKG" || grep -q "ANR in $PKG" smoke-logcat.txt; then
  echo "::error::Logcat shows a crash or ANR in Artium"
  grep -A 40 -E "FATAL EXCEPTION|ANR in $PKG" smoke-logcat.txt | head -120 | sed -E 's#^.*AndroidRuntime: ##' | retrace_section
  FAIL=1
fi
# Diagnostic capture is deliberately after the pass/fail decision. It cannot
# turn a failed run into a pass or alter the monkey seeds, event count or timing.
if [ "$FAIL" -ne 0 ] && { grep -qF "NOT RESPONDING: $PKG" smoke-monkey.txt || grep -qF "ANR in $PKG" smoke-logcat.txt; }; then
  bash .github/scripts/capture-smoke-anr.sh "$MAPPING" || true
fi
[ "$FAIL" -eq 0 ] && echo "Smoke test passed: launch + monkey seeds ($SEEDS) x $EVENTS events without crash or ANR."
exit "$FAIL"
