# ADR-0042: Latest-only asynchronous vector viewport

Cold native tile generation remains slower than the 10 ms target. Do not
execute it on the UI thread or enqueue every pan event. An experimental
worker holds at most one executing request, one replaceable pending request,
and one unconsumed result. Generation IDs make stale results unobservable;
unclaimed successes are disposed, and polling a current success transfers
ownership. Cancellation is cooperative at tile, query-page and record
boundaries; a native draw already in progress is not forcibly interrupted.
Only fully rendered canonical tiles enter the cache.

The UI owner must submit/cancel after each edit, and recycle any previously
consumed bitmap it no longer displays. Closing the worker does not wait;
a background lifecycle owner awaits termination before closing the private
store. Store writes remain serialized with rendering and must stay off UI.
No periodic background polling or speculative prefetch is added; the
consumer polls only while a request is active. No normal Studio integration,
format changes, or physical-latency claims.

Local JVM tests: 10,000 requests while the first render is deliberately
blocked execute only first and last; stale successes disposed exactly once;
failure recovery, close/cancel, and unconsumed result replacement. Four
tests passed. The new native test compares the async result and the cache
after mid-tile cancellation against an uncached canonical reference.

Independent API35 native Robolectric compile/test: all four viewport tests
(including the mid-tile cancellation/async reference comparison) and four
worker JVM tests passed (8 tests, 6.152 s). The four worker tests also passed
40 consecutive standalone repetitions (160 test executions).
