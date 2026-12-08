package com.smartisan.music.ui.playback

import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.playback.UsbVolume
import com.smartisan.music.playback.EmbeddedLyrics
import com.smartisan.music.playback.EmbeddedLyricsLine
import kotlin.math.abs
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import com.smartisan.music.ui.theme.themedInkRes

// Reverse resources:
// - lrc_layout.xml: full-height ListView with 80dp vertical fading edges
// - lrc_item_layout.xml: text_size_lryric=15sp and lineSpacingExtra=6dp
// - values-xxhdpi-v4/dimens.xml: lrc_horizontal_padding=53.599976dp
private val PlaybackLyricsPrimaryStyle: TextStyle
    @Composable
    get() =
        TextStyle(
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            color = themedInkRes(R.color.panel_action_text),
            textAlign = TextAlign.Center,
        )
private val PlaybackLyricsSecondaryStyle: TextStyle
    @Composable
    get() =
        TextStyle(
            fontSize = 15.sp,
            color = colorResource(R.color.panel_item_text),
            textAlign = TextAlign.Center,
        )
private val PlaybackLyricsHorizontalPadding = 53.6.dp
// [V197·双语行距统一] 块与块之间的固定间距。以前是 4dp，但行容器带 min 高度，
// 短句块被 min 撑高、长句块不撑，导致"间距时大时小"。现在块高完全由内容决定，
// 间距统一由这里控制（12dp），双语块（原文+译文）自然成为一个整体。
private val PlaybackLyricsLineSpacing = 12.dp
private val PlaybackLyricsRowHeight = 24.dp
/**
 * [V185·长句换行] 歌词单行允许最多 2 行自动换行：原文超长可达 2 行（2×22dp），
 * 不再用 maxLines=1 + Clip 把后半句硬切掉（双语字幕时更明显）。
 * 行高估算同步放大，保证居中高亮与上下间距不会因换行而错位。
 */
private val PlaybackLyricsWrappedRowHeight = 44.dp
private val PlaybackLyricsParagraphGap = 16.dp
/**
 * [V178·双语字幕] 译文行的尺寸：比原文小一号（13sp），与原文同一个行块内紧贴（2dp），
 * 行块总高 24 + 18。**不参与**普通行间距（[PlaybackLyricsLineSpacing]）——
 * 用户要求「本句与它的翻译间距小、翻译与下一句间距正常」。
 */
private val PlaybackLyricsTranslationRowHeight = 18.dp
private const val PlaybackLyricsSmoothScrollMaxLineJump = 4
private const val PlaybackLyricsManualScrollResumeDelayMillis = 2_800L
private const val PlaybackLyricsManualScrollMarkIntervalMillis = 220L
/** 1.3.3：位置一次跳变超过这个值视为 seek，歌词要立刻吸附并退出手动浏览窗口。 */
private const val PlaybackLyricsSeekSnapThresholdMs = 2_000L

@Composable
internal fun PlaybackBottomControls(
    width: Dp,
    bottomInset: Dp,
    state: PlaybackScreenState,
    entranceTimeMillis: Float,
    onRepeatClick: () -> Unit,
    onPreviousClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onShuffleClick: () -> Unit,
    onVolumeChange: (Float) -> Unit,
) {
    val density = LocalDensity.current
    // [v22·音量] 独占会话存在时才显示音量胶囊（共享输出走系统音量条，不需要）。
    val usbSession by UsbVolume.sessionActiveFlow.collectAsState()
    val bottomSpacing = playbackBottomControlsBottomSpacing(bottomInset)
    val volumeEntranceProgress =
        playbackEntranceProgress(
            timeMillis = entranceTimeMillis,
            delayMillis = PlaybackVolumeEntranceDelayMillis,
            durationMillis = PlaybackControlEntranceDurationMillis,
        )
    val controlEntranceOffsetPx =
        with(density) {
            PlaybackControlEntranceOffset.roundToPx().toFloat()
        }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Column(
            modifier =
                Modifier.width(width).padding(bottom = PlaybackBottomControlsContentBottomPadding),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            PlaybackControlButtons(
                isPlaying = state.isPlaybackActive,
                repeatMode = state.repeatMode,
                shuffleEnabled = state.shuffleEnabled,
                controlWidth = width,
                entranceTimeMillis = entranceTimeMillis,
                onRepeatClick = onRepeatClick,
                onPreviousClick = onPreviousClick,
                onPlayPauseClick = onPlayPauseClick,
                onNextClick = onNextClick,
                onShuffleClick = onShuffleClick,
            )
            if (usbSession) {
                PlaybackVolumeBadge(
                    Modifier.padding(top = PlaybackBottomControlsVolumeTopPadding),
                )
            }
            PlaybackVolumeBar(
                modifier =
                    Modifier.padding(
                        top = if (usbSession) PlaybackVolumeBadgeGap else PlaybackBottomControlsVolumeTopPadding
                    ).graphicsLayer {
                        translationY = (1f - volumeEntranceProgress) * controlEntranceOffsetPx
                    },
                width = width,
                value = state.volume.coerceIn(0f, 1f),
                onValueChange = onVolumeChange,
            )
        }
        Spacer(modifier = Modifier.height(bottomSpacing))
    }
}

private val PlaybackVolumeBadgeGap = 6.dp

private fun playbackBottomControlsBottomSpacing(bottomInset: Dp): Dp {
    return (PlaybackBottomControlsBottomSpacing + bottomInset).coerceAtLeast(
        PlaybackBottomControlsMinimumBottomSpacing
    )
}

@Composable
internal fun PlaybackLyricsOverlay(
    mediaId: String?,
    lyrics: EmbeddedLyrics?,
    fallbackLines: List<String>,
    currentPositionMs: Long,
    modifier: Modifier = Modifier,
) {
    val lyricsTimingKey = if (lyrics?.isTimeSynced == true) currentPositionMs else Long.MIN_VALUE
    val renderModel =
        remember(lyrics, fallbackLines, lyricsTimingKey) {
            buildPlaybackLyricsRenderModel(
                lyrics = lyrics,
                fallbackLines = fallbackLines,
                currentPositionMs = currentPositionMs,
            )
        }

    key(mediaId, lyrics, fallbackLines) {
        val listState = rememberLazyListState()
        val autoFollowState = remember { PlaybackLyricsAutoFollowState() }
        val manualScrollConnection =
            remember(renderModel.mode, autoFollowState) {
                object : NestedScrollConnection {
                    override fun onPreScroll(
                        available: Offset,
                        source: NestedScrollSource,
                    ): Offset {
                        if (
                            renderModel.mode == PlaybackLyricsMode.Timed &&
                                source == NestedScrollSource.UserInput &&
                                available.y != 0f
                        ) {
                            autoFollowState.suspendForManualScroll()
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPreFling(available: Velocity): Velocity {
                        if (renderModel.mode == PlaybackLyricsMode.Timed && available.y != 0f) {
                            autoFollowState.suspendForManualScroll()
                        }
                        return Velocity.Zero
                    }
                }
            }

        BoxWithConstraints(modifier = modifier) {
            // [V195·长句完整显示] 焦点行的高度不再按「是否超过 16 字」粗估：用 TextMeasurer
            // 以实际可用宽度量出原文+译文换行后的真实高度，contentPadding 据此居中，
            // 长句换 3~5 行也能把当前句准确放在视口中心（旧实现固定 2 行 + 省略号）。
            val density = LocalDensity.current
            val textMeasurer = rememberTextMeasurer()
            val primaryStyleForMeasure = PlaybackLyricsPrimaryStyle
            val secondaryStyleForMeasure = PlaybackLyricsSecondaryStyle
            val focusLine = renderModel.lines.getOrNull(renderModel.focusIndex)
            val availableWidthPx =
                with(density) { maxWidth.roundToPx() } -
                    with(density) { PlaybackLyricsHorizontalPadding.roundToPx() } * 2
            val focusBlockHeightPx =
                remember(focusLine, availableWidthPx, density, primaryStyleForMeasure, secondaryStyleForMeasure) {
                    if (focusLine == null || availableWidthPx <= 0) {
                        with(density) { PlaybackLyricsRowHeight.roundToPx() }
                    } else {
                        val primaryHeight =
                            textMeasurer.measure(
                                text = AnnotatedString(focusLine.text),
                                style = primaryStyleForMeasure,
                                constraints = Constraints(maxWidth = availableWidthPx),
                            ).size.height
                        val translationHeight =
                            focusLine.translation?.takeIf { it.isNotBlank() }?.let { tr ->
                                textMeasurer.measure(
                                    text = AnnotatedString(tr),
                                    style =
                                        secondaryStyleForMeasure.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Normal,
                                        ),
                                    constraints = Constraints(maxWidth = availableWidthPx),
                                ).size.height + with(density) { 2.dp.roundToPx() }
                            } ?: 0
                        primaryHeight + translationHeight
                    }
                }
            val centerPadding =
                remember(maxHeight, focusBlockHeightPx) {
                    ((maxHeight - with(density) { focusBlockHeightPx.toDp() }) / 2f)
                        .coerceAtLeast(0.dp)
                }
            val visualCenterIndex by
                remember(listState, renderModel) {
                    derivedStateOf {
                        if (
                            renderModel.mode != PlaybackLyricsMode.Static &&
                                !autoFollowState.suspended
                        ) {
                            renderModel.alphaAnchorIndex
                        } else {
                            listState.centeredVisibleItemIndex(renderModel.alphaAnchorIndex)
                        }
                    }
                }

            // 1.3.3：参考 SkeuoMusic 的「大跳变清除手动浏览窗口」思路。
            // 用户手动翻过歌词后 autoFollowState 会进入 suspended，此时拖进度条，
            // 旧逻辑要等 2.8 秒才恢复跟随，看起来就是「seek 后歌词不动」。
            // 检测到位置大跳变就立刻恢复跟随并瞬移到目标行，不做平滑动画。
            val lastTimingPosition = remember(mediaId) { longArrayOf(currentPositionMs) }
            val latestFocusIndex by rememberUpdatedState(renderModel.focusIndex)
            val latestMode by rememberUpdatedState(renderModel.mode)
            LaunchedEffect(currentPositionMs) {
                val previous = lastTimingPosition[0]
                lastTimingPosition[0] = currentPositionMs
                if (abs(currentPositionMs - previous) >= PlaybackLyricsSeekSnapThresholdMs &&
                    latestMode == PlaybackLyricsMode.Timed
                ) {
                    autoFollowState.resume()
                    autoFollowState.resetFocusTracking()
                    listState.scrollToItem(index = latestFocusIndex)
                }
            }

            LaunchedEffect(
                autoFollowState.suspended,
                autoFollowState.manualScrollGeneration,
                renderModel.mode,
            ) {
                if (autoFollowState.suspended && renderModel.mode == PlaybackLyricsMode.Timed) {
                    snapshotFlow { listState.isScrollInProgress }
                        .filter { scrolling -> !scrolling }
                        .first()
                    delay(PlaybackLyricsManualScrollResumeDelayMillis)
                    autoFollowState.resume()
                }
            }

            LaunchedEffect(
                renderModel.focusIndex,
                renderModel.mode,
                autoFollowState.suspended,
            ) {
                when (renderModel.mode) {
                    PlaybackLyricsMode.Timed -> {
                        if (autoFollowState.suspended) return@LaunchedEffect
                        if (autoFollowState.shouldAnimateTo(renderModel.focusIndex)) {
                            listState.animateScrollToItem(index = renderModel.focusIndex)
                        } else {
                            listState.scrollToItem(index = renderModel.focusIndex)
                        }
                    }
                    PlaybackLyricsMode.Fallback -> {
                        autoFollowState.resetFocusTracking()
                        listState.scrollToItem(index = renderModel.focusIndex)
                    }
                    PlaybackLyricsMode.Static -> {
                        autoFollowState.resetFocusTracking()
                    }
                }
            }

            Box(modifier = Modifier.matchParentSize().clip(CircleShape)) {
                Image(
                    painter = painterResource(R.drawable.mask_playing_lyric),
                    contentDescription = stringResource(R.string.lyrics),
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.matchParentSize(),
                )
            }
            LazyColumn(
                modifier =
                    Modifier.fillMaxSize()
                        .nestedScroll(manualScrollConnection)
                        .padding(horizontal = PlaybackLyricsHorizontalPadding),
                state = listState,
                userScrollEnabled = renderModel.mode != PlaybackLyricsMode.Fallback,
                contentPadding = PaddingValues(vertical = centerPadding),
                verticalArrangement = Arrangement.spacedBy(PlaybackLyricsLineSpacing),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                itemsIndexed(
                    items = renderModel.lines,
                    key = { index, line -> "${renderModel.mode}-$index-${line.text}" },
                ) { index, line ->
                    val highlighted = renderModel.highlightedIndex == index
                    val style =
                        if (highlighted) {
                            PlaybackLyricsPrimaryStyle
                        } else {
                            PlaybackLyricsSecondaryStyle
                        }
                    Box(
                        // [V197] 高度完全由内容决定（原文+译文+2dp 贴合），不再用 min 高度：
                        // 旧实现按"是否超 16 字"给 24/44dp 最小高度，短句被撑高、长句不撑，
                        // 于是块间距时大时小（用户实测截图可见）。空行仍占段落高度。
                        modifier =
                            Modifier.fillMaxWidth().then(
                                if (line.text.isBlank()) {
                                    Modifier.height(PlaybackLyricsParagraphGap)
                                } else {
                                    Modifier
                                }
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (line.text.isNotBlank()) {
                            PlaybackLyricsLineText(
                                line = line,
                                style =
                                    style.copy(
                                        color =
                                            style.color.copy(
                                                alpha =
                                                    alphaForDistance(abs(index - visualCenterIndex))
                                            )
                                    ),
                                highlighted = highlighted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackLyricsLineText(
    line: PlaybackLyricsLineRenderModel,
    style: TextStyle,
    highlighted: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val text =
            if (highlighted && line.tokens.isNotEmpty()) {
                line.toAnnotatedString(
                    activeColor = PlaybackLyricsPrimaryStyle.color.copy(alpha = style.color.alpha),
                    pendingColor =
                        PlaybackLyricsSecondaryStyle.color.copy(alpha = style.color.alpha),
                )
            } else {
                AnnotatedString(line.text)
            }
        Text(
            text = text,
            style = style,
            // [V195] 长句完整换行，绝不省略；行高由内容撑开（heightIn 最小行高对齐节奏）。
            maxLines = Int.MAX_VALUE,
            overflow = TextOverflow.Clip,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        // [V178·双语字幕] 译文紧贴原文，小一号、次要色，透明度跟随整行的远近衰减。
        line.translation?.takeIf { it.isNotBlank() }?.let { translation ->
            Text(
                text = AnnotatedString(translation),
                style =
                    style.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Normal,
                        color = PlaybackLyricsSecondaryStyle.color.copy(alpha = style.color.alpha),
                    ),
                maxLines = Int.MAX_VALUE,
                overflow = TextOverflow.Clip,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
    }
}


private fun PlaybackLyricsLineRenderModel.toAnnotatedString(
    activeColor: Color,
    pendingColor: Color,
): AnnotatedString = buildAnnotatedString {
    tokens.forEach { token ->
        withStyle(SpanStyle(color = if (token.active) activeColor else pendingColor)) {
            append(token.text)
        }
    }
}

internal enum class PlaybackLyricsMode {
    Timed,
    Static,
    Fallback,
}

internal data class PlaybackLyricsRenderModel(
    val mode: PlaybackLyricsMode,
    val lines: List<PlaybackLyricsLineRenderModel>,
    val focusIndex: Int,
    val alphaAnchorIndex: Int,
    val highlightedIndex: Int?,
)

internal data class PlaybackLyricsLineRenderModel(
    val text: String,
    /** [V178·双语字幕] 本句译文：非空时渲染为紧贴原文的第二行（小一号、次要色）。 */
    val translation: String? = null,
    val tokens: List<PlaybackLyricsTokenRenderModel> = emptyList(),
    val activeTokenIndex: Int? = null,
)

internal data class PlaybackLyricsTokenRenderModel(
    val text: String,
    val active: Boolean,
)

private class PlaybackLyricsAutoFollowState {
    var suspended by mutableStateOf(false)
        private set

    var manualScrollGeneration by mutableIntStateOf(0)
        private set

    private var lastManualScrollMarkMillis = 0L
    private var lastFocusIndex: Int? = null

    fun suspendForManualScroll() {
        val now = SystemClock.uptimeMillis()
        if (now - lastManualScrollMarkMillis >= PlaybackLyricsManualScrollMarkIntervalMillis) {
            manualScrollGeneration += 1
            lastManualScrollMarkMillis = now
        }
        suspended = true
    }

    fun resume() {
        suspended = false
    }

    fun resetFocusTracking() {
        lastFocusIndex = null
    }

    fun shouldAnimateTo(focusIndex: Int): Boolean {
        val previousIndex = lastFocusIndex
        lastFocusIndex = focusIndex
        return previousIndex != null &&
            abs(focusIndex - previousIndex) <= PlaybackLyricsSmoothScrollMaxLineJump
    }
}

internal fun buildPlaybackLyricsRenderModel(
    lyrics: EmbeddedLyrics?,
    fallbackLines: List<String>,
    currentPositionMs: Long,
): PlaybackLyricsRenderModel {
    if (lyrics == null || lyrics.lines.isEmpty()) {
        return buildFallbackPlaybackLyricsRenderModel(fallbackLines)
    }

    return if (lyrics.isTimeSynced) {
        buildTimedPlaybackLyricsRenderModel(lyrics, currentPositionMs)
    } else {
        buildStaticPlaybackLyricsRenderModel(lyrics)
    }
}

private fun buildFallbackPlaybackLyricsRenderModel(
    fallbackLines: List<String>
): PlaybackLyricsRenderModel {
    val focusIndex = fallbackLines.lastIndex.coerceAtLeast(0).coerceAtMost(2)
    return PlaybackLyricsRenderModel(
        mode = PlaybackLyricsMode.Fallback,
        lines = fallbackLines.map { line -> PlaybackLyricsLineRenderModel(text = line) },
        focusIndex = focusIndex,
        alphaAnchorIndex = focusIndex,
        highlightedIndex = focusIndex,
    )
}

private fun buildTimedPlaybackLyricsRenderModel(
    lyrics: EmbeddedLyrics,
    currentPositionMs: Long,
): PlaybackLyricsRenderModel {
    // [V178·双语字幕] B站双语字幕是「同一时间戳的两条相邻行」（原文 + 译文），
    // 先合并成一行内的 text/translation，再按合并后的索引算高亮，
    // 否则原文和译文会被当成两句独立歌词、中间隔着标准行距。
    val merged = mergeBilingualLyricsLines(lyrics.lines)
    val activeIndex =
        merged.indexOfLast { (it.line.timestampMs ?: Long.MAX_VALUE) <= currentPositionMs }
    val focusIndex = activeIndex.takeIf { it >= 0 } ?: 0
    return PlaybackLyricsRenderModel(
        mode = PlaybackLyricsMode.Timed,
        lines =
            merged.mapIndexed { index, item ->
                item.line.toRenderModel(
                    currentPositionMs = currentPositionMs,
                    includeTokenProgress = index == activeIndex,
                    translation = item.translation,
                )
            },
        focusIndex = focusIndex,
        alphaAnchorIndex = focusIndex,
        highlightedIndex = activeIndex.takeIf { it >= 0 },
    )
}

/** 合并后的一行歌词：原文 + 可选译文（来自紧邻的同时间戳行）。 */
private data class BilingualLyricsLine(
    val line: EmbeddedLyricsLine,
    val translation: String? = null,
)

/**
 * [V178·双语字幕] 相邻两行时间戳完全一致、且都不是逐字歌词、文本不相同 → 判定为「原文 + 译文」，
 * 合成一行。逐字歌词（tokens 非空）不参与，避免破坏卡拉OK逐字进度。
 */
private fun mergeBilingualLyricsLines(lines: List<EmbeddedLyricsLine>): List<BilingualLyricsLine> {
    val result = mutableListOf<BilingualLyricsLine>()
    var i = 0
    while (i < lines.size) {
        val current = lines[i]
        val next = lines.getOrNull(i + 1)
        val sameTimestamp =
            current.timestampMs != null &&
                next?.timestampMs != null &&
                current.timestampMs == next.timestampMs
        val canPair =
            sameTimestamp &&
                current.tokens.isEmpty() &&
                next!!.tokens.isEmpty() &&
                current.text.isNotBlank() &&
                next.text.isNotBlank() &&
                !current.text.equals(next.text, ignoreCase = true)
        if (canPair) {
            result += BilingualLyricsLine(current, next!!.text)
            i += 2
        } else {
            result += BilingualLyricsLine(current)
            i += 1
        }
    }
    return result
}

private fun buildStaticPlaybackLyricsRenderModel(
    lyrics: EmbeddedLyrics
): PlaybackLyricsRenderModel {
    val merged = mergeBilingualLyricsLines(lyrics.lines)
    return PlaybackLyricsRenderModel(
        mode = PlaybackLyricsMode.Static,
        lines =
            merged.map { item ->
                item.line.toRenderModel(
                    currentPositionMs = 0L,
                    includeTokenProgress = false,
                    translation = item.translation,
                )
            },
        focusIndex = 0,
        alphaAnchorIndex = 0,
        highlightedIndex = null,
    )
}

private fun EmbeddedLyricsLine.toRenderModel(
    currentPositionMs: Long,
    includeTokenProgress: Boolean,
    translation: String? = null,
): PlaybackLyricsLineRenderModel {
    val activeTokenIndex =
        if (includeTokenProgress && tokens.isNotEmpty()) {
            tokens
                .indexOfLast { token -> token.timestampMs <= currentPositionMs }
                .takeIf { index -> index >= 0 }
        } else {
            null
        }
    return PlaybackLyricsLineRenderModel(
        text = text,
        translation = translation,
        tokens =
            tokens.mapIndexed { index, token ->
                PlaybackLyricsTokenRenderModel(
                    text = token.text,
                    active = activeTokenIndex != null && index <= activeTokenIndex,
                )
            },
        activeTokenIndex = activeTokenIndex,
    )
}

private fun alphaForDistance(distance: Int): Float =
    when (distance) {
        0 -> 1f
        1 -> 0.84f
        2 -> 0.68f
        3 -> 0.52f
        4 -> 0.36f
        else -> 0.2f
    }

private fun LazyListState.centeredVisibleItemIndex(fallbackIndex: Int): Int {
    val layoutInfo = layoutInfo
    val visibleItems = layoutInfo.visibleItemsInfo
    if (visibleItems.isEmpty()) {
        return fallbackIndex
    }
    val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
    return visibleItems
        .minByOrNull { item ->
            abs((item.offset + (item.size / 2)) - viewportCenter)
        }
        ?.index ?: fallbackIndex
}
