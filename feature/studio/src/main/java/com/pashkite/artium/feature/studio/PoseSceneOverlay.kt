package com.pashkite.artium.feature.studio

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.pashkite.artium.core.drawing.input.ViewportTransform
import com.pashkite.artium.feature.practice.BodyPreset
import com.pashkite.artium.feature.practice.ExpressionPreset
import com.pashkite.artium.feature.practice.FaceExpression
import com.pashkite.artium.feature.practice.FigureBase
import com.pashkite.artium.feature.practice.HairStyle
import com.pashkite.artium.feature.practice.HandPose
import com.pashkite.artium.feature.practice.Mannequin3DEngine
import com.pashkite.artium.feature.practice.BottomWear
import com.pashkite.artium.feature.practice.ClothColor
import com.pashkite.artium.feature.practice.LegWear
import com.pashkite.artium.feature.practice.OuterWear
import com.pashkite.artium.feature.practice.Outfit
import com.pashkite.artium.feature.practice.OutfitPreset
import com.pashkite.artium.feature.practice.ShoeWear
import com.pashkite.artium.feature.practice.TopWear
import com.pashkite.artium.feature.practice.PoseScene
import com.pashkite.artium.feature.practice.PoseSceneEngine
import com.pashkite.artium.feature.practice.PoseSceneRenderer
import com.pashkite.artium.feature.practice.PropKind
import com.pashkite.artium.feature.practice.RenderedScene
import com.pashkite.artium.feature.practice.SavedMannequinPose
import com.pashkite.artium.feature.practice.SceneAngle
import com.pashkite.artium.feature.practice.SceneModels
import com.pashkite.artium.feature.practice.ScenePoses
import com.pashkite.artium.feature.practice.SceneShot
import com.pashkite.artium.feature.practice.SceneStyle
import com.pashkite.artium.feature.practice.Vec3
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

private enum class SceneTab(val labelKo: String) {
    OBJECTS("인물·소품"), POSE("자세"), FACE("표정"), JOINT("관절·손"), BODY("몸·머리"), CLOTHES("옷"), CAMERA("구도"), LOOK("빛·표시")
}

private val HandleColor = Color(0xFF3D6FD8)
private val HandlePicked = Color(0xFFFF8A3D)

/**
 * Edits a 3D composition right over the artwork: drag a joint and the limb follows, drag anywhere else to
 * turn the camera, two fingers to move and zoom it, tap a person or object to select it.
 */
@Composable
internal fun PoseSceneOverlay(
    session: PoseSceneSession,
    viewState: CanvasViewState,
    wide: Boolean,
    onClose: () -> Unit,
    onApply: () -> Unit,
    onSavePose: (String) -> Unit,
    onLoadPose: (SavedMannequinPose) -> Unit,
    onImportModel: (android.net.Uri) -> Unit = {},
    onPlaceModel: (String) -> Unit = {},
    onForgetModel: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var picture by remember(session) { mutableStateOf<Pair<RenderedScene, Bitmap>?>(null) }
    LaunchedEffect(session) {
        val scale = PREVIEW_SIDE / max(session.docWidth, session.docHeight)
        val w = max(1, (session.docWidth * scale).roundToInt())
        val h = max(1, (session.docHeight * scale).roundToInt())
        // Always the newest scene; the ones passed over while a frame was being drawn are skipped.
        snapshotFlow { session.scene to session.modelsRead }.conflate().collect { (scene, _) ->
            picture = withContext(Dispatchers.Default) { PoseSceneRenderer.render(scene, w, h).let { it to it.toBitmap() } }
        }
    }
    var confirmClose by remember { mutableStateOf(false) }
    val close = { if (session.changed) confirmClose = true else onClose() }
    BackHandler(onBack = close)

    // The canvas moves into the part of the screen the controls leave free, and back afterwards.
    var panel by remember { mutableStateOf(IntSize.Zero) }
    var bar by remember { mutableStateOf(0) }
    DisposableEffect(session) {
        val before = viewState.viewport
        onDispose { viewState.viewport = before }
    }
    LaunchedEffect(session, panel, bar, viewState.viewWidth, viewState.viewHeight) {
        val freeW = viewState.viewWidth - if (wide) panel.width else 0
        val freeH = viewState.viewHeight - bar - if (wide) 0 else panel.height
        if (viewState.viewWidth > 0f && freeW > 80f && freeH > 80f) {
            viewState.viewport = ViewportTransform(mirrored = viewState.viewport.mirrored)
                .fitBounds(session.docWidth, session.docHeight, freeW, freeH, paddingPx = 16f).panBy(0f, bar.toFloat())
        }
    }

    Box(modifier.testTag("pose_scene_overlay")) {
        Canvas(
            Modifier.fillMaxSize().testTag("pose_scene_canvas").pointerInput(session) {
                val finger = 26.dp.toPx()
                val slop = 6.dp.toPx()
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val at = viewState.viewport.screenToDocument(down.position.x, down.position.y)
                    val grab = session.grab(at.x, at.y, finger / viewState.viewport.scale)
                    val gesture = Any()
                    var travelled = 0f
                    var fingers = 1
                    var last = at
                    down.consume()
                    do {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.filter { it.pressed }
                        if (pressed.size >= 2) {
                            fingers = 2
                            val from = viewState.viewport.screenToDocument(0f, 0f)
                            val pan = event.calculatePan()
                            val to = viewState.viewport.screenToDocument(pan.x, pan.y)
                            session.panZoom(to.x - from.x, to.y - from.y, event.calculateZoom(), gesture)
                        } else if (pressed.size == 1 && fingers == 1) {
                            travelled += pressed[0].positionChange().getDistance()
                            val p = viewState.viewport.screenToDocument(pressed[0].position.x, pressed[0].position.y)
                            if (travelled > slop) session.drag(grab, p.x, p.y, p.x - last.x, p.y - last.y, gesture)
                            last = p
                        }
                        event.changes.forEach { if (it.positionChanged()) it.consume() }
                    } while (event.changes.any { it.pressed })
                    if (fingers == 1 && travelled <= slop) {
                        if (grab is PoseSceneSession.Grab.Joint) {
                            session.jointId = grab.joint
                        } else {
                            picture?.first?.objectAt(at.x / session.docWidth, at.y / session.docHeight)?.let(session::select)
                        }
                    }
                }
            },
        ) {
            val vp = viewState.viewport
            picture?.second?.let { image ->
                withTransform({
                    translate(vp.offsetX, vp.offsetY)
                    rotate(vp.rotationDegrees, pivot = Offset.Zero)
                    scale(if (vp.mirrored) -vp.scale else vp.scale, vp.scale, pivot = Offset.Zero)
                }) {
                    // The artwork stays visible underneath, faded so the figures read clearly.
                    drawRect(Color.White.copy(alpha = 0.55f), size = androidx.compose.ui.geometry.Size(session.docWidth, session.docHeight))
                    drawImage(
                        image.asImageBitmap(),
                        IntOffset.Zero,
                        IntSize(image.width, image.height),
                        IntOffset.Zero,
                        IntSize(session.docWidth.roundToInt(), session.docHeight.roundToInt()),
                        filterQuality = FilterQuality.Medium,
                    )
                }
            }
            fun screen(p: Vec3) = vp.documentToScreen(p.x, p.y).let { Offset(it.x, it.y) }
            for ((joint, p) in session.jointHandles()) {
                val c = screen(p)
                val picked = joint == session.jointId
                drawCircle(Color.White, 8.dp.toPx(), c)
                drawCircle(if (picked) HandlePicked else HandleColor, 8.dp.toPx(), c, style = Stroke(3.dp.toPx()))
            }
            session.groundHandle()?.let { p ->
                val c = screen(p)
                val r = 13.dp.toPx()
                drawCircle(HandleColor, r, c)
                for (d in listOf(Offset(1f, 0f), Offset(-1f, 0f), Offset(0f, 1f), Offset(0f, -1f))) {
                    drawLine(Color.White, c, c + d * (r * 0.65f), 2.5.dp.toPx())
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(16.dp),
            tonalElevation = 6.dp,
            modifier = Modifier.align(if (wide) Alignment.TopStart else Alignment.TopCenter).onSizeChanged { bar = it.height }.padding(8.dp),
        ) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                TextButton(onClick = close) { Text("닫기") }
                TextButton(onClick = session::undo, enabled = session.canUndo) { Text("되돌리기") }
                Button(onClick = onApply, enabled = !session.applying, modifier = Modifier.testTag("pose_scene_apply")) {
                    Text(if (session.applying) "넣는 중…" else if (session.replacesLayer != null) "레이어 바꾸기" else "캔버스에 넣기")
                }
            }
        }
        PoseScenePanel(
            session, onSavePose, onLoadPose, ModelActions(onImportModel, onPlaceModel, onForgetModel), wide,
            (if (wide) Modifier.align(Alignment.CenterEnd) else Modifier.align(Alignment.BottomCenter)).onSizeChanged { panel = it }
                .then(if (wide) Modifier.padding(12.dp).width(340.dp) else Modifier.fillMaxWidth()),
        )
    }
    if (confirmClose) {
        AlertDialog(
            onDismissRequest = { confirmClose = false },
            title = { Text("구도 편집을 그만둘까요?") },
            text = { Text("캔버스에 넣지 않은 변경은 사라집니다.") },
            confirmButton = { TextButton(onClick = { confirmClose = false; onClose() }) { Text("그만두기") } },
            dismissButton = { TextButton(onClick = { confirmClose = false }) { Text("계속 편집") } },
        )
    }
}

private const val PREVIEW_SIDE = 900f

@Composable
private fun PoseScenePanel(
    session: PoseSceneSession,
    onSavePose: (String) -> Unit,
    onLoadPose: (SavedMannequinPose) -> Unit,
    models: ModelActions,
    wide: Boolean,
    modifier: Modifier,
) {
    var tab by remember { mutableStateOf<SceneTab?>(SceneTab.POSE) }
    // Picking a joint on the figure opens its sliders.
    LaunchedEffect(session.jointId) { if (session.jointId != null) tab = SceneTab.JOINT }
    Surface(tonalElevation = 6.dp, shape = if (wide) RoundedCornerShape(16.dp) else RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp), modifier = modifier.testTag("pose_scene_panel")) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
            Chips {
                SceneTab.entries.forEach { t ->
                    // Tapping the open tab folds the panel away, to see the whole canvas.
                    FilterChip(selected = tab == t, onClick = { tab = if (tab == t) null else t }, label = { Text(t.labelKo) })
                }
            }
            val open = tab ?: return@Column
            Column(
                Modifier.fillMaxWidth().heightIn(max = if (wide) 560.dp else 210.dp).verticalScroll(rememberScrollState()).padding(bottom = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                when (open) {
                    SceneTab.OBJECTS -> ObjectsTab(session, models)
                    SceneTab.POSE -> PoseTab(session, onSavePose, onLoadPose)
                    SceneTab.FACE -> FaceTab(session)
                    SceneTab.JOINT -> JointTab(session)
                    SceneTab.BODY -> BodyTab(session)
                    SceneTab.CLOTHES -> ClothesTab(session)
                    SceneTab.CAMERA -> CameraTab(session)
                    SceneTab.LOOK -> LookTab(session)
                }
            }
        }
    }
}

@Composable
private fun Chips(content: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
private fun Label(text: String) = Text(text, style = MaterialTheme.typography.labelLarge)

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun Amount(label: String, value: Float, range: ClosedFloatingPointRange<Float>, show: (Float) -> String = { "${(it * 100).roundToInt()}%" }, onChange: (Float) -> Unit) {
    Column {
        Text("$label ${show(value)}", style = MaterialTheme.typography.labelMedium.tnum())
        Slider(value = value.coerceIn(range), onValueChange = onChange, valueRange = range)
    }
}

private val degrees: (Float) -> String = { "${it.roundToInt()}°" }
private val metres: (Float) -> String = { "%.2f".format(it) }

@Composable
private fun NoFigure() = Hint("캔버스에서 인물을 눌러 고르거나 '인물·소품'에서 추가하세요.")

/** What can be done with 3D files. */
private class ModelActions(val import: (android.net.Uri) -> Unit, val place: (String) -> Unit, val forget: (String) -> Unit)

@Composable
private fun ObjectsTab(session: PoseSceneSession, models: ModelActions) {
    val scene = session.scene
    Chips {
        scene.figures.forEachIndexed { i, f -> FilterChip(session.selectedId == f.id, { session.select(f.id) }, { Text("인물 ${i + 1}") }) }
        scene.props.forEach { p -> FilterChip(session.selectedId == p.id, { session.select(p.id) }, { Text(SceneModels[p.model]?.name ?: p.kind.labelKo, maxLines = 1) }) }
    }
    Chips {
        OutlinedButton(onClick = session::addFigure, enabled = scene.figures.size < PoseScene.MAX_FIGURES) { Text("+ 인물") }
        PropKind.entries.filter { it != PropKind.MODEL }.forEach { k ->
            OutlinedButton(onClick = { session.addProp(k) }, enabled = scene.props.size < PoseScene.MAX_PROPS) { Text("+ ${k.labelKo}") }
        }
        if (session.selectedId != null) TextButton(onClick = session::removeSelected) { Text("삭제") }
    }
    Label("외부 3D 파일")
    val picker = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri -> uri?.let(models.import) }
    val room = scene.props.size < PoseScene.MAX_PROPS
    Chips {
        // Few file managers know the types of 3D files, so every file can be picked and is checked when read.
        OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = room && !session.importing) { Text(if (session.importing) "읽는 중…" else "3D 파일 불러오기") }
        session.models.forEach { m -> OutlinedButton(onClick = { models.place(m.id) }, enabled = room) { Text("+ ${m.name}", maxLines = 1) } }
    }
    session.importProblem?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error) }
    Hint("GLB, VRM, OBJ, STL을 읽습니다. 쓸 권리가 있는 파일만 불러오세요.")
    Label("두 사람 배치")
    Chips { PairLayout.entries.forEach { p -> OutlinedButton(onClick = { session.arrange(p) }) { Text(p.labelKo) } } }
    Hint("바닥의 파란 점을 끌면 고른 인물이나 소품이 움직입니다.")
    session.figure?.let { f ->
        Amount("방향", f.yawDeg, -180f..180f, degrees) { v -> session.editFigure("yaw") { it.copy(yawDeg = v) } }
        Amount("크기", f.scale, 0.5f..1.6f) { v -> session.editFigure("scale") { it.copy(scale = v) } }
        Amount("바닥에서 띄우기", f.lift, 0f..2f, metres) { v -> session.editFigure("lift") { it.copy(lift = v) } }
    }
    session.prop?.let { p ->
        Amount("방향", p.yawDeg, -180f..180f, degrees) { v -> session.editProp("yaw") { it.copy(yawDeg = v) } }
        if (p.kind == PropKind.MODEL) {
            val large = maxOf(p.width, p.height, p.depth)
            Amount("크기", large, 0.05f..8f, metres) { v -> session.editProp("size") { q -> (v / maxOf(q.width, q.height, q.depth)).let { k -> q.copy(width = q.width * k, height = q.height * k, depth = q.depth * k) } } }
            Amount("앞뒤 기울기", p.pitchDeg, -180f..180f, degrees) { v -> session.editProp("pitch") { it.copy(pitchDeg = v) } }
            Amount("좌우 기울기", p.rollDeg, -180f..180f, degrees) { v -> session.editProp("roll") { it.copy(rollDeg = v) } }
            Chips {
                // Files disagree about which way is up.
                OutlinedButton(onClick = { session.editProp(Any()) { it.copy(pitchDeg = if (it.pitchDeg >= 90f) it.pitchDeg - 270f else it.pitchDeg + 90f) } }) { Text("앞으로 90° 세우기") }
                if (session.models.any { it.id == p.model }) TextButton(onClick = { models.forget(p.model!!) }) { Text("내 목록에서 지우기") }
            }
        }
        Amount("너비", p.width, 0.05f..4f, metres) { v -> session.editProp("w") { it.copy(width = v) } }
        Amount("높이", p.height, 0.02f..3f, metres) { v -> session.editProp("h") { it.copy(height = v) } }
        Amount("깊이", p.depth, 0.05f..4f, metres) { v -> session.editProp("d") { it.copy(depth = v) } }
        Amount("바닥에서 띄우기", p.y, 0f..2.5f, metres) { v -> session.editProp("y") { it.copy(y = v) } }
    }
}

@Composable
private fun PoseTab(session: PoseSceneSession, onSavePose: (String) -> Unit, onLoadPose: (SavedMannequinPose) -> Unit) {
    if (session.figure == null) return NoFigure()
    Hint("손·발·팔꿈치·무릎·머리·가슴·골반의 점을 끌면 몸이 따라 움직입니다.")
    Label("자세")
    Chips { ScenePoses.entries.forEach { p -> OutlinedButton(onClick = { session.setPose(p.rotations) }) { Text(p.labelKo) } } }
    Label("기본 자세 (연습 화면과 같음)")
    Chips { Mannequin3DEngine.PRESETS.forEach { p -> OutlinedButton(onClick = { session.setPose(p.jointRotations) }) { Text(p.nameKo) } } }
    Chips { OutlinedButton(onClick = { session.editFigure(Any()) { PoseSceneEngine.mirrored(it) } }) { Text("좌우 뒤집기") } }
    Label("내 자세")
    if (session.savedPoses.isEmpty()) Hint("저장한 자세가 없습니다.")
    Chips { session.savedPoses.forEach { p -> OutlinedButton(onClick = { onLoadPose(p) }) { Text(p.name) } } }
    var name by remember { mutableStateOf("") }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(name, { name = it.take(40) }, label = { Text("지금 자세 이름") }, singleLine = true, modifier = Modifier.weight(1f))
        Button(onClick = { onSavePose(name); name = "" }) { Text("저장") }
    }
}

@Composable
private fun FaceTab(session: PoseSceneSession) {
    val e = (session.figure ?: return NoFigure()).face
    Chips { OutlinedButton(onClick = { session.setShot(SceneShot.FACE) }) { Text("얼굴 크게 보기") } }
    Label("표정")
    Chips { ExpressionPreset.entries.forEach { p -> FilterChip(e == p.face, { session.setFace(Any(), p.face) }, { Text(p.labelKo) }) } }
    fun set(key: String, v: FaceExpression) = session.setFace("face$key", v)
    // "L"/"R" are the viewer's sides; the names are the figure's own (see Mannequin3DEngine).
    Amount("오른눈 뜨기", e.eyeL, 0f..1.3f) { set("eyeL", e.copy(eyeL = it)) }
    Amount("왼눈 뜨기", e.eyeR, 0f..1.3f) { set("eyeR", e.copy(eyeR = it)) }
    Amount("눈웃음", e.smilingEyes, 0f..1f) { set("smile", e.copy(smilingEyes = it)) }
    Amount("시선 좌우", e.gazeX, -1f..1f) { set("gazeX", e.copy(gazeX = it)) }
    Amount("시선 위아래", e.gazeY, -1f..1f) { set("gazeY", e.copy(gazeY = it)) }
    Amount("눈썹 높이", e.browHeight, -1f..1f) { set("browHeight", e.copy(browHeight = it)) }
    Amount("눈썹 기울기", e.browAngle, -1f..1f) { set("browAngle", e.copy(browAngle = it)) }
    Amount("입꼬리", e.mouthCurve, -1f..1f) { set("curve", e.copy(mouthCurve = it)) }
    Amount("입 벌리기", e.mouthOpen, 0f..1f) { set("open", e.copy(mouthOpen = it)) }
    Amount("입 너비", e.mouthWidth, 0.5f..1.6f) { set("width", e.copy(mouthWidth = it)) }
    Chips { FilterChip(e.blush, { session.setFace(Any(), e.copy(blush = !e.blush)) }, { Text("볼 홍조") }) }
}

@Composable
private fun JointTab(session: PoseSceneSession) {
    val f = session.figure ?: return NoFigure()
    Label("손 모양")
    // "L"/"R" are the viewer's sides; the names are the figure's own (see Mannequin3DEngine).
    for ((side, label) in listOf("L" to "오른손", "R" to "왼손")) {
        Chips {
            Text(label, style = MaterialTheme.typography.labelMedium)
            HandPose.entries.forEach { h ->
                OutlinedButton(onClick = { session.editFigure(Any()) { it.copy(rotations = it.rotations + h.rotations(side)) } }) { Text(h.labelKo) }
            }
        }
    }
    Label("관절 각도")
    Chips {
        MAIN_JOINTS.forEach { id ->
            FilterChip(session.jointId == id, { session.jointId = id }, { Text(PoseSceneEngine.joint(id)?.nameKo.orEmpty()) })
        }
    }
    val id = session.jointId ?: return Hint("캔버스에서 점을 누르거나 위에서 관절을 고르세요.")
    val joint = PoseSceneEngine.joint(id) ?: return
    val r = f.rotations[id] ?: Vec3(0f, 0f, 0f)
    val l = joint.limits
    fun set(key: String, v: Vec3) = session.editFigure(key + id) { PoseSceneEngine.setRotation(it, id, v) }
    if (l.minXDeg < l.maxXDeg) Amount("앞뒤", r.x, l.minXDeg..l.maxXDeg, degrees) { set("x", Vec3(it, r.y, r.z)) }
    if (l.minYDeg < l.maxYDeg) Amount("비틀기", r.y, l.minYDeg..l.maxYDeg, degrees) { set("y", Vec3(r.x, it, r.z)) }
    if (l.minZDeg < l.maxZDeg) Amount("좌우", r.z, l.minZDeg..l.maxZDeg, degrees) { set("z", Vec3(r.x, r.y, it)) }
}

private val MAIN_JOINTS = listOf("head", "neck", "chest", "spine", "pelvis") +
    listOf("clavicle", "shoulder", "elbow", "wrist", "hip", "knee", "ankle", "foot").flatMap { listOf("${it}_L", "${it}_R") }

@Composable
private fun BodyTab(session: PoseSceneSession) {
    val f = session.figure ?: return NoFigure()
    val b = f.body
    Label("몸")
    Chips { FigureBase.entries.forEach { k -> FilterChip(f.base == k, { session.editFigure(Any()) { it.copy(base = k) } }, { Text(k.labelKo) }) } }
    Label("머리 모양")
    Chips { HairStyle.entries.forEach { k -> FilterChip(f.hair == k, { session.editFigure(Any()) { it.copy(hair = k) } }, { Text(k.labelKo) }) } }
    Label("체형 · 약 ${"%.1f".format(PoseSceneEngine.headsTall(b, f.base))}등신")
    Chips { BodyPreset.entries.forEach { p -> FilterChip(b == p.shape, { session.editFigure(Any()) { it.copy(body = p.shape) } }, { Text(p.labelKo) }) } }
    fun set(key: String, v: com.pashkite.artium.feature.practice.BodyShape) = session.editFigure("body$key") { it.copy(body = v) }
    Amount("머리", b.head, 0.8f..2.4f) { set("head", b.copy(head = it)) }
    Amount("몸통 길이", b.torso, 0.5f..1.2f) { set("torso", b.copy(torso = it)) }
    Amount("다리 길이", b.legs, 0.35f..1.35f) { set("legs", b.copy(legs = it)) }
    Amount("팔 길이", b.arms, 0.45f..1.25f) { set("arms", b.copy(arms = it)) }
    Amount("어깨 너비", b.shoulders, 0.65f..1.35f) { set("shoulders", b.copy(shoulders = it)) }
    Amount("골반 너비", b.hips, 0.75f..1.25f) { set("hips", b.copy(hips = it)) }
    Amount("굵기", b.bulk, 0.7f..1.4f) { set("bulk", b.copy(bulk = it)) }
    Amount("손 크기", b.hands, 0.7f..1.5f) { set("hands", b.copy(hands = it)) }
    Amount("발 크기", b.feet, 0.7f..1.5f) { set("feet", b.copy(feet = it)) }
}

@Composable
private fun ClothesTab(session: PoseSceneSession) {
    val o = (session.figure ?: return NoFigure()).outfit
    fun set(v: Outfit) = session.editFigure(Any()) { it.copy(outfit = v) }
    Label("옷차림")
    Chips { OutfitPreset.entries.forEach { p -> FilterChip(o == p.outfit, { set(p.outfit) }, { Text(p.labelKo) }) } }
    Label("윗옷")
    Chips { TopWear.entries.forEach { k -> FilterChip(o.top == k, { set(o.copy(top = k)) }, { Text(k.labelKo) }) } }
    if (o.top != TopWear.NONE) Swatches("윗옷", o.topColor) { set(o.copy(topColor = it)) }
    Label("겉옷")
    Chips { OuterWear.entries.forEach { k -> FilterChip(o.outer == k, { set(o.copy(outer = k)) }, { Text(k.labelKo) }) } }
    if (o.outer != OuterWear.NONE) Swatches("겉옷", o.outerColor) { set(o.copy(outerColor = it)) }
    Label("아래옷")
    Chips { BottomWear.entries.forEach { k -> FilterChip(o.bottom == k, { set(o.copy(bottom = k)) }, { Text(k.labelKo) }) } }
    // The collar of a sailor top has the colour of the skirt.
    if (o.bottom != BottomWear.NONE || o.top == TopWear.SAILOR) Swatches("아래옷", o.bottomColor) { set(o.copy(bottomColor = it)) }
    Label("다리")
    Chips { LegWear.entries.forEach { k -> FilterChip(o.legs == k, { set(o.copy(legs = k)) }, { Text(k.labelKo) }) } }
    if (o.legs == LegWear.ANKLE_SOCKS || o.legs == LegWear.KNEE_SOCKS) Swatches("양말", o.sockColor) { set(o.copy(sockColor = it)) }
    Label("신발")
    Chips { ShoeWear.entries.forEach { k -> FilterChip(o.shoes == k, { set(o.copy(shoes = k)) }, { Text(k.labelKo) }) } }
    if (o.shoes != ShoeWear.NONE) Swatches("신발", o.shoeColor) { set(o.copy(shoeColor = it)) }
}

@Composable
private fun Swatches(what: String, picked: ClothColor, onPick: (ClothColor) -> Unit) = Chips {
    ClothColor.entries.forEach { c ->
        val ring = MaterialTheme.colorScheme.run { if (c == picked) primary else outlineVariant }
        Box(
            Modifier.size(48.dp).clip(CircleShape).selectable(c == picked, role = Role.RadioButton) { onPick(c) }
                .semantics { contentDescription = "$what ${c.labelKo}" }
                .padding(8.dp).border(if (c == picked) 3.dp else 1.dp, ring, CircleShape).padding(4.dp).background(Color(0xFF000000 or c.rgb.toLong()), CircleShape),
        )
    }
}

@Composable
private fun CameraTab(session: PoseSceneSession) {
    val c = session.scene.camera
    Label("앵글")
    Chips {
        SceneAngle.entries.forEach { a ->
            FilterChip(
                selected = abs(c.yawDeg - a.yawDeg) < 0.5f && abs(c.pitchDeg - a.pitchDeg) < 0.5f && abs(c.rollDeg - a.rollDeg) < 0.5f,
                onClick = { session.setAngle(a) },
                label = { Text(a.labelKo) },
            )
        }
    }
    Label("화면 크기")
    Chips {
        SceneShot.entries.forEach { s -> OutlinedButton(onClick = { session.setShot(s) }) { Text(s.labelKo) } }
        OutlinedButton(onClick = session::showAll) { Text("모두 보기") }
    }
    Amount("원근감", c.fovDeg, 6f..110f, { "화각 ${it.roundToInt()}°" }) { v -> session.editCamera("fov") { it.copy(fovDeg = v) } }
    Amount("위아래 각도", c.pitchDeg, -89f..89f, degrees) { v -> session.editCamera("pitch") { it.copy(pitchDeg = v) } }
    Amount("화면 기울이기", c.rollDeg, -45f..45f, degrees) { v -> session.editCamera("roll") { it.copy(rollDeg = v) } }
    Hint("빈 곳을 한 손가락으로 끌면 시점이 돌고, 두 손가락으로 옮기고 확대합니다.")
}

@Composable
private fun LookTab(session: PoseSceneSession) {
    val s = session.scene
    Label("그리는 방식")
    Chips { SceneStyle.entries.forEach { st -> FilterChip(s.style == st, { session.edit(Any()) { it.copy(style = st) } }, { Text(st.labelKo) }) } }
    Chips {
        FilterChip(s.showGrid, { session.edit(Any()) { it.copy(showGrid = !it.showGrid) } }, { Text("바닥 격자·지평선") })
        FilterChip(s.showShadow, { session.edit(Any()) { it.copy(showShadow = !it.showShadow) } }, { Text("바닥 그림자") })
        FilterChip(s.showFace, { session.edit(Any()) { it.copy(showFace = !it.showFace) } }, { Text("눈·입") })
        FilterChip(s.showFaceGuide, { session.edit(Any()) { it.copy(showFaceGuide = !it.showFaceGuide) } }, { Text("얼굴 기준선") })
    }
    Amount("빛 방향", s.lightAzimuthDeg, -180f..180f, degrees) { v -> session.edit("azimuth") { it.copy(lightAzimuthDeg = v) } }
    Amount("빛 높이", s.lightElevationDeg, 5f..89f, degrees) { v -> session.edit("elevation") { it.copy(lightElevationDeg = v) } }
    Label("넣을 레이어")
    Chips {
        FilterChip(session.asReference, { session.asReference = true }, { Text("참고 레이어 (내보내기 제외)") })
        FilterChip(!session.asReference, { session.asReference = false }, { Text("일반 레이어") })
    }
}
