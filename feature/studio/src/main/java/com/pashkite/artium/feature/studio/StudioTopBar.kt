package com.pashkite.artium.feature.studio

import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.mandatorySystemGestures
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.ColorLens
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pashkite.artium.core.drawing.assist.GridMode
import com.pashkite.artium.core.drawing.engine.CanvasState
import com.pashkite.artium.core.model.HandMode
import com.pashkite.artium.core.model.MobileStudioLayout
import com.pashkite.artium.core.model.StudioMode

private val RecRed = Color(0xFFFF5A5A)
private val SavedGreen = Color(0xFF3DDC84)
private val DirtyAmber = Color(0xFFF5A524)
private val SavingBlue = Color(0xFF5B8DEF)

internal fun StudioWorkspaceTab.labelKo(projectCount: Int): String = when (this) {
    StudioWorkspaceTab.CANVAS -> "드로잉"
    StudioWorkspaceTab.GALLERY -> "작품함 $projectCount"
    StudioWorkspaceTab.WEBTOON -> "웹툰"
    StudioWorkspaceTab.ANIMATION -> "애니메이션"
}

internal fun GridMode.labelKo(): String = when (this) {
    GridMode.NONE -> "끔"
    GridMode.SQUARE -> "사각"
    GridMode.ISOMETRIC -> "등각"
    GridMode.RULE_OF_THIRDS -> "3분할"
}

/** Save state of the open document as a dot colour and a short word. */
private data class SaveDot(val color: Color, val labelKo: String)

private fun saveDot(ui: StudioUiState, canvas: CanvasState): SaveDot = when {
    ui.saveStatus == SaveStatus.SAVING -> SaveDot(SavingBlue, "저장 중")
    ui.saveStatus == SaveStatus.FAILED -> SaveDot(RecRed, "저장 실패")
    canvas.isDirty -> SaveDot(DirtyAmber, "저장 전")
    else -> SaveDot(SavedGreen, "저장됨")
}

/**
 * The studio's one top bar (48dp). It replaces the app bar, the workspace tabs and the drawing toolbar
 * that used to stack above the canvas.
 *
 * Wide (900dp and up): back · workspace tabs · undo/redo · document and save state · timelapse REC ·
 * pen diagnostics · grid · focus · more · save/export.
 * Narrow (phones): back · document with save dot (opens the workspace menu) · undo · redo · colour ·
 * layers · more. Everything else lives in the "더보기" sheet.
 *
 * Every control has a 48 × 48dp touch target, and the row keeps clear of the display cutout and the
 * system's mandatory gesture edges.
 */
@Composable
internal fun StudioUnifiedTopBar(
    ui: StudioUiState,
    canvas: CanvasState,
    projectCount: Int,
    projectDpi: Int?,
    wide: Boolean,
    roomy: Boolean,
    viewModel: StudioViewModel,
    onMore: () -> Unit,
) {
    val onCanvas = ui.workspaceTab == StudioWorkspaceTab.CANVAS
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(StripBg)
            // Taps are never taken by the back gesture (it needs a swipe), so the bar only keeps clear of the
            // cutout and the edges the system always reserves; the full gesture inset (about 30dp a side on
            // phones) would leave no room for the document name.
            .windowInsetsPadding(
                WindowInsets.mandatorySystemGestures.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
            )
            .height(StudioBarHeight)
            .testTag("studio_top_bar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BackButton()
        if (wide) {
            WorkspaceTabs(ui.workspaceTab, projectCount, viewModel::selectWorkspaceTab)
            if (onCanvas) {
                BarDivider()
                UndoRedo(canvas, viewModel)
                Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                    DocumentStatus(ui, canvas, projectDpi, showSize = roomy)
                }
                RecPill(ui, viewModel, compact = !roomy)
                if (ui.penDiagnosticsAvailable) DiagnosticsButton(ui, viewModel)
                BarIcon(Icons.Filled.GridOn, "격자: ${canvas.guides.gridMode.labelKo()}", onClick = viewModel::cycleGridGuide)
                BarIcon(Icons.Filled.Fullscreen, "집중 모드", onClick = viewModel::toggleFocusMode)
                BarIcon(Icons.Filled.MoreVert, "더보기", onClick = onMore, tag = "studio_more_button")
                Spacer(Modifier.width(4.dp))
                Surface(
                    onClick = viewModel::toggleFilePanel,
                    shape = RoundedCornerShape(8.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.heightIn(min = StudioTouchTarget).padding(vertical = 4.dp),
                ) {
                    Box(Modifier.padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
                        Text(
                            if (roomy) "저장·내보내기" else "내보내기",
                            color = Color.White,
                            style = MaterialTheme.typography.labelLarge,
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                    }
                }
                Spacer(Modifier.width(4.dp))
            } else {
                Spacer(Modifier.weight(1f))
            }
        } else {
            Box(Modifier.weight(1f)) {
                WorkspaceMenuTitle(ui, canvas, projectCount, viewModel)
            }
            if (onCanvas) {
                UndoRedo(canvas, viewModel)
                BarIcon(
                    Icons.Filled.ColorLens,
                    "색상",
                    selected = ui.showColorPanel,
                    onClick = viewModel::toggleColorPanel,
                )
                BarIcon(
                    Icons.Filled.Layers,
                    "레이어",
                    selected = ui.showLayerPanel,
                    onClick = viewModel::toggleLayerPanel,
                )
                BarIcon(Icons.Filled.MoreVert, "더보기", onClick = onMore, tag = "studio_more_button")
            }
        }
    }
}

/** Back goes through the system back dispatcher, so the studio's save-before-exit runs as for the back gesture. */
@Composable
private fun BackButton() {
    val dispatcher = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    BarIcon(
        Icons.AutoMirrored.Filled.ArrowBack,
        "뒤로 (저장 후 나가기)",
        tag = "studio_back_button",
        onClick = { dispatcher?.onBackPressed() },
    )
}

@Composable
private fun BarIcon(
    icon: ImageVector,
    description: String,
    selected: Boolean = false,
    enabled: Boolean = true,
    tint: Color? = null,
    tag: String? = null,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .sizeIn(minWidth = StudioTouchTarget, minHeight = StudioTouchTarget)
            .let { if (tag != null) it.testTag(tag) else it },
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(if (selected) Selected else Color.Transparent),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = description,
                tint = when {
                    tint != null -> tint
                    selected -> MaterialTheme.colorScheme.primary
                    enabled -> MaterialTheme.colorScheme.onSurface
                    else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                },
            )
        }
    }
}

@Composable
private fun BarDivider() {
    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(24.dp).background(Divider))
}

@Composable
private fun UndoRedo(canvas: CanvasState, viewModel: StudioViewModel) {
    BarIcon(Icons.AutoMirrored.Filled.Undo, "실행 취소", enabled = canvas.canUndo, onClick = {
        viewModel.drawingController.undo()
        viewModel.notifyCanvasEdited()
    })
    BarIcon(Icons.AutoMirrored.Filled.Redo, "다시 실행", enabled = canvas.canRedo, onClick = {
        viewModel.drawingController.redo()
        viewModel.notifyCanvasEdited()
    })
}

@Composable
private fun DiagnosticsButton(ui: StudioUiState, viewModel: StudioViewModel) {
    BarIcon(Icons.Filled.BugReport, "펜 진단", selected = ui.showStylusDebugHud, onClick = viewModel::toggleStylusDebugHud)
}

/** Workspace tabs as a compact segmented row (wide screens). */
@Composable
private fun WorkspaceTabs(current: StudioWorkspaceTab, projectCount: Int, onSelect: (StudioWorkspaceTab) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        StudioWorkspaceTab.entries.forEach { tab ->
            val selected = tab == current
            Box(
                modifier = Modifier
                    .heightIn(min = StudioTouchTarget)
                    .widthIn(min = StudioTouchTarget)
                    .clickable(onClick = { onSelect(tab) })
                    .semantics { role = Role.Tab }
                    .testTag("studio_tab_${tab.name}"),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (selected) StudioRaised else Color.Transparent)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        tab.labelKo(projectCount),
                        style = MaterialTheme.typography.labelLarge.tnum(),
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** Phone title: save dot (or REC) + document name; tapping it opens the workspace menu. */
@Composable
private fun WorkspaceMenuTitle(ui: StudioUiState, canvas: CanvasState, projectCount: Int, viewModel: StudioViewModel) {
    var open by remember { mutableStateOf(false) }
    val dot = saveDot(ui, canvas)
    val rec = ui.timelapseState == TimelapseRecordingState.RECORDING
    val title = if (ui.workspaceTab == StudioWorkspaceTab.CANVAS) canvas.projectName else ui.workspaceTab.labelKo(projectCount)
    Row(
        modifier = Modifier
            .heightIn(min = StudioTouchTarget)
            .widthIn(min = StudioTouchTarget)
            .clip(RoundedCornerShape(8.dp))
            .clickable { open = true }
            .semantics { contentDescription = "작업 공간 전환 · $title · ${dot.labelKo}" + if (rec) " · 타임랩스 녹화 중" else "" }
            .testTag("studio_workspace_menu")
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (ui.workspaceTab == StudioWorkspaceTab.CANVAS) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(dot.color))
            Spacer(Modifier.width(6.dp))
        }
        if (rec) {
            Text("REC", color = RecRed, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.width(6.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleSmall.tnum(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Icon(Icons.Filled.ArrowDropDown, contentDescription = null)
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            StudioWorkspaceTab.entries.forEach { tab ->
                DropdownMenuItem(
                    text = {
                        Text(
                            tab.labelKo(projectCount),
                            style = MaterialTheme.typography.bodyLarge.tnum(),
                            fontWeight = if (tab == ui.workspaceTab) FontWeight.SemiBold else FontWeight.Normal,
                        )
                    },
                    onClick = {
                        open = false
                        viewModel.selectWorkspaceTab(tab)
                    },
                    modifier = Modifier.heightIn(min = StudioTouchTarget),
                )
            }
        }
    }
}

/** Document name, size and save state (wide bar centre). */
@Composable
private fun DocumentStatus(ui: StudioUiState, canvas: CanvasState, projectDpi: Int?, showSize: Boolean) {
    val dot = saveDot(ui, canvas)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.semantics(mergeDescendants = true) {},
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(dot.color))
        Spacer(Modifier.width(8.dp))
        Text(
            canvas.projectName,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        if (showSize) {
            Text(
                "   ${canvas.widthPx} × ${canvas.heightPx} px" + (projectDpi?.let { " · ${it}dpi" } ?: ""),
                style = MaterialTheme.typography.labelLarge.tnum(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
            )
        }
        Text(
            " · ${dot.labelKo}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

/** Timelapse state pill; red with REC while recording. Opens the timelapse panel. */
@Composable
private fun RecPill(ui: StudioUiState, viewModel: StudioViewModel, compact: Boolean) {
    val rec = ui.timelapseState == TimelapseRecordingState.RECORDING
    Surface(
        onClick = viewModel::toggleTimelapsePanel,
        shape = RoundedCornerShape(16.dp),
        color = if (rec) Color(0xFF2A1416) else StudioRaised,
        modifier = Modifier
            .heightIn(min = StudioTouchTarget)
            .padding(vertical = 6.dp)
            .semantics { contentDescription = "타임랩스 · ${ui.timelapseState.labelKo}" }
            .testTag("studio_timelapse_pill"),
    ) {
        Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(if (rec) RecRed else Color(0xFF8F8F97)))
            Spacer(Modifier.width(6.dp))
            Text(
                when {
                    rec -> "REC"
                    compact -> "타임랩스"
                    else -> "타임랩스 ${ui.timelapseState.labelKo}"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (rec) FontWeight.Bold else FontWeight.Normal,
                color = if (rec) Color(0xFFFF8A8A) else Color(0xFFC9C9CF),
                maxLines = 1,
            )
        }
    }
}

/**
 * "더보기" sheet: the controls that no longer fit the bar. Save/export, timelapse, brush panel, edit
 * tools, pen diagnostics, grid and focus act and close the sheet; studio mode, hand and (phones) the
 * tool layout are settings and keep it open.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun StudioMoreSheet(
    ui: StudioUiState,
    canvas: CanvasState,
    projectDpi: Int?,
    wide: Boolean,
    viewModel: StudioViewModel,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PanelBg,
        modifier = Modifier.testTag("studio_more_sheet"),
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 16.dp),
        ) {
            val dot = saveDot(ui, canvas)
            Column(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                Text(canvas.projectName, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(dot.color))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        "${canvas.widthPx} × ${canvas.heightPx} px" + (projectDpi?.let { " · ${it}dpi" } ?: "") + " · ${dot.labelKo}",
                        style = MaterialTheme.typography.bodySmall.tnum(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            val act: (() -> Unit) -> () -> Unit = { action -> { action(); onDismiss() } }
            SheetAction(Icons.Filled.Save, "저장·내보내기", "저장, 다른 이름으로 저장, PNG·PSD 내보내기", onClick = act(viewModel::toggleFilePanel))
            SheetAction(
                Icons.Filled.Movie,
                "타임랩스",
                ui.timelapseState.labelKo,
                tint = if (ui.timelapseState == TimelapseRecordingState.RECORDING) RecRed else null,
                onClick = act(viewModel::toggleTimelapsePanel),
            )
            if (!wide) {
                SheetAction(Icons.Filled.Brush, "브러시", canvas.selectedBrush.nameKo, onClick = act(viewModel::toggleBrushPanel))
                SheetAction(Icons.Filled.AutoAwesome, "선택·필터·불러오기·가이드", null, onClick = act(viewModel::toggleEditPanel))
            }
            if (ui.penDiagnosticsAvailable) {
                SheetAction(
                    Icons.Filled.BugReport,
                    "펜 진단",
                    if (ui.showStylusDebugHud) "켜짐 · 필압·기울기 실시간 표시" else "꺼짐",
                    onClick = act(viewModel::toggleStylusDebugHud),
                )
            }
            SheetAction(Icons.Filled.GridOn, "격자", canvas.guides.gridMode.labelKo() + " · 누를 때마다 바뀜", onClick = viewModel::cycleGridGuide)
            SheetAction(Icons.Filled.Fullscreen, "집중 모드", "도구를 숨기고 캔버스만", onClick = act(viewModel::toggleFocusMode))

            Spacer(Modifier.height(8.dp))
            StudioPreferenceControls(ui, viewModel, compact = false)
            if (!wide) {
                Box(Modifier.padding(horizontal = 20.dp)) {
                SheetChoice(
                    "폰 도구 배치",
                    listOf(
                        "간단히" to (ui.mobileLayout == MobileStudioLayout.SIMPLE),
                        "전체 도구" to (ui.mobileLayout == MobileStudioLayout.FULL),
                    ),
                ) { index -> viewModel.setMobileLayout(if (index == 0) MobileStudioLayout.SIMPLE else MobileStudioLayout.FULL) }
                }
            }
        }
    }
}

@Composable
private fun SheetAction(icon: ImageVector, title: String, detail: String?, tint: Color? = null, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint ?: MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) {
                Text(detail, style = MaterialTheme.typography.bodySmall.tnum(), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/**
 * The studio preferences that phones and tablets both reach in the same words and order: "나중에 보정",
 * studio mode and hand. Used in the "더보기" sheet and in the brush settings (phone brush picker, tablet
 * sub tool panel), so neither screen size lacks one of them.
 */
@Composable
internal fun StudioPreferenceControls(ui: StudioUiState, viewModel: StudioViewModel, compact: Boolean) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = if (compact) 0.dp else 20.dp)
            .testTag("studio_preferences"),
    ) {
        PostCorrectionToggle(ui, viewModel, labelColor = if (compact) Color(0xFFA9A9B0) else Color.Unspecified)
        SheetChoice(
            "스튜디오 모드",
            listOf("초보자" to (ui.studioMode == StudioMode.BEGINNER), "전문가" to (ui.studioMode == StudioMode.ADVANCED)),
            compact = compact,
        ) { index ->
            val want = if (index == 0) StudioMode.BEGINNER else StudioMode.ADVANCED
            if (ui.studioMode != want) viewModel.toggleStudioMode()
        }
        SheetChoice(
            "손잡이",
            listOf("오른손" to (ui.handMode == HandMode.RIGHT), "왼손 (미러)" to (ui.handMode == HandMode.LEFT)),
            compact = compact,
        ) { index -> viewModel.setHandMode(if (index == 0) HandMode.RIGHT else HandMode.LEFT) }
    }
}

@Composable
private fun SheetChoice(title: String, options: List<Pair<String, Boolean>>, compact: Boolean = false, onSelect: (Int) -> Unit) {
    if (compact) {
        // Narrow panels: the title above its choices.
        Column(Modifier.fillMaxWidth().padding(top = 6.dp)) {
            Text(title, style = MaterialTheme.typography.bodySmall, color = Color(0xFFA9A9B0))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                options.forEachIndexed { i, (label, selected) ->
                    FilterChip(selected = selected, onClick = { onSelect(i) }, label = { Text(label) })
                }
            }
        }
        return
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEachIndexed { i, (label, selected) ->
                FilterChip(
                    selected = selected,
                    onClick = { onSelect(i) },
                    label = { Text(label) }, // M3 chips keep a 48dp touch target around the 32dp chip
                )
            }
        }
    }
}

/** Keeps the sheet's open state across rotation and process restore. */
@Composable
internal fun rememberMoreSheetOpen() = rememberSaveable { mutableStateOf(false) }
