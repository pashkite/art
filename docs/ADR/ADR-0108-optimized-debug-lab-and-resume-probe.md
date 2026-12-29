# ADR-0108: Explicit optimized debug lab and resumable scale verification

Status: debug-only, opt-in, separate private files. Normal Studio and
release manifest unchanged. The existing debug lab's default
bound-canvas.mixlab remains AMB2/3-style as before. Explicit Intent
extra optimized=true uses a separate bound-optimized-canvas.mixlab,
new AMB5 ordered compact vector storage with two-worker cold tiles and
derived vector snapshot enabled. Expected mode is checked immediately
after readBinding, before writable access or layout opening. The
debug diagnostic adds actual count of restored canonical vector tiles.
CI keeps existing default touch/queued-stroke/pan/force-stop tests and
also runs fresh optimized mode, waits for a healthy owner close and
sidecar, then verifies actual cached reopen and pixel parity. No
release Activity or normal cap changes.

Native final API35 123 tests PASS, including native exact raster/vector
two-view compare, separate source mode refusal with unchanged source
bytes, persisted sidecar and restored tiles. Initial test caught missing
early mode requirement, corrected production guard without weakening
test. Device test and debug Activity direct source compile PASS;
Python CI script syntax pass. Actual Android UI smoke pending CI.

Large scale verification helper is separate test-only
DiskVectorCompactResumeProbe: caller must explicitly choose a canonical,
dedicated synthetic scale.avdb and ensure no live writer. Reads exact
AVL2 identity, count/sequence/id/layer contiguous prefix and quick_check,
regenerates deterministic prefix RNG and compares decoded record anchors
before appending. Explicit checkpoint counts are not full-count proof.
20K target interrupted at 10K synthetic checkpoint, resumed from
10,000 to 20,000; exact SQL count/quick_check and 4/4 paired cold frame
pixel parity. No automatic opening/deleting unrelated files.
