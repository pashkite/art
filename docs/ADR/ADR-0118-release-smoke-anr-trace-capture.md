# ADR-0118 — Preserve app-only ANR thread traces on failed release smoke

The API 36 tablet smoke observed two app input-dispatch ANRs: main after
#107 (seed 9090, MOVE), then #111 (seed 4242, DPAD_LEFT). The former
did not reproduce on its rerun. The latter's log has skipped frames and
a long NativeAlloc GC, but lacks the main-thread trace. Neither root
cause is established, and #111 must remain unmerged while investigating.

Keep the exact app implementation, seeds, 4,000 events per seed,
throttle and failure detection unchanged. After an app ANR has already
set FAIL, capture the OS trace paths from logcat, attempting normal
ADB first and adb root only if the disposable CI emulator explicitly
reports qemu and debuggable. This does not run on a user's device.
Extract only complete blocks whose Cmd line is exactly the app package;
discard raw multi-process trace files; retain app stack, optional R8
retraced copy and bounded package-specific status. If the trace is
unavailable, report that explicitly. No raw bugreport, credentials
or other process stacks are uploaded. Failure stays failure.

Validation: bash syntax, workflow YAML parse and a local fake-ADB
pass/fail fixture with complete, incomplete and unrelated process
blocks. Pass still succeeds, ANR exits 1, only the exact complete app
block is retained. Actual failure trace capture on Android is pending.
