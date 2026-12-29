# ADR-0099 — Checkpoint fallback without app-private hard links

Android app-private SELinux previously rejected link(2) for the derived
recovery index. An unbound raster checkpoint also used a hard link.
Continue preferring the strong no-replace hard-link publication, but on
unsupported/denied filesystems fall back to FileChannel CREATE_NEW,
which never overwrites an existing destination (including a symlink).
Copy the complete staged checkpoint except its magic using bounded
64KiB workspace, sync the full payload, then write the valid magic last
and sync again. A failure may leave an invalid reserved path; it is not
removed or silently reopened as a blank document. Source stays intact.
The destination path can be visible before its magic becomes valid;
no partial payload may be accepted as a valid checkpoint. This is not
a claim of power-loss directory-entry durability or protection against
hostile direct writers of the newly created file.

Unbound journal creation now distinguishes an exclusively created path
from an existing empty path. Never auto-initialize an existing empty
file or an incomplete header. LargeCanvasSession.create requests
exclusive create and never deletes a foreign empty reservation. Bound
store behavior, checkpoint bytes, journal format and ordinary Studio are
unchanged. Existing invalid reservations must use a new path; no automatic
deletion.

Actual Kotlin2.1.21/JDK21 JVM 35 journal/managed-layer/history tests PASS,
including hardlink vs forced exclusive identical bytes, foreign collision,
empty/invalid-magic refusal preserving exact bytes, source unchanged,
reopened exact pixels. Native API35 29 tests PASS including LargeCanvasSession
exclusive create/refusal/managed checkpoint and existing brush/journal tests.
Android app-private default fallback test added, CI pending; do not claim
verified Android fallback until device run.
