package com.smartisan.music.ui.shell.tabs

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.online.OnlineDockTab
import com.smartisan.music.ui.components.*
import com.smartisan.music.ui.navigation.*
import kotlin.math.roundToInt

@Composable
internal fun NavigationEditorOverlay(
    visible: Boolean,
    layout: NavigationLayout,
    selectedDestination: MusicDestination,
    onDismissRequest: () -> Unit,
    onCommit: (NavigationLayout) -> Unit,
    modifier: Modifier = Modifier,
    /** [V167] 在线平台项：与主底栏同款「图标+名称」、可长按拖拽重排，不再单独 chip 栏。 */
    availableOnlineDocks: List<OnlineDockTab> = emptyList(),
    draftDockedSourceIds: List<String> = emptyList(),
    onDockToggle: (String, Boolean) -> Unit = { _, _ -> },
    onDockReorder: (List<String>) -> Unit = {},
) {
    var draft by remember { mutableStateOf(layout) }
    var dragging by remember { mutableStateOf<MusicDestination?>(null) }
    var pointer by remember { mutableStateOf(Offset.Zero) }
    var dragAnchor by remember { mutableStateOf(Offset.Zero) }
    var announcement by remember { mutableStateOf("") }
    val bounds = remember { mutableStateMapOf<MusicDestination, Rect>() }
    // [V167] 在线平台项的拖拽命中框（按 sourceId），与本地项 bounds 机制同构。
    val dockBounds = remember { mutableStateMapOf<String, Rect>() }
    var dockPointer by remember { mutableStateOf(Offset.Zero) }
    var dockDraggingId by remember { mutableStateOf<String?>(null) }
    // [V171] 上/下两个区域的整体范围：拖拽落点跨区时改变底栏数量（promote/demote），同区内才换位置。
    var overflowBounds by remember { mutableStateOf<Rect?>(null) }
    var bottomBounds by remember { mutableStateOf<Rect?>(null) }
    val context = LocalContext.current
    val resources = androidx.compose.ui.platform.LocalResources.current
    LaunchedEffect(visible) { if (visible) draft = layout else dragging = null }
    fun swap(first: MusicDestination, second: MusicDestination) {
        val next = draft.swap(first, second)
        if (next != draft) {
            draft = next
            announcement =
                resources.getString(
                    R.string.navigation_editor_items_swapped,
                    resources.getString(first.labelRes),
                    resources.getString(second.labelRes),
                )
        }
    }
    Box(modifier.fillMaxSize()) {
        SmartisanAnimatedSheet(
            visible,
            onDismissRequest,
            showDuration = 220,
            hideDuration = 180,
            scrim = colorResource(R.color.transparent_black),
            easing =
                androidx.compose.animation.core.Easing {
                    ((kotlin.math.cos((it + 1) * kotlin.math.PI) / 2.0) + .5).toFloat()
                },
        ) {
            SmartisanMenuTitleBar(
                stringResource(R.string.navigation_editor_title),
                onDismissRequest,
                { onCommit(draft) },
            )
            // [V167·在线平台项对齐] 用与主底栏/本地项同款的「图标+名称」tab 取代旧的 FilterChip
            // 单独栏；点击=放入/移出底栏，长按拖拽=与其它在线平台项互换位置（顺序即底栏顺序）。
            // 与「风格/我喜欢的音乐/文件夹」视觉完全同构，不再自造chip框、不再只能勾选不能调位。
            // [V179·在线平台并入原生网格] 用户要求：在线平台不再单独占一块带提示文字的白色区域，
            // 直接排在「我喜欢的歌曲 / 艺术家 / 文件夹」这些本地项**之后**，同列同尺寸；
            // 点击无作用，只能长按拖动（拖到底栏=固定、从底栏拖出=取消、同区=换位），与本地项一致。
            val dockedTabs =
                draftDockedSourceIds.mapNotNull { id -> availableOnlineDocks.firstOrNull { it.sourceId == id } }
            val undockedTabs = availableOnlineDocks.filter { it.sourceId !in draftDockedSourceIds }
            @Composable
            fun RowScope.item(destination: MusicDestination, overflow: Boolean) {
                val index = draft.orderedDestinations.indexOf(destination)
                val start = if (overflow) draft.bottomCount else 0
                val end =
                    if (overflow) draft.orderedDestinations.lastIndex else draft.bottomCount - 1
                val actions = buildList {
                    if (destination.movable && index > start)
                        add(
                            CustomAccessibilityAction(
                                resources.getString(R.string.navigation_editor_move_earlier)
                            ) {
                                draft = draft.move(destination, -1)
                                announcement =
                                    resources.getString(
                                        R.string.navigation_editor_item_moved,
                                        resources.getString(destination.labelRes),
                                    )
                                true
                            }
                        )
                    if (destination.movable && index in 0 until end)
                        add(
                            CustomAccessibilityAction(
                                resources.getString(R.string.navigation_editor_move_later)
                            ) {
                                draft = draft.move(destination, 1)
                                announcement =
                                    resources.getString(
                                        R.string.navigation_editor_item_moved,
                                        resources.getString(destination.labelRes),
                                    )
                                true
                            }
                        )
                    if (destination.movable)
                        add(
                            CustomAccessibilityAction(
                                resources.getString(
                                    if (overflow) R.string.navigation_editor_pin_replacing
                                    else R.string.navigation_editor_unpin_replacing
                                )
                            ) {
                                val target =
                                    if (draft.isPinned(destination))
                                        draft.overflowDestinations.firstOrNull()
                                    else draft.bottomDestinations.dropLast(1).lastOrNull()
                                if (target != null) swap(destination, target)
                                target != null
                            }
                        )
                }
                val description =
                    stringResource(
                        if (overflow) R.string.navigation_editor_overflow_item_description
                        else R.string.navigation_editor_bottom_item_description,
                        stringResource(destination.labelRes),
                    )
                val checked =
                    !overflow &&
                        destination ==
                            (selectedDestination.takeIf(draft::isPinned) ?: MusicDestination.More)
                SmartisanBottomTabItem(
                    destination,
                    checked,
                    {},
                    Modifier.weight(1f)
                        .fillMaxHeight()
                        .onGloballyPositioned { bounds[destination] = it.boundsInRoot() }
                        .graphicsLayer { alpha = if (dragging == destination) 0.35f else 1f }
                        .clearAndSetSemantics {
                            contentDescription = description
                            customActions = actions
                        }
                        .then(
                            if (destination.movable)
                                Modifier.pointerInput(destination) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { local ->
                                            dragging = destination
                                            dragAnchor = local
                                            pointer =
                                                (bounds[destination]?.topLeft ?: Offset.Zero) +
                                                    local
                                        },
                                        onDrag = { change, amount ->
                                            change.consume()
                                            pointer += amount
                                        },
                                        onDragEnd = {
                                            // [V171] 先判跨区：拖到上方「更多」区=移出底栏(4→3)，
                                            // 拖到下方底栏区=加入底栏(3→4/5)；同区内才交换位置。
                                            val inOverflow = overflowBounds?.contains(pointer) == true
                                            val inBottom = bottomBounds?.contains(pointer) == true
                                            val pinned = draft.isPinned(destination)
                                            when {
                                                inOverflow && pinned && destination != MusicDestination.More -> {
                                                    draft = draft.demote(destination)
                                                    announcement = resources.getString(
                                                        R.string.navigation_editor_item_moved,
                                                        resources.getString(destination.labelRes),
                                                    )
                                                }
                                                inBottom && !pinned -> {
                                                    draft = draft.promote(destination)
                                                    announcement = resources.getString(
                                                        R.string.navigation_editor_item_moved,
                                                        resources.getString(destination.labelRes),
                                                    )
                                                }
                                                else -> bounds.entries
                                                    .firstOrNull {
                                                        it.key.movable &&
                                                            it.key != destination &&
                                                            it.value.contains(pointer)
                                                    }
                                                    ?.let { swap(destination, it.key) }
                                            }
                                            dragging = null
                                        },
                                        onDragCancel = { dragging = null },
                                    )
                                }
                            else Modifier
                        ),
                    inOverflow = overflow,
                )
            }

            /**
             * [V179] 在线平台格子：与本地项完全同构 —— 同列宽、同图标尺寸、**点击无作用**、
             * 只能长按拖动：拖到下方底栏区=固定、拖回上方区=取消、同区内=换位。
             */
            @Composable
            fun RowScope.onlineCell(dock: OnlineDockTab) {
                val docked = dock.sourceId in draftDockedSourceIds
                Box(
                    Modifier.weight(1f)
                        .fillMaxHeight()
                        .onGloballyPositioned { dockBounds[dock.sourceId] = it.boundsInRoot() }
                        .graphicsLayer { alpha = if (dockDraggingId == dock.sourceId) 0.35f else 1f }
                        .pointerInput(dock.sourceId) {
                            detectDragGesturesAfterLongPress(
                                onDragStart = { dockDraggingId = dock.sourceId },
                                onDrag = { change, _ ->
                                    change.consume()
                                    dockPointer =
                                        (dockBounds[dock.sourceId]?.topLeft ?: Offset.Zero) + change.position
                                },
                                onDragEnd = {
                                    val inOverflow = overflowBounds?.contains(dockPointer) == true
                                    val inBottom = bottomBounds?.contains(dockPointer) == true
                                    when {
                                        docked && inOverflow -> onDockToggle(dock.sourceId, false)
                                        !docked && inBottom -> onDockToggle(dock.sourceId, true)
                                        else -> {
                                            // 同区换位：落在另一个在线项上才换，避免误触本地项
                                            dockBounds.entries
                                                .firstOrNull { it.key != dock.sourceId && it.value.contains(dockPointer) }
                                                ?.key
                                                ?.let { targetId ->
                                                    if ((targetId in draftDockedSourceIds) == docked) {
                                                        val reordered = draftDockedSourceIds.toMutableList()
                                                        val a = reordered.indexOf(dock.sourceId)
                                                        val b = reordered.indexOf(targetId)
                                                        if (a >= 0 && b >= 0) {
                                                            reordered[a] = targetId
                                                            reordered[b] = dock.sourceId
                                                            onDockReorder(reordered.toList())
                                                        }
                                                    }
                                                }
                                        }
                                    }
                                    dockDraggingId = null
                                },
                                onDragCancel = { dockDraggingId = null },
                            )
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    SmartisanBottomTabItem(
                        destination = MusicDestination.More, // 占位：图标/短名由 override 提供
                        selected = false,
                        onClick = {}, // [V179] 点击无作用，只能长按拖动
                        modifier = Modifier.fillMaxWidth().fillMaxHeight(),
                        overrideLabel = dock.label,
                        overrideIconRes = dock.iconRes,
                        whiteOnPress = true,
                    )
                }
            }

            /** 上方网格槽位：本地项或在线平台，视觉与交互完全一致。 */
            @Composable
            fun RowScope.gridCell(cell: NavigationEditorCell) {
                when (cell) {
                    is NavigationEditorCell.Native -> item(cell.destination, true)
                    is NavigationEditorCell.Online -> onlineCell(cell.dock)
                }
            }

            // [V181·弹窗整体错乱根治] V179 把这里从固定 height 改成 heightIn(min=...)，
            // 在 fillMaxSize 的父容器约束下高度会膨胀到撑满屏幕，导致标题栏被顶到状态栏下、
            // 图标挤成顶部一排、下方整片空白。改回**确定高度**：行数 × 单行高。
            // 本地 overflow 项在前，在线平台紧跟其后，每行 5 个、自然换行。
            val gridCells: List<NavigationEditorCell> =
                draft.overflowDestinations.map { NavigationEditorCell.Native(it) } +
                    undockedTabs.map { NavigationEditorCell.Online(it) }
            val gridRows = gridCells.chunked(5).ifEmpty { listOf(emptyList()) }
            val rowHeight = dimensionResource(R.dimen.navigation_editor_overflow_height)
            Box(
                Modifier.fillMaxWidth()
                    .height(rowHeight * gridRows.size)
                    .background(colorResource(R.color.tab_bar_top_background))
            ) {
                Column(
                    Modifier.fillMaxWidth()
                        .onGloballyPositioned { overflowBounds = it.boundsInRoot() }
                        .windowInsetsPadding(
                            WindowInsets.navigationBars.only(WindowInsetsSides.Horizontal)
                        )
                ) {
                    gridRows.forEach { rowCells ->
                        Row(
                            Modifier.fillMaxWidth()
                                .height(rowHeight)
                        ) {
                            rowCells.forEach { gridCell(it) }
                            repeat((5 - rowCells.size).coerceAtLeast(0)) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
                Image(
                    rememberSmartisanDrawablePainter(R.drawable.title_bar_shadow),
                    null,
                    Modifier.fillMaxWidth().align(Alignment.TopCenter),
                    contentScale = ContentScale.FillWidth,
                )
            }
            Spacer(
                Modifier.fillMaxWidth()
                    .height(dimensionResource(R.dimen.nav_divider_height))
                    .background(colorResource(R.color.nav_list_line))
            )
            Row(
                Modifier.fillMaxWidth()
                    .smartisanPainterBackground(
                        rememberSmartisanDrawablePainter(R.drawable.sb_repeat_tabbar_bg)
                    )
                    .onGloballyPositioned { bottomBounds = it.boundsInRoot() }
                    .windowInsetsPadding(WindowInsets.navigationBars)
                    .height(dimensionResource(R.dimen.smartisan_tabswitch_tabbar_height))
            ) {
                // [V185·「更多」必须在最右] bottomDestinations = 本地固定项 + More，
                // 旧顺序把 dockedTabs 追加在 More 之后 → 哔哩哔哩跑到「更多」右边、
                // 用户拖不动也换不了（More 不可拖）。正确顺序：本地项 → 在线平台 → More 永远最后。
                draft.bottomDestinations
                    .filter { it != MusicDestination.More }
                    .forEach { item(it, false) }
                dockedTabs.forEach { onlineCell(it) }
                item(MusicDestination.More, false)
            }
        }
        val source = dragging
        val sourceBounds = source?.let(bounds::get)
        if (source != null && sourceBounds != null) {
            val density = LocalDensity.current
            SmartisanBottomTabItem(
                source,
                false,
                {},
                Modifier.offset {
                        IntOffset(
                            (pointer.x - dragAnchor.x).roundToInt(),
                            (pointer.y - dragAnchor.y).roundToInt(),
                        )
                    }
                    .size(
                        with(density) { sourceBounds.width.toDp() },
                        with(density) { sourceBounds.height.toDp() },
                    )
                    .graphicsLayer { alpha = 0.75f }
                    .clearAndSetSemantics {},
                inOverflow = !draft.isPinned(source),
            )
        }
        if (visible)
            BasicText(
                announcement,
                Modifier.size(1.dp).semantics { liveRegion = LiveRegionMode.Polite },
                style = androidx.compose.ui.text.TextStyle(color = Color.Transparent),
            )
    }
}


/** [V179] 导航编辑器上方网格里的两种槽位：本地目的地 / 在线音乐平台。 */
private sealed interface NavigationEditorCell {
    data class Native(val destination: MusicDestination) : NavigationEditorCell
    data class Online(val dock: OnlineDockTab) : NavigationEditorCell
}

