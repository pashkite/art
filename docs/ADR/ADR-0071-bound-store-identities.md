# ADR-0071 — Explicit private bound store identity primitives

Mixed layout metadata by itself cannot distinguish independent stores
with the same dimensions/layer IDs. Add opt-in identities on NEW
experimental stores only. ATP2 raster header includes dimensions,
UUID and CRC32. Bound raster creation requires exclusive new file
reservation; bound open requires an existing complete header and
matching UUID/dimensions before recover can truncate a torn suffix.
Wrong mode, incomplete header, mismatched identity or corrupt CRC fail
closed. Old ATP1/ATJ1 headers and normal document formats unchanged.
Bound checkpoints rejected until a paired checkpoint/recovery protocol.

Bound vector history store uses distinct AVH2 SQLite application ID
and exactly one UUID row created transactionally at initial creation.
No migration/auto-binding. Read-only preflight verifies version, mode
and expected identity before opening read-write, then checks again
before configure. All private vector opens now preflight mode read-only:
initial regression found SQLite read-write open could switch WAL header
bytes even when it subsequently rejected wrong mode. Fix prevents this.
These UUIDs detect accidental store substitution; not a cryptographic
authentication mechanism or a guarantee of two-store transactional
consistency. Mixed renderer rejects bound files until explicit verified
pair ownership is implemented. Existing independent private stores
remain supported.

## Verification
Initial native test 52 tests, one failure: legacy wrong-mode read-write
open changed SQLite header byte 18 (WAL mode). After read-only preflight
for all private modes, native API35 graphics+SQLite JVM 52/52 PASS.
Tests: explicit bound UUID inspection; wrong ID/mode fails; original
raster and vector main file bytes identical after rejection; missing
bound raster not created, zero length and corrupt CRC untouched,
exclusive create refuses overwrite, bound checkpoint refused, exact
raster/vector pixels after reopen, existing legacy tests remain.
Actual Android bound identity test added; CI pending.
No normal Studio cap, existing user file or public release change.

## Review follow-up: preserve damaged vector databases
Android's default SQLite corruption handler can delete databases even during
read-only inspection. All private vector opens now pass a non-deleting
DatabaseErrorHandler; SQLite errors still propagate normally. Native and
Android tests corrupt the first page B-tree type in a copied bound database,
assert that both inspection and open reject it, and compare original bytes
after each rejection. Follow-up CI pending; no automatic repair or deletion.
