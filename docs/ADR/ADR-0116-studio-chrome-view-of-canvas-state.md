# ADR-0116 — The studio's bars and palettes read a chrome view of the canvas state

`StudioScreen` and `DrawingWorkspaceContent` collected the whole
`CanvasState` at the top and passed it to the top bar, the more sheet, the
tool and sub tool panels, the brush and colour palettes, the layer lists and
the bottom panels. Every stroke commit publishes a new `CanvasState` (the
active layer gets a new bitmap; `revision`, `commandCount`, undo/redo depth
change), so every stroke recomposed the whole studio, including the
`StudioCanvasView` call, whose `CanvasEditing` argument is rebuilt on each
recomposition and so never skips.

Decision:

1. `CanvasState.chromeView()` is the state without what a stroke changes on
   every commit (layer list, undo/redo depth, command count, revision,
   recovery checkpoints). `DrawingEngineController.rememberChromeState()`
   exposes it through `derivedStateOf(structuralEqualityPolicy())`: a stroke
   that leaves the chrome view equal neither invalidates its readers nor
   replaces the instance, so composables given it skip. The top bar, more
   sheet, sub tool panel, brush picker, colour panels, size/opacity sliders,
   thumb dock and quick menu read the chrome view. They still follow undo
   availability, the unsaved dot, brush, colour, size, guides and the active
   layer.
2. The panels that do show layers read the controller themselves: the
   floating layer list (`FloatingLayerPanel`), the docked layer list
   (`LayerSection`), the pro panel's thumbnails and opacity/blend row
   (`ProLayerControls`). The file panel reads the layer count and the layers'
   outline (`layerOutline()`: id, type, props, private, has mask), so the PSD
   notes are rebuilt when layers change, not on each stroke. The timelapse
   sheet reads the command count itself (`StudioTimelapseSheet`).
3. Layer lists iterate `asReversed()` (a view) instead of `reversed()` (a
   copy per recomposition).
4. Every `collectAsState()` in `feature/studio` (14 sites) is now
   `collectAsStateWithLifecycle()`, so the studio stops collecting while it
   is in the background. `StateFlow` collection resumes with the latest value.

Rule for later changes: a composable given the chrome view must not read
`layers`, `commandCount`, `revision`, `undoDepth`, `redoDepth` or
`checkpoints` (they are empty or zero there); it reads them from the
controller in its own small composable.

Alternatives: a Compose stability configuration marking `CanvasState`
stable would compare whole states (including layer lists and vector strokes)
with `equals` on every recomposition and still recompose on each stroke,
because the layer bitmaps change. Separate data classes per panel would
change the signatures that the studio tests call with a `CanvasState`.

Verification: `CanvasChromeStateTest` (Robolectric, native graphics): the
chrome view is equal before and after a stroke commit while the full state
is not; it follows brush size, colour, undo/redo and the active layer; the
layer outline ignores strokes and follows an added layer; and in a
composition five stroke commits recompose a full-state reader five times and
a chrome reader zero times, while a brush size change recomposes it once.
Existing studio tests still pass the full state to the panels they render.
Frame times on a device were not measured.
