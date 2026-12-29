# ADR-0094 — Dispose Compose effects before resetting the test Main dispatcher

Main Android CI run 52418477429, job 162148056141, reported two
StudioPhase3Test failures. The uploaded XML identifies
"Dispatchers.Main is used concurrently with setting it": the first
test resets Main in @After while the Compose test rule is still active,
and a late placeLessonGuide/notifyCanvasEdited autosave accesses Main
during the next test. The code under test is not changed.

Place Main cleanup outside the Compose rule. Keep the existing Main
installation in @Before; after Compose disposes its content and effects,
cancel all ViewModel scopes created by this test, drain the shared test
scheduler, and join their jobs with a bounded timeout before resetMain.
The existing behavior assertions remain unchanged. Failure to complete
cleanup is a test failure, not an ignored error.

Actual run XML inspected; the prior exact PR checks passed but main
failed. Retry and Android CI of this test-harness repair pending.
