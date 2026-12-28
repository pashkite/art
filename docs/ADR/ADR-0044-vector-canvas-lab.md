# Debug-only vector lineart integration lab

The debug application exposes a second, independent 40,000 × 40,000 lab. It uses only
the fixed private vector-canvas-lab/lineart-v1.avdb (history enabled), with an
exclusive file lock. Existing Studio and raster-lab documents and release APKs
are not changed. Failed opening does not remove/replace the document.

A 512 × 512 viewport is displayed at an aspect-preserving scale. Actual touch
input records raw telemetry plus line geometry, with a hard 8192-point admission
limit, and commits a vector stroke transaction. A single dedicated worker owns
opening, writes, undo/redo, rendering and closing; no database locks on the UI.
The lab accepts one operation at a time; it does not expose the asynchronous
latest-request worker to the UI yet, nor does it promise uninterrupted drawing
during rendering. The live preview is a simple path, not the final brush engine.
The lab reports nontransparent pixel count and SHA-256 of full rendered pixels.

The fresh CI emulator script must verify real touch, exact pixel hashes for
pan-away/pan-back, undo, force-stop/reopen, redo, and a second force-stop/reopen.
No existing data is cleared by the test. This is a single-layer lineart
experiment, not feature-complete mixed raster/vector Studio, nor an S Pen
latency test. Normal canvas and layer caps stay unchanged.
