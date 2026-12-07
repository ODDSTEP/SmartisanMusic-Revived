package com.smartisan.music.ui.playback

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.smartisan.music.R
import com.smartisan.music.diagnostics.AppLog
import com.smartisan.music.playback.EmbeddedLyrics
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.delay

@Composable
internal fun PlaybackVisualStage(
    currentVisualPage: PlaybackVisualPage,
    coverPositionMs: Long,
    lyricsPositionMs: Long,
    durationMs: Long,
    scratchEnabled: Boolean,
    hidePlayerAxisEnabled: Boolean,
    moreIconAsLyrics: Boolean,
    albumArtwork: ImageBitmap?,
    keepLyricsScreenAwake: Boolean,
    embeddedLyrics: EmbeddedLyrics?,
    fallbackLyricsLines: List<String>,
    hasMediaItem: Boolean,
    isPlaying: Boolean,
    coverDragMode: CoverDragMode,
    previewPositionMs: Long?,
    needlePreviewRotationDegrees: Float?,
    needleParkedOutside: Boolean,
    discManualRotationOffsetDegrees: Float,
    mediaId: String?,
    onMoreClick: () -> Unit,
    onVisualPageToggle: () -> Unit,
    onKeepLyricsScreenAwakeToggle: () -> Unit,
    onDiscScratchStart: () -> Unit,
    onDiscScratchMotion: (Long, Float) -> Unit,
    onDiscScratchPositionChange: (Long, Float) -> Unit,
    onDiscScratchEnd: (Long, Float) -> Unit,
    onDiscScratchCancel: () -> Unit,
    onNeedleSeekStart: (Float, Long?) -> Unit,
    onNeedleSeekPositionChange: (Float, Long?) -> Unit,
    onNeedleSeekEnd: (Float, Long?) -> Unit,
    onNeedleSeekCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onTurntableWidthChanged: (Dp) -> Unit = {},
) {
    BoxWithConstraints(
        modifier = modifier,
        contentAlignment = Alignment.TopCenter,
    ) {
        val turntableWidth = playbackVisualStageWidth(maxWidth, maxHeight)
        if (turntableWidth <= 0.dp) {
            return@BoxWithConstraints
        }
        LaunchedEffect(turntableWidth) {
            onTurntableWidthChanged(turntableWidth)
        }
        val scale = turntableWidth.value / OriginalTurntableBaseWidthDp
        // [V193·未雨绸缪] 布局抖动可观测性：6.3 的根因是"容器高度每帧微抖 1px → scale 跟着抖 →
        // 手势协程被取消"，但此前日志只有 DiscTouch DOWN 里顺带记的 scale，抖动本身没有任何打点，
        // 只能靠多次 DOWN 的 scale 值事后反推。这里在尺寸计算处直接监测：
        //  · 连续小幅变化（≤4px 的 1~2px 抖动）计入一次突发，首帧打 State 详细现场；
        //  · 突发静默 400ms 后打一条汇总（共抖 N 次 / 峰值幅度 / scale 区间），避免逐帧刷屏（护栏日志降噪）；
        //  · 大幅变化（进页面/切页/转屏）视为正常重排，只重置不报抖动。
        val jitterTracker = remember { TurntableJitterTracker() }
        LaunchedEffect(maxWidth, maxHeight, turntableWidth) {
            jitterTracker.observe(
                widthPx = maxWidth.value,
                heightPx = maxHeight.value,
                scale = scale,
                nowMs = android.os.SystemClock.elapsedRealtime(),
            )
        }
        val turntableHeight = turntableWidth * PlaybackTurntableHeightToWidthRatio
        val moreButtonMargin = 12.dp * scale
        val moreButtonTopMargin = 38.dp * scale
        val actionButtonSize = PlaybackActionButtonSize * scale
        val isLyricsPage = currentVisualPage == PlaybackVisualPage.Lyrics

        // [护栏 G-40·1.4.8 落地] 唱盘视觉组（唱盘/唱针/更多按钮）整体下移到约 44% 屏高，
        // 回到最早版本的位置。用 offset 只改绘制位置、不改测量尺寸 → 唱盘大小不受影响。
        Box(
            modifier =
                Modifier.width(turntableWidth)
                    .offset(y = PlaybackVisualStageAnchorOffsetY)
                    // [V191] 视觉组高度与宽度计算用同一个自适应高度比，确保测量=绘制、不溢出。
                    .height(turntableWidth * playbackVisualStageHeightRatio(maxHeight.value))
        ) {
            PressedDrawableButton(
                // [V167] 用户明确要求：只有「大播放页正在查看歌词」时，三点键才变歌词键；
                // 非歌词页一律保持原「更多」菜单。V166 曾一刀切替换，属未按要求做。
                // 图标用 sun_btn 同款圆底合成，颜色/透明度/大小与屏幕常亮键完全一致。
                normalRes = if (moreIconAsLyrics && isLyricsPage) R.drawable.more_lyrics_btn else R.drawable.more_btn,
                pressedRes = if (moreIconAsLyrics && isLyricsPage) R.drawable.more_lyrics_btn_down else R.drawable.more_btn_down,
                contentDescription = stringResource(
                    if (moreIconAsLyrics && isLyricsPage) R.string.player_more_as_lyrics else R.string.player_more_actions
                ),
                modifier =
                    Modifier.align(Alignment.TopStart)
                        .zIndex(2f)
                        .padding(start = moreButtonMargin, top = moreButtonTopMargin)
                        .size(actionButtonSize),
                onClick = onMoreClick,
            )
            // [1.4.45·图2 布局] 常亮键与 more 键严格轴对称、同构：
            // 旧实现给常亮键加了 scaleIn(0.92)/scaleOut，切换歌词页时会缩放，视觉上
            // 与左上裸 more 键大小不一；且 size 写在内层按钮、对齐链外层没有 size，
            // 结构与 more 键不同。现在只保留 fadeIn/fadeOut，并把 .size(actionButtonSize)
            // 与 padding/align 放在同一条 modifier 链上，和 more 键完全镜像——
            // 两者边框同为 actionButtonSize、到唱盘中线距离相同，切换时不再缩放。
            AnimatedVisibility(
                visible = isLyricsPage,
                enter =
                    fadeIn(
                        animationSpec =
                            tween(
                                durationMillis = PlaybackVisualPageEnterDurationMillis,
                                delayMillis = PlaybackLyricsActionEnterDelayMillis,
                                easing = PlaybackControlEasing,
                            )
                    ),
                exit =
                    fadeOut(
                        animationSpec =
                            tween(
                                durationMillis = PlaybackVisualPageExitDurationMillis,
                                easing = PlaybackControlEasing,
                            )
                    ),
                modifier =
                    Modifier.align(Alignment.TopEnd)
                        .zIndex(2f)
                        .padding(end = moreButtonMargin, top = moreButtonTopMargin)
                        .size(actionButtonSize),
            ) {
                val screenSwitchNormalRes =
                    if (keepLyricsScreenAwake) {
                        R.drawable.sun_btn_on
                    } else {
                        R.drawable.sun_btn_off
                    }
                val screenSwitchPressedRes =
                    if (keepLyricsScreenAwake) {
                        R.drawable.sun_btn_on_down
                    } else {
                        R.drawable.sun_btn_off_down
                    }
                PressedDrawableButton(
                    normalRes = screenSwitchNormalRes,
                    pressedRes = screenSwitchPressedRes,
                    contentDescription = stringResource(R.string.always_on),
                    modifier = Modifier.fillMaxSize(),
                    onClick = onKeepLyricsScreenAwakeToggle,
                )
            }
            Box(
                modifier =
                    Modifier.align(Alignment.TopCenter)
                        .width(turntableWidth)
                        .height(turntableHeight),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = currentVisualPage,
                    transitionSpec = {
                        playbackVisualPageTransform(
                            enteringLyrics = targetState == PlaybackVisualPage.Lyrics
                        )
                    },
                    label = "playbackVisualPage",
                    modifier = Modifier.matchParentSize(),
                ) { targetPage ->
                    when (targetPage) {
                        PlaybackVisualPage.Cover ->
                            PlaybackCoverPage(
                                turntableWidth = turntableWidth,
                                scale = scale,
                                currentPositionMs = coverPositionMs,
                                durationMs = durationMs,
                                scratchEnabled = scratchEnabled,
                                hidePlayerAxisEnabled = hidePlayerAxisEnabled,
                                albumArtwork = albumArtwork,
                                hasMediaItem = hasMediaItem,
                                isPlaying = isPlaying,
                                coverDragMode = coverDragMode,
                                previewPositionMs = previewPositionMs,
                                needlePreviewRotationDegrees = needlePreviewRotationDegrees,
                                needleParkedOutside = needleParkedOutside,
                                discManualRotationOffsetDegrees = discManualRotationOffsetDegrees,
                                mediaId = mediaId,
                                onVisualPageToggle = onVisualPageToggle,
                                onDiscScratchStart = onDiscScratchStart,
                                onDiscScratchMotion = onDiscScratchMotion,
                                onDiscScratchPositionChange = onDiscScratchPositionChange,
                                onDiscScratchEnd = onDiscScratchEnd,
                                onDiscScratchCancel = onDiscScratchCancel,
                                onNeedleSeekStart = onNeedleSeekStart,
                                onNeedleSeekPositionChange = onNeedleSeekPositionChange,
                                onNeedleSeekEnd = onNeedleSeekEnd,
                                onNeedleSeekCancel = onNeedleSeekCancel,
                                modifier = Modifier.matchParentSize(),
                            )

                        PlaybackVisualPage.Lyrics ->
                            PlaybackLyricsPage(
                                mediaId = mediaId,
                                lyrics = embeddedLyrics,
                                fallbackLyricsLines = fallbackLyricsLines,
                                currentPositionMs = lyricsPositionMs,
                                onVisualPageToggle = onVisualPageToggle,
                                modifier = Modifier.matchParentSize(),
                            )
                    }
                }
            }
        }
    }
}

private fun playbackVisualStageWidth(maxWidth: Dp, maxHeight: Dp): Dp {
    // [V185·16:9 矮屏布局] 唱盘整体有 offset(y = PlaybackVisualStageAnchorOffsetY) 下移，
    // offset 只改绘制位置、不改测量高度。矮屏（如 16:9）上唱盘宽度由高度决定，
    // 若不先从可用高度里扣掉这段 offset，唱盘底部会超出可用区域、压住底部控制区/进度条，
    // 就是用户说的"16:9 设备上大播放页元素布局出乱子"。
    // 计算宽度前预留 offset 高度：唱盘高度 + offset ≤ 可用高度，任何屏高都不溢出。
    // 宽屏上宽度仍由 maxWidth 决定，此改动无影响（只有矮屏才缩短高度绑定宽度）。
    val usableHeight = (maxHeight - PlaybackVisualStageAnchorOffsetY).coerceAtLeast(0.dp)
    // [V191·矮屏自适应·治本] 高度比改为随可用高度自适应：宽屏保持原 1.135（观感不变），
    // 矮屏收紧唱盘视觉组的额外留白（52dp→最低34dp），把空间让给唱盘本体，
    // 使 16:9/16:10/4:3 上唱盘尽量大。唱盘本体高度、唱针绘制范围都不变，只压留白。
    val heightBoundWidth = usableHeight.value / playbackVisualStageHeightRatio(maxHeight.value)
    val width =
        minOf(maxWidth.value, heightBoundWidth).takeIf { it.isFinite() }?.coerceAtLeast(0f) ?: 0f
    return width.dp
}

// 唱盘本体高度/宽度固定（近正方形）。
private const val PlaybackTurntableHeightToWidthRatio = 356.5938f / OriginalTurntableBaseWidthDp
// [V191] 唱盘视觉组的额外留白（给 more 键/唱针投影/呼吸空间）：
// 宽屏用满额 52dp（=本项目宽屏原观感，实测 20:9 观感不变），矮屏收紧到最低 34dp，
// 中间按可用高度线性插值。注意：本适配只以本项目实测与用户确认为准，不以任何外部仓库为标杆。
private const val PlaybackVisualStageExtraHeightBaseDp = 52f
private const val PlaybackVisualStageExtraHeightMinDp = 34f
private const val PlaybackVisualStageFullReserveHeightDp = 520f
private const val PlaybackVisualStageTightReserveHeightDp = 300f

private fun playbackVisualStageHeightRatio(maxHeightDp: Float): Float {
    val t =
        ((maxHeightDp - PlaybackVisualStageTightReserveHeightDp) /
            (PlaybackVisualStageFullReserveHeightDp - PlaybackVisualStageTightReserveHeightDp))
            .coerceIn(0f, 1f)
    val extra =
        PlaybackVisualStageExtraHeightMinDp +
            (PlaybackVisualStageExtraHeightBaseDp - PlaybackVisualStageExtraHeightMinDp) * t
    return (356.5938f + extra) / OriginalTurntableBaseWidthDp
}

private fun playbackVisualPageTransform(enteringLyrics: Boolean): ContentTransform {
    val enterOffsetDirection = if (enteringLyrics) 1 else -1
    val exitOffsetDirection = if (enteringLyrics) -1 else 1
    val enterScale = if (enteringLyrics) 0.985f else 1.015f
    val exitScale = if (enteringLyrics) 1.015f else 0.985f
    val enter =
        fadeIn(
            animationSpec =
                tween(
                    durationMillis = PlaybackVisualPageEnterDurationMillis,
                    delayMillis = PlaybackVisualPageEnterDelayMillis,
                    easing = PlaybackControlEasing,
                )
        ) +
            scaleIn(
                initialScale = enterScale,
                animationSpec =
                    tween(
                        durationMillis = PlaybackVisualPageEnterDurationMillis,
                        delayMillis = PlaybackVisualPageEnterDelayMillis,
                        easing = PlaybackControlEasing,
                    ),
            ) +
            slideInVertically(
                animationSpec =
                    tween(
                        durationMillis = PlaybackVisualPageEnterDurationMillis,
                        delayMillis = PlaybackVisualPageEnterDelayMillis,
                        easing = PlaybackControlEasing,
                    )
            ) { fullHeight ->
                enterOffsetDirection * (fullHeight / 36)
            }
    val exit =
        fadeOut(
            animationSpec =
                tween(
                    durationMillis = PlaybackVisualPageExitDurationMillis,
                    easing = PlaybackControlEasing,
                )
        ) +
            scaleOut(
                targetScale = exitScale,
                animationSpec =
                    tween(
                        durationMillis = PlaybackVisualPageExitDurationMillis,
                        easing = PlaybackControlEasing,
                    ),
            ) +
            slideOutVertically(
                animationSpec =
                    tween(
                        durationMillis = PlaybackVisualPageExitDurationMillis,
                        easing = PlaybackControlEasing,
                    )
            ) { fullHeight ->
                exitOffsetDirection * (fullHeight / 42)
            }

    return enter togetherWith exit
}

@Composable
private fun PlaybackCoverPage(
    turntableWidth: Dp,
    scale: Float,
    currentPositionMs: Long,
    durationMs: Long,
    scratchEnabled: Boolean,
    hidePlayerAxisEnabled: Boolean,
    albumArtwork: ImageBitmap?,
    hasMediaItem: Boolean,
    isPlaying: Boolean,
    coverDragMode: CoverDragMode,
    previewPositionMs: Long?,
    needlePreviewRotationDegrees: Float?,
    needleParkedOutside: Boolean,
    discManualRotationOffsetDegrees: Float,
    mediaId: String?,
    onVisualPageToggle: () -> Unit,
    onDiscScratchStart: () -> Unit,
    onDiscScratchMotion: (Long, Float) -> Unit,
    onDiscScratchPositionChange: (Long, Float) -> Unit,
    onDiscScratchEnd: (Long, Float) -> Unit,
    onDiscScratchCancel: () -> Unit,
    onNeedleSeekStart: (Float, Long?) -> Unit,
    onNeedleSeekPositionChange: (Float, Long?) -> Unit,
    onNeedleSeekEnd: (Float, Long?) -> Unit,
    onNeedleSeekCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val progress =
        durationMs
            .takeIf { it > 0L }
            ?.let { currentPositionMs.toFloat() / it.toFloat() }
            ?.coerceIn(0f, 1f) ?: 0f
    val targetNeedleRotation =
        needlePreviewRotationDegrees
            ?: run {
                if (hasMediaItem && !(needleParkedOutside && !isPlaying)) {
                    NeedlePlaybackStartRotationDegrees + (progress * NeedlePlaybackSweepDegrees)
                } else {
                    NeedleRestRotationDegrees
                }
            }

    val needleAnimatable = remember { Animatable(targetNeedleRotation) }
    val needleSeekDragging = coverDragMode == CoverDragMode.NeedleSeek
    var needleLiftHeldAfterSeek by remember { mutableStateOf(false) }

    LaunchedEffect(needleSeekDragging, needleParkedOutside) {
        if (needleSeekDragging) {
            needleLiftHeldAfterSeek = true
            return@LaunchedEffect
        }
        if (needleLiftHeldAfterSeek && !needleParkedOutside) {
            delay(NeedleLiftHoldAfterReleaseMs)
        }
        needleLiftHeldAfterSeek = false
    }

    val needleLiftFraction by
        animateFloatAsState(
            targetValue = if (needleSeekDragging || needleLiftHeldAfterSeek) 1f else 0f,
            animationSpec = tween(if (needleSeekDragging || needleLiftHeldAfterSeek) 125 else 250),
            label = "needleLiftFraction",
        )

    LaunchedEffect(mediaId, targetNeedleRotation, needleSeekDragging) {
        if (needleSeekDragging) {
            needleAnimatable.snapTo(targetNeedleRotation)
        } else {
            needleAnimatable.animateTo(targetNeedleRotation, animationSpec = tween(220))
        }
    }

    val needleRotation = needleAnimatable.value
    val density = LocalDensity.current
    val densityPxPerDp = density.density
    // [V189·6.3 16:9 唱盘触摸全无反应·根治] 几何量绝不进 pointerInput 的 key。
    // 16:9 矮屏唱盘宽度绑 maxHeight，大播放页高度每帧微抖 1dp → scale 在 0.749/0.750
    // 间反复跳；旧代码把 scale/densityPxPerDp 塞进 key，key 一变就取消正在进行的
    // awaitEachGesture 协程，DOWN 打点进来了却永远走不到抬手判定与 scratch/切歌词。
    // 20:9 屏宽度绑稳定的 maxWidth、scale 不抖，所以正常。改用 rememberUpdatedState
    // 在手势内部读最新值，key 只留语义开关——此修法与分辨率无关，16:10/4:3/平板横屏通吃。
    val latestDensityPxPerDp by rememberUpdatedState(densityPxPerDp)
    val latestScale by rememberUpdatedState(scale)
    var discSize by remember { mutableStateOf(IntSize.Zero) }
    val latestDiscSize by rememberUpdatedState(discSize)
    val latestVisualPageToggle by rememberUpdatedState(onVisualPageToggle)
    val scratchAvailable by rememberUpdatedState(scratchEnabled && durationMs > 0L)
    val needleSeekAvailable by
        rememberUpdatedState(scratchEnabled && hasMediaItem && durationMs > 0L)
    val latestNeedleRotation by rememberUpdatedState(needleRotation)
    val latestPositionMs by rememberUpdatedState(currentPositionMs)
    val latestDurationMs by rememberUpdatedState(durationMs)
    val latestDiscScratchStart by rememberUpdatedState(onDiscScratchStart)
    val latestDiscScratchMotion by rememberUpdatedState(onDiscScratchMotion)
    val latestDiscScratchPositionChange by rememberUpdatedState(onDiscScratchPositionChange)
    val latestDiscScratchEnd by rememberUpdatedState(onDiscScratchEnd)
    val latestDiscScratchCancel by rememberUpdatedState(onDiscScratchCancel)
    val latestNeedleSeekStart by rememberUpdatedState(onNeedleSeekStart)
    val latestNeedleSeekPositionChange by rememberUpdatedState(onNeedleSeekPositionChange)
    val latestNeedleSeekEnd by rememberUpdatedState(onNeedleSeekEnd)
    val latestNeedleSeekCancel by rememberUpdatedState(onNeedleSeekCancel)
    val discRunning = isPlaying && coverDragMode == CoverDragMode.None && previewPositionMs == null
    val discRotationCycleDurationMs =
        if (coverDragMode == CoverDragMode.DiscScratch) {
            ScratchCycleDurationMs
        } else {
            PlaybackDiscCycleDurationMs.toFloat()
        }

    Box(modifier = modifier) {
        PlaybackTurntableDisc(
            albumArtwork = albumArtwork,
            running = discRunning,
            rotationCycleDurationMs = discRotationCycleDurationMs,
            manualRotationOffsetDegrees = discManualRotationOffsetDegrees,
            hidePlayerAxisEnabled = hidePlayerAxisEnabled,
            turntableWidth = turntableWidth,
            modifier = Modifier.matchParentSize(),
        )
        Box(
            modifier =
                Modifier.matchParentSize()
                    .onSizeChanged { discSize = it }
                    .zIndex(3f)
                    // [V189·根治] key 只留语义开关，绝不放会随布局微抖的几何量。
                    .pointerInput(scratchAvailable, needleSeekAvailable) {
                        val tapTouchSlop = viewConfiguration.touchSlop
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false)
                            val size = latestDiscSize
                            val center = discCenter(size)
                            val radius = discRadius(size)
                            val withinNeedleSeekRegion =
                                needleSeekAvailable &&
                                    isWithinNeedleSeekRegion(
                                        point = down.position,
                                        containerSize = size,
                                        densityPxPerDp = latestDensityPxPerDp,
                                        turntableScale = latestScale,
                                        rotationDegrees = latestNeedleRotation,
                                    )
                            val withinScratchRegion =
                                scratchAvailable &&
                                    isWithinScratchRegion(down.position, center, radius)
                            val dragMode =
                                when {
                                    withinNeedleSeekRegion -> CoverDragMode.NeedleSeek
                                    withinScratchRegion -> CoverDragMode.DiscScratch
                                    else -> CoverDragMode.None
                                }
                            // [V187·16:9触摸定位] 用户实测 16:9 小手机点唱盘全无反应、20:9 正常。
                            // 触摸路径原本零打点，无法定位。这里在每次 DOWN 打一条：
                            // 尺寸(size)、点击位置、半径、判定模式、开关态——下次复测日志即可判定
                            // 是"点击没进来"还是"判定成打碟/唱针却没动作"。低频（仅按下时）不刷屏。
                            val gestureTrace = AppLog.LastUserAction.record("DiscTouch.DOWN")
                            AppLog.i(
                                "DiscTouch",
                                "DOWN trace=$gestureTrace size=${size.width}x${size.height} " +
                                    "center=(${center.x.toInt()},${center.y.toInt()}) " +
                                    "r=${radius.toInt()} pt=(${down.position.x.toInt()},${down.position.y.toInt()}) " +
                                    "mode=$dragMode scratchAvail=$scratchAvailable needleAvail=$needleSeekAvailable " +
                                    "scale=${"%.3f".format(latestScale)}",
                            )

                            // [V193·未雨绸缪] 手势协程被取消是 6.3 的根因（pointerInput key 变化 →
                            // awaitEachGesture 协程取消 → awaitPointerEvent 抛 CancellationException →
                            // 三个分支都走不到正常结束）。此前 DOWN 有打点、取消零打点，只能靠"DOWN 之后
                            // 没有 TAP/End"事后反推。这里显式捕获取消并打一条，trace 与 DOWN 对齐；
                            // 捕获后必须重抛，否则破坏 Compose 的结构化并发取消语义。
                            try {
                                when (dragMode) {
                                CoverDragMode.None -> {
                                    val initialPosition = down.position
                                    var finalPosition = initialPosition
                                    var maxMoveDistance = 0f
                                    val pointerId = down.id
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change =
                                            event.changes.firstOrNull { it.id == pointerId }
                                                ?: break
                                        finalPosition = change.position
                                        val moveDistance =
                                            distanceBetween(initialPosition, finalPosition)
                                        if (moveDistance > maxMoveDistance) {
                                            maxMoveDistance = moveDistance
                                        }
                                        if (!change.pressed) {
                                            if (
                                                maxMoveDistance <= tapTouchSlop &&
                                                    isDiscTapWithinSlop(
                                                        initialPosition = initialPosition,
                                                        finalPosition = finalPosition,
                                                        maxMoveDistance = maxMoveDistance,
                                                        center = center,
                                                        radius = radius,
                                                        tapTouchSlop = tapTouchSlop,
                                                    )
                                            ) {
                                                AppLog.i("DiscTouch", "TAP→切歌词 mode=None")
                                                latestVisualPageToggle()
                                            }
                                            break
                                        }
                                    }
                                }

                                CoverDragMode.DiscScratch -> {
                                    val initialPosition = down.position
                                    var finalPosition = initialPosition
                                    var maxMoveDistance = 0f
                                    var scratchPositionMs = 0L
                                    var lastAngleDegrees = angleDegrees(initialPosition, center)
                                    var lastMotionUptimeMs = down.uptimeMillis
                                    var lastAngularVelocityDegreesPerSecond = 0f
                                    var lastScratchDirection = 0
                                    val scratchMotionSamples = ArrayDeque<ScratchMotionSample>()
                                    val pointerId = down.id
                                    var scratchStarted = false
                                    var cancelled = true
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change =
                                            event.changes.firstOrNull { it.id == pointerId }
                                        if (change == null) {
                                            break
                                        }
                                        finalPosition = change.position
                                        maxMoveDistance =
                                            max(
                                                maxMoveDistance,
                                                distanceBetween(initialPosition, finalPosition),
                                            )
                                        if (!change.pressed) {
                                            if (scratchStarted) {
                                                latestDiscScratchEnd(
                                                    scratchPositionMs,
                                                    scratchReleaseVelocityDegreesPerSecond(
                                                        angularVelocityDegreesPerSecond =
                                                            lastAngularVelocityDegreesPerSecond,
                                                        pixelFlingVelocityDegreesPerSecond =
                                                            scratchPixelFlingVelocityDegreesPerSecond(
                                                                samples = scratchMotionSamples,
                                                                releasePosition = change.position,
                                                                releaseUptimeMs =
                                                                    change.uptimeMillis,
                                                            ),
                                                        releaseDelayMs =
                                                            change.uptimeMillis -
                                                                lastMotionUptimeMs,
                                                        directionHint = lastScratchDirection,
                                                    ),
                                                )
                                                change.consume()
                                            } else if (
                                                isDiscTapWithinSlop(
                                                    initialPosition = initialPosition,
                                                    finalPosition = finalPosition,
                                                    maxMoveDistance = maxMoveDistance,
                                                    center = center,
                                                    radius = radius,
                                                    tapTouchSlop = tapTouchSlop,
                                                )
                                            ) {
                                                AppLog.i("DiscTouch", "TAP→切歌词 mode=DiscScratch未拖动")
                                                latestVisualPageToggle()
                                            }
                                            cancelled = false
                                            break
                                        }
                                        if (!scratchStarted) {
                                            if (maxMoveDistance <= tapTouchSlop) {
                                                continue
                                            }
                                            scratchStarted = true
                                            scratchPositionMs =
                                                scratchStartPosition(
                                                    positionMs = latestPositionMs,
                                                    durationMs = latestDurationMs,
                                                )
                                            lastAngleDegrees = angleDegrees(change.position, center)
                                            lastMotionUptimeMs = change.uptimeMillis
                                            lastAngularVelocityDegreesPerSecond = 0f
                                            lastScratchDirection = 0
                                            scratchMotionSamples.clear()
                                            recordScratchMotionSample(
                                                samples = scratchMotionSamples,
                                                position = change.position,
                                                uptimeMs = change.uptimeMillis,
                                            )
                                            latestDiscScratchStart()
                                            latestDiscScratchPositionChange(scratchPositionMs, 0f)
                                            change.consume()
                                            continue
                                        }

                                        val currentAngle = angleDegrees(change.position, center)
                                        val deltaAngle =
                                            normalizeAngleDelta(currentAngle - lastAngleDegrees)
                                                .coerceIn(
                                                    -ScratchMaxAngleStepDegrees,
                                                    ScratchMaxAngleStepDegrees,
                                                )
                                        lastAngleDegrees = currentAngle
                                        val deltaTimeMs =
                                            (change.uptimeMillis - lastMotionUptimeMs)
                                                .coerceAtLeast(1L)
                                        lastAngularVelocityDegreesPerSecond =
                                            (deltaAngle * 1_000f / deltaTimeMs.toFloat()).coerceIn(
                                                -ScratchVelocityMaxDegreesPerSecond,
                                                ScratchVelocityMaxDegreesPerSecond,
                                            )
                                        if (deltaAngle != 0f) {
                                            lastScratchDirection = if (deltaAngle < 0f) -1 else 1
                                        }
                                        lastMotionUptimeMs = change.uptimeMillis
                                        recordScratchMotionSample(
                                            samples = scratchMotionSamples,
                                            position = change.position,
                                            uptimeMs = change.uptimeMillis,
                                        )

                                        val targetPosition =
                                            scratchPositionAfterAngle(
                                                positionMs = scratchPositionMs,
                                                deltaAngleDegrees = deltaAngle,
                                                durationMs = latestDurationMs,
                                            )
                                        latestDiscScratchMotion(targetPosition, deltaAngle)
                                        if (targetPosition != scratchPositionMs) {
                                            scratchPositionMs = targetPosition
                                            latestDiscScratchPositionChange(
                                                targetPosition,
                                                deltaAngle,
                                            )
                                        }
                                        change.consume()
                                    }
                                    if (cancelled && scratchStarted) {
                                        latestDiscScratchCancel()
                                    }
                                }

                                CoverDragMode.NeedleSeek -> {
                                    val initialPosition = down.position
                                    var maxMoveDistance = 0f
                                    var needleRotationDegrees =
                                        latestNeedleRotation.coerceIn(
                                            NeedleRestRotationDegrees,
                                            NeedlePlaybackEndRotationDegrees,
                                        )
                                    var needlePositionMs =
                                        needleSeekPositionFromRotation(
                                            rotationDegrees = needleRotationDegrees,
                                            durationMs = latestDurationMs,
                                        )
                                    var needleSeekHadPlayablePosition = needlePositionMs != null
                                    var needlePivot =
                                        playbackNeedleGeometry(
                                                containerSize = size,
                                                densityPxPerDp = latestDensityPxPerDp,
                                                turntableScale = latestScale,
                                                rotationDegrees = needleRotationDegrees,
                                            )
                                            .pivot
                                    var lastNeedleAngleDegrees =
                                        angleDegrees(initialPosition, needlePivot)
                                    val pointerId = down.id
                                    var needleSeekStarted = false
                                    var cancelled = true
                                    val outsideActivationDistancePx =
                                        NeedleSeekOutsideActivationDistanceDp * latestDensityPxPerDp
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change =
                                            event.changes.firstOrNull { it.id == pointerId }
                                        if (change == null) {
                                            break
                                        }
                                        maxMoveDistance =
                                            max(
                                                maxMoveDistance,
                                                distanceBetween(initialPosition, change.position),
                                            )
                                        if (!change.pressed) {
                                            if (needleSeekStarted) {
                                                if (
                                                    needleSeekHadPlayablePosition ||
                                                        needlePositionMs != null
                                                ) {
                                                    latestNeedleSeekEnd(
                                                        needleRotationDegrees,
                                                        needlePositionMs,
                                                    )
                                                } else {
                                                    latestNeedleSeekCancel()
                                                }
                                                change.consume()
                                            }
                                            cancelled = false
                                            break
                                        }
                                        if (!needleSeekStarted) {
                                            if (maxMoveDistance <= tapTouchSlop) {
                                                continue
                                            }
                                            val candidateNeedleAngleDegrees =
                                                angleDegrees(change.position, needlePivot)
                                            val candidateDeltaNeedleAngle =
                                                normalizeAngleDelta(
                                                        candidateNeedleAngleDegrees -
                                                            lastNeedleAngleDegrees
                                                    )
                                                    .coerceIn(
                                                        -ScratchMaxAngleStepDegrees,
                                                        ScratchMaxAngleStepDegrees,
                                                    )
                                            val candidateNeedleRotationDegrees =
                                                (needleRotationDegrees + candidateDeltaNeedleAngle)
                                                    .coerceIn(
                                                        NeedleRestRotationDegrees,
                                                        NeedlePlaybackEndRotationDegrees,
                                                    )
                                            val candidateNeedlePositionMs =
                                                needleSeekPositionFromRotation(
                                                    rotationDegrees =
                                                        candidateNeedleRotationDegrees,
                                                    durationMs = latestDurationMs,
                                                )
                                            if (
                                                !shouldStartNeedleSeekDrag(
                                                    initialPositionMs = needlePositionMs,
                                                    candidatePositionMs = candidateNeedlePositionMs,
                                                    maxMoveDistance = maxMoveDistance,
                                                    outsideActivationDistancePx =
                                                        outsideActivationDistancePx,
                                                )
                                            ) {
                                                continue
                                            }
                                            needleSeekStarted = true
                                            needlePivot =
                                                playbackNeedleGeometry(
                                                        containerSize = size,
                                                        densityPxPerDp = latestDensityPxPerDp,
                                                        turntableScale = latestScale,
                                                        rotationDegrees =
                                                            candidateNeedleRotationDegrees,
                                                    )
                                                    .pivot
                                            needleRotationDegrees = candidateNeedleRotationDegrees
                                            needlePositionMs = candidateNeedlePositionMs
                                            if (needlePositionMs != null) {
                                                needleSeekHadPlayablePosition = true
                                            }
                                            lastNeedleAngleDegrees =
                                                angleDegrees(change.position, needlePivot)
                                            latestNeedleSeekStart(
                                                needleRotationDegrees,
                                                needlePositionMs,
                                            )
                                            change.consume()
                                            continue
                                        }

                                        val currentNeedleAngleDegrees =
                                            angleDegrees(change.position, needlePivot)
                                        val deltaNeedleAngle =
                                            normalizeAngleDelta(
                                                    currentNeedleAngleDegrees -
                                                        lastNeedleAngleDegrees
                                                )
                                                .coerceIn(
                                                    -ScratchMaxAngleStepDegrees,
                                                    ScratchMaxAngleStepDegrees,
                                                )
                                        lastNeedleAngleDegrees = currentNeedleAngleDegrees
                                        needleRotationDegrees =
                                            (needleRotationDegrees + deltaNeedleAngle).coerceIn(
                                                NeedleRestRotationDegrees,
                                                NeedlePlaybackEndRotationDegrees,
                                            )
                                        needlePositionMs =
                                            needleSeekPositionFromRotation(
                                                rotationDegrees = needleRotationDegrees,
                                                durationMs = latestDurationMs,
                                            )
                                        if (needlePositionMs != null) {
                                            needleSeekHadPlayablePosition = true
                                        }
                                        latestNeedleSeekPositionChange(
                                            needleRotationDegrees,
                                            needlePositionMs,
                                        )
                                        change.consume()
                                    }
                                    if (cancelled && needleSeekStarted) {
                                        latestNeedleSeekCancel()
                                    }
                                }
                                }
                            } catch (e: kotlinx.coroutines.CancellationException) {
                                // [V193] 手势被外部取消（key 变化/页面销毁）：决定性证据， correlates 到 DOWN 的 trace。
                                // 常见诱因：pointerInput key 里的几何量抖动、页面重组、切歌重建。重抛保持取消语义。
                                AppLog.state(
                                    "DiscTouch",
                                    "手势协程被取消（未完成）",
                                    "PlaybackTurntableStage.awaitEachGesture",
                                    mapOf(
                                        "trace" to gestureTrace,
                                        "mode" to dragMode.name,
                                        "scale" to "%.4f".format(latestScale),
                                        "reason" to (e.message ?: "-"),
                                    ),
                                )
                                throw e
                            }
                        }
                    }
        )
        OriginalNeedleStack(
            needleRotation = needleRotation,
            needleLiftFraction = needleLiftFraction,
            scale = scale,
            modifier = Modifier.matchParentSize().zIndex(2f),
        )
    }
}

@Composable
private fun PlaybackLyricsPage(
    mediaId: String?,
    lyrics: EmbeddedLyrics?,
    fallbackLyricsLines: List<String>,
    currentPositionMs: Long,
    onVisualPageToggle: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestVisualPageToggle by rememberUpdatedState(onVisualPageToggle)
    PlaybackLyricsOverlay(
        mediaId = mediaId,
        lyrics = lyrics,
        fallbackLines = fallbackLyricsLines,
        currentPositionMs = currentPositionMs,
        modifier =
            modifier.pointerInput(Unit) {
                detectTapGestures(
                    onTap = {
                        latestVisualPageToggle()
                    }
                )
            },
    )
}

@Composable
private fun PlaybackTurntableDisc(
    albumArtwork: ImageBitmap?,
    running: Boolean,
    rotationCycleDurationMs: Float,
    manualRotationOffsetDegrees: Float,
    hidePlayerAxisEnabled: Boolean,
    turntableWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val discRotation =
        rememberSmoothDiscRotation(
            running = running,
            cycleDurationMs = rotationCycleDurationMs,
            manualRotationOffsetDegrees = manualRotationOffsetDegrees,
        )

    Box(modifier = modifier) {
        Image(
            painter = painterResource(R.drawable.playing_lp),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.matchParentSize(),
        )
        Image(
            painter = painterResource(R.drawable.playing_cover_lp),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier =
                Modifier.matchParentSize().graphicsLayer {
                    rotationZ = discRotation.value
                },
        )
        if (albumArtwork != null) {
            PlaybackTurntableAlbumArt(
                artwork = albumArtwork,
                turntableWidth = turntableWidth,
                discRotation = discRotation,
                modifier = Modifier.align(Alignment.Center).zIndex(1f),
            )
            if (!hidePlayerAxisEnabled) {
                PlaybackTurntableAxisOverlay(
                    turntableWidth = turntableWidth,
                    modifier = Modifier.align(Alignment.Center).zIndex(1.1f),
                )
            }
        }
    }
}

@Composable
private fun PlaybackTurntableAlbumArt(
    artwork: ImageBitmap,
    turntableWidth: Dp,
    discRotation: State<Float>,
    modifier: Modifier = Modifier,
) {
    Image(
        bitmap = artwork,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier =
            modifier
                .size(turntableWidth * PlaybackAlbumArtDiameterRatio)
                .graphicsLayer {
                    rotationZ = discRotation.value
                }
                .clip(CircleShape),
    )
}

@Composable
private fun PlaybackTurntableAxisOverlay(
    turntableWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val axisBitmap = ImageBitmap.imageResource(id = R.drawable.playing_lp)
    val srcLeft = (axisBitmap.width - PlaybackTurntableAxisSourceDiameterPx) / 2
    val srcTop = (axisBitmap.height - PlaybackTurntableAxisSourceDiameterPx) / 2

    Canvas(
        modifier =
            modifier.size(turntableWidth * PlaybackTurntableAxisDiameterRatio).clip(CircleShape)
    ) {
        drawImage(
            image = axisBitmap,
            srcOffset = IntOffset(srcLeft, srcTop),
            srcSize =
                IntSize(
                    PlaybackTurntableAxisSourceDiameterPx,
                    PlaybackTurntableAxisSourceDiameterPx,
                ),
            dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
        )
    }
}

private data class OriginalNeedleLayoutPx(
    val needleWidthPx: Int,
    val needleHeightPx: Int,
    val needleTopWidthPx: Int,
    val needleTopMarginPx: Int,
    val needleRightMarginPx: Int,
    val needleShadowRightMarginPx: Int,
    val needlePivotXPx: Float,
    val needlePivotYPx: Float,
)

@Composable
private fun OriginalNeedleStack(
    needleRotation: Float,
    needleLiftFraction: Float,
    scale: Float,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val layout =
        remember(scale, density) {
            val metrics = originalNeedleMetrics(scale)
            OriginalNeedleLayoutPx(
                needleWidthPx = with(density) { metrics.widthDp.dp.roundToPx() },
                needleHeightPx = with(density) { metrics.heightDp.dp.roundToPx() },
                needleTopWidthPx = with(density) { metrics.topWidthDp.dp.roundToPx() },
                needleTopMarginPx = with(density) { metrics.topMarginDp.dp.roundToPx() },
                needleRightMarginPx = with(density) { metrics.rightMarginDp.dp.roundToPx() },
                needleShadowRightMarginPx =
                    with(density) {
                        metrics.shadowRightMarginDp.dp.roundToPx()
                    },
                needlePivotXPx = with(density) { metrics.pivotXDp.dp.toPx() },
                needlePivotYPx = with(density) { metrics.pivotYDp.dp.toPx() },
            )
        }
    val base = rememberSmartisanDrawablePainter(R.drawable.playing_stylus_lp_bg_original)
    val shadow = rememberSmartisanDrawablePainter(R.drawable.needle_shadow2)
    val needle = rememberSmartisanDrawablePainter(R.drawable.playing_stylus_lp_original)
    val top = rememberSmartisanDrawablePainter(R.drawable.playing_stylus_lp_top_original)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier) {
        val needleSize = Size(layout.needleWidthPx.toFloat(), layout.needleHeightPx.toFloat())
        val pivot = Offset(layout.needlePivotXPx, layout.needlePivotYPx)
        val liftedScaleY = 1f - ((1f - NeedleLiftScaleY) * needleLiftFraction)
        fun left(width: Int, margin: Int): Float =
            if (rtl) margin.toFloat() else size.width - width - margin
        fun androidx.compose.ui.graphics.drawscope.DrawScope.layer(
            painter: Painter,
            width: Int,
            endMargin: Int,
            rotation: Float = 0f,
            scaleY: Float = 1f,
            fit: Int = 0,
        ) {
            translate(left(width, endMargin), layout.needleTopMarginPx.toFloat()) {
                rotate(rotation, pivot) {
                    scale(1f, scaleY, pivot) {
                        val target = Size(width.toFloat(), needleSize.height)
                        val intrinsic = painter.intrinsicSize
                        if (fit == 0) {
                            with(painter) { draw(target) }
                        } else {
                            val fitScale =
                                minOf(
                                    target.width / intrinsic.width,
                                    target.height / intrinsic.height,
                                )
                            val fitted =
                                Size(intrinsic.width * fitScale, intrinsic.height * fitScale)
                            // ImageView FIT_END/FIT_START align both axes, independent of layout
                            // direction.
                            val dx = if (fit > 0) target.width - fitted.width else 0f
                            val dy = if (fit > 0) target.height - fitted.height else 0f
                            translate(dx, dy) { with(painter) { draw(fitted) } }
                        }
                    }
                }
            }
        }
        layer(base, layout.needleWidthPx, layout.needleRightMarginPx)
        layer(
            shadow,
            layout.needleWidthPx,
            layout.needleShadowRightMarginPx,
            needleRotation - NeedleLiftShadowRotationOffsetDegrees * needleLiftFraction,
            liftedScaleY,
            fit = 1,
        )
        layer(
            needle,
            layout.needleWidthPx,
            layout.needleRightMarginPx,
            needleRotation,
            liftedScaleY,
        )
        layer(top, layout.needleTopWidthPx, layout.needleRightMarginPx, fit = -1)
    }
}

private data class ScratchMotionSample(
    val position: Offset,
    val uptimeMs: Long,
)

private fun scratchReleaseVelocityDegreesPerSecond(
    angularVelocityDegreesPerSecond: Float,
    pixelFlingVelocityDegreesPerSecond: Float,
    releaseDelayMs: Long,
    directionHint: Int,
): Float {
    val recentAngularVelocity =
        if (releaseDelayMs <= ScratchFlingReleaseTimeoutMs) {
            angularVelocityDegreesPerSecond
        } else {
            0f
        }
    val direction =
        when {
            recentAngularVelocity < 0f -> -1
            recentAngularVelocity > 0f -> 1
            directionHint < 0 -> -1
            directionHint > 0 -> 1
            else -> 0
        }
    if (direction == 0) {
        return 0f
    }
    val blendedVelocity =
        (abs(recentAngularVelocity) + pixelFlingVelocityDegreesPerSecond.coerceAtLeast(0f)) / 2f
    if (blendedVelocity < ScratchFlingMinVelocityDegreesPerSecond) {
        return 0f
    }
    val signedVelocity = blendedVelocity * direction
    return signedVelocity.coerceIn(
        -ScratchVelocityMaxDegreesPerSecond,
        ScratchVelocityMaxDegreesPerSecond,
    )
}

private fun recordScratchMotionSample(
    samples: ArrayDeque<ScratchMotionSample>,
    position: Offset,
    uptimeMs: Long,
) {
    samples.addLast(ScratchMotionSample(position, uptimeMs))
    while (
        samples.size > 2 && uptimeMs - samples.first().uptimeMs > ScratchFlingVelocitySampleWindowMs
    ) {
        samples.removeFirst()
    }
}

private fun scratchPixelFlingVelocityDegreesPerSecond(
    samples: ArrayDeque<ScratchMotionSample>,
    releasePosition: Offset,
    releaseUptimeMs: Long,
): Float {
    val sample =
        samples.firstOrNull {
            val ageMs = releaseUptimeMs - it.uptimeMs
            ageMs in ScratchFlingMinVelocitySampleMs..ScratchFlingVelocitySampleWindowMs
        }
            ?: samples.lastOrNull {
                releaseUptimeMs - it.uptimeMs >= ScratchFlingMinVelocitySampleMs
            }
            ?: return 0f

    val deltaTimeMs = (releaseUptimeMs - sample.uptimeMs).coerceAtLeast(1L).toFloat()
    val velocityX = (releasePosition.x - sample.position.x) * 1_000f / deltaTimeMs
    val velocityY = (releasePosition.y - sample.position.y) * 1_000f / deltaTimeMs
    return ((abs(velocityX) + abs(velocityY)) / ScratchPixelFlingDivisor).coerceIn(
        0f,
        ScratchVelocityMaxDegreesPerSecond,
    )
}

/**
 * [V193] 唱盘容器尺寸抖动跟踪器（可观测性，非功能逻辑）。
 *
 * 背景：6.3「16:9 点唱盘全无反应」根因是容器高度每帧微抖 1px → scale 跟着抖 → pointerInput 的
 * key 变化取消手势协程。此前日志只在 DiscTouch DOWN 顺带记 scale，抖动本身零打点，只能靠
 * 多次 DOWN 事后反推。本类在尺寸计算处直接监测抖动并结构化落盘，供真机复测抓现行。
 *
 * 防刷屏（护栏·日志降噪）：连续小幅变化视为「一次抖动突发」，只在突发第一帧打一条 State 详细现场；
 * 突发静默 400ms 后再打一条汇总（抖了几次/scale 区间/最大边变化）。observe 是 suspend，
 * 每次新尺寸变化会取消上一次的静默等待协程（LaunchedEffect key 变化自动取消），天然实现去抖。
 * 大幅变化（进页面/切页/旋转）判定为正常重排，重置计数且不打点。
 */
private class TurntableJitterTracker {
    private var lastW = -1f
    private var lastH = -1f
    private var lastScale = -1f
    private var burstCount = 0
    private var burstScaleMin = Float.MAX_VALUE
    private var burstScaleMax = Float.MIN_VALUE
    private var burstMaxEdgeDelta = 0f
    private var burstReported = false

    suspend fun observe(widthPx: Float, heightPx: Float, scale: Float, nowMs: Long) {
        if (lastW < 0f) { // 首次观测：只记基线
            lastW = widthPx; lastH = heightPx; lastScale = scale
            return
        }
        val dw = abs(widthPx - lastW)
        val dh = abs(heightPx - lastH)
        val small = dw <= JitterSmallDeltaPx && dh <= JitterSmallDeltaPx
        val moved = dw > 0.01f || dh > 0.01f
        if (!moved) {
            lastW = widthPx; lastH = heightPx; lastScale = scale
            return
        }
        if (small) {
            burstCount++
            burstScaleMin = minOf(burstScaleMin, scale)
            burstScaleMax = maxOf(burstScaleMax, scale)
            burstMaxEdgeDelta = maxOf(burstMaxEdgeDelta, dw, dh)
            if (!burstReported) {
                burstReported = true
                AppLog.state(
                    "LayoutJitter",
                    "唱盘容器尺寸抖动开始",
                    "PlaybackTurntableStage.BoxWithConstraints",
                    mapOf(
                        "wPx" to "%.1f".format(widthPx),
                        "hPx" to "%.1f".format(heightPx),
                        "dwPx" to "%.1f".format(dw),
                        "dhPx" to "%.1f".format(dh),
                        "scale" to "%.4f".format(scale),
                        "t" to nowMs,
                    ),
                )
            }
            delay(JitterSilenceMs)
            // 静默窗口内没有新的 observe（被取消则到不了这里）→ 汇总本次突发
            if (burstCount > 1) {
                AppLog.state(
                    "LayoutJitter",
                    "唱盘容器尺寸抖动汇总",
                    "PlaybackTurntableStage.BoxWithConstraints",
                    mapOf(
                        "frames" to burstCount,
                        "scaleRange" to "${"%.4f".format(burstScaleMin)}~${"%.4f".format(burstScaleMax)}",
                        "maxEdgeDeltaPx" to "%.1f".format(burstMaxEdgeDelta),
                        "silentMs" to JitterSilenceMs,
                    ),
                )
            }
            burstCount = 0
            burstScaleMin = Float.MAX_VALUE
            burstScaleMax = Float.MIN_VALUE
            burstMaxEdgeDelta = 0f
            burstReported = false
        } else {
            // 大幅重排（进页面/切页/转屏）：正常现象，只重置基线，不打抖动点。
            burstCount = 0
            burstReported = false
            burstScaleMin = Float.MAX_VALUE
            burstScaleMax = Float.MIN_VALUE
            burstMaxEdgeDelta = 0f
        }
        lastW = widthPx; lastH = heightPx; lastScale = scale
    }

    companion object {
        private const val JitterSmallDeltaPx = 4f // ≤4px 视为微抖（实测 1px 抖动）
        private const val JitterSilenceMs = 400L // 静默窗口：窗口内无新变化才汇总
    }
}
