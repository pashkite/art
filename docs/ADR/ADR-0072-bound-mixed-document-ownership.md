# ADR-0072 — Private bound mixed pair manifest and owner

New experimental .mixlab directory must be nonexistent; reserve it
exclusively. Create bound ATP2 raster, AVH2 vector, and immutable-source
layout. Publish a fixed 64-byte AMB1 binding manifest last (document,
raster and vector UUIDs; dimensions; CRC32). No arbitrary store paths.
An interrupted creation leaves an incomplete directory, not an
invitation to recreate or delete. Existing files never auto-bind.

Open checks manifest and fixed names, takes the existing exclusive
layout owner lock, rereads the manifest and validates layout identity
and dimensions. Read-only preflight *both* store identities before
opening either writable store. Thus a foreign vector file cannot cause
raster torn-tail recovery. Reverify identities on actual store handles
and validate managed raster references. The owner exposes a private
mixed viewport, topology-preserving metadata changes and individual
store edits restricted to layout source IDs. Only the verified ID pair
is allowed in the bound compositor. Thread ownership and reverse-order
close; no automatic deletion/reset or normal Studio cap change.

UUID/checksum checks detect accidental wrong-pair selection and
corruption, not malicious tampering. No global atomic edit/undo or
paired checkpoint, migration or production UI is claimed. A copied
older store with the same logical UUID is not an atomic snapshot; that
requires a separate durable cross-store edit protocol.

## Verification
Native API35 graphics+SQLite JVM 53/53 regressions PASS. New exclusive
directory, duplicate create and simultaneous owner rejection, exact
mixed pixel rendering after metadata edit/reopen, foreign valid vector
with identical dimensions rejected before raster torn-tail recovery
(byte-identical wrong files), corrupt binding rejected, correct pair
restored and expected raster torn suffix recovered, unlisted source
rejected, incomplete directory never reset. Added actual Android
private pair preflight/reopen pixel parity test; CI pending.
