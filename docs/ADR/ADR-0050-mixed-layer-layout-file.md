# Independently durable mixed layer layout metadata

The mixed viewport currently consumes an immutable caller-supplied layer list.
Persist that list separately inside a private existing .mixlab directory as
layout.aml (AML1, explicit format version, bounded length, CRC32 and strict
UTF-8/JSON). Metadata contains stable document UUID/dimensions/revision,
unique stable layer IDs and names, typed raster or vector source ID, optional
separate raster mask ID, order, visibility, opacity, blend and clipping.
No external file paths, no existing .artium migration, no executable content.
Limits: 4096 entries, 2MiB encoded payload, bounded identifier/name lengths,
unique source IDs, distinct mask IDs not shared with visible raster IDs,
exactly one source per entry. Read validates header/version/length/CRC and
semantic fields; corrupt layout is not silently recreated.

A single background owner holds an exclusive sibling file lock. Creation reserves the name exclusively with createNewFile under the lock,
then publishes a synced sibling via atomic same-directory move over only
the empty reservation. Replacement uses the same atomic move without
unlinking/copying over a previous valid layout. Android API36 instrumentation
proved hard-link publication is denied by SELinux in app-private cache
(52340621175); this is why exclusive reservation + move is used. A crash
before create publication leaves an empty invalid reservation, refused on
open or recreate, not silently reset. Unsupported atomic publication fails rather than falling back.
A stale expected revision fails. Only changes to order, name, visibility,
opacity, blend and clipping with identical entry/source/mask membership
can be replaced; add/delete/rebinding is rejected until there is an actual
mixed-document transaction/recovery design. In-memory revision advances
only after publish succeeds. Returned layout snapshots detach the layer
list. The existing mixed viewport accepts a layout and checks its dimensions
and referenced raster IDs, but the caller must explicitly supply the correct
two stores; matching sizes do not authenticate their identity.

This is NOT a complete mixed-document format, a cross-file atomic edit
or combined Undo/Redo protocol. A metadata file cannot establish the identity
or atomic durability of a raster journal and a SQLite vector store. No
guarantee of power-loss directory entry persistence is made; this code
syncs the sibling before atomic publication, not a three-file transaction.
No ordinary Studio entry point or public capacity change.

Actual local native API35 Kotlin 2.1.21/Robolectric graphics+SQLite,
JVM -Xmx512m: 31 tests PASS. New revision/reorder/name/opacity/blend/visibility
roundtrip; stale revision, duplicate create/open lock, removal/rebinding
rejection with exact original bytes; corrupted/truncated/trailing/wrong magic
layout remains unmodified; duplicate/invalid entries rejected. Two actual
40K private stores and the metadata file close/reopen with exact mixed pixels
after committed metadata order/opacity edit; size mismatch refused. First actual Android instrumentation failed at hard-link publication;
exclusive reservation replacement is now used, with zero-byte reservation
rejection added to the local test. Android revalidation pending.
