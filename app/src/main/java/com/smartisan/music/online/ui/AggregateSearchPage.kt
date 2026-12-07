package com.smartisan.music.online.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.online.OnlinePlaybackBridge
import com.smartisan.music.online.OnlineResult
import com.smartisan.music.online.OnlineSource
import com.smartisan.music.online.OnlineTrack
import com.smartisan.music.online.SourceRegistry
import com.smartisan.music.playback.LocalPlaybackController
import com.smartisan.music.ui.components.SmartisanDrawableBackground
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.components.rememberRemoteImageBitmap
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanMarquee
import com.smartisan.music.ui.components.smartisanTextSize
import com.smartisan.music.ui.theme.themedListRowBackground
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [V195·聚合搜索] 一级页面：把 App 内各在线源（原生 + 插件，**排除哔哩哔哩**）的同一关键词
 * 搜索结果聚合到一页，按匹配度排序；每条标注来源平台与粗略位深，默认不去重。
 *
 * 设计对齐 lx-music 的「聚合源」思路：聚合的是**我们自己的各个源**，不是外部平台；
 * 但保留本项目的列表视觉与徽章体系，不引入 SQ/HQ 之类音质黑话。
 *
 * 播放策略：点哪条用哪条所属源播；失败时在同曲候选里自动换源（最多 4 个），
 * 换成功后在提示条里如实说明「已从 X 源播放」。
 */
@Composable
internal fun AggregateSearchPage(
    active: Boolean,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = LocalPlaybackController.current
    val allSources by SourceRegistry.sources.collectAsState()

    // 聚合范围：支持搜索、且不是哔哩哔哩（B站本质是视频站，用户明确不要）。
    val searchSources =
        remember(allSources) {
            allSources.filter {
                OnlineSource.Capability.SEARCH in it.capabilities &&
                    SourceRegistry.platformKeyOf(it) != "bilibili"
            }
        }

    // 与「在线音乐」页同一套注册入口：冷启动直接进聚合页时也能拿到原生源与已装插件源。
    LaunchedEffect(active) {
        if (SourceRegistry.sources.value.isEmpty()) {
            com.smartisan.music.online.SourceBootstrap.ensureRegistered(context.applicationContext)
        }
    }

    var query by remember { mutableStateOf("") }
    var selectedSourceId by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<OnlineTrack>>(emptyList()) }
    var failures by remember { mutableStateOf<List<String>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    var playingKey by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf("") }

    fun sourceName(id: String): String =
        SourceRegistry.get(id)?.displayName ?: id

    fun runSearch() {
        val q = query.trim()
        if (q.isEmpty() || loading) return
        scope.launch {
            loading = true
            searched = true
            results = emptyList()
            failures = emptyList()
            notice = ""
            val targets = searchSources
            if (targets.isEmpty()) {
                loading = false
                notice = "没有可用的搜索源（哔哩哔哩不参与聚合）"
                return@launch
            }
            val outcomes =
                coroutineScope {
                    targets.map { src ->
                        async(Dispatchers.IO) {
                            val outcome =
                                runCatching {
                                    withTimeoutOrNull(8_000) { src.search(q, 0) }
                                }.getOrNull()
                            when (outcome) {
                                null -> Triple(src, emptyList<OnlineTrack>(), "超时")
                                is OnlineResult.Success ->
                                    Triple(src, outcome.data.tracks, null)
                                is OnlineResult.Error ->
                                    Triple(src, emptyList<OnlineTrack>(), outcome.reason)
                                else -> Triple(src, emptyList<OnlineTrack>(), "失败")
                            }
                        }
                    }.awaitAll()
                }
            val merged =
                outcomes.flatMap { it.second }
                    .sortedByDescending { relevanceScore(it, q) }
            results = merged
            failures =
                outcomes.mapNotNull { (src, _, err) ->
                    err?.let { "${src.displayName} 暂不可用（$it）" }
                }
            loading = false
            if (merged.isEmpty() && failures.isEmpty()) {
                notice = "没有搜索到结果"
            }
        }
    }

    suspend fun playOne(track: OnlineTrack): OnlineResult<Int> {
        val source = SourceRegistry.get(track.sourceId)
            ?: return OnlineResult.Error("源不可用：${track.sourceId}")
        val c = controller ?: return OnlineResult.Error("播放器未就绪")
        return OnlinePlaybackBridge.play(
            context = context,
            controller = c,
            request = OnlinePlaybackBridge.PlayRequest(
                tracks = listOf(track),
                startIndex = 0,
                source = source,
            ),
        )
    }

    fun playWithFallback(track: OnlineTrack) {
        if (playingKey != null) return
        scope.launch {
            playingKey = "${track.sourceId}|${track.id}"
            notice = "正在解析播放地址…"
            val first = playOne(track)
            if (first is OnlineResult.Success) {
                notice = "正在播放：${track.title} · ${sourceName(track.sourceId)}"
                playingKey = null
                return@launch
            }
            // 一键换源：同曲候选按匹配度顺序试其它源，最多 4 个。
            val candidates =
                results.asSequence()
                    .filter { it.sourceId != track.sourceId && sameSong(it, track) }
                    .take(4)
                    .toList()
            for (candidate in candidates) {
                notice = "原源失败，正在尝试 ${sourceName(candidate.sourceId)}…"
                val r = playOne(candidate)
                if (r is OnlineResult.Success) {
                    notice = "已从 ${sourceName(candidate.sourceId)} 播放：${candidate.title}"
                    playingKey = null
                    return@launch
                }
            }
            notice =
                "播放失败：${(first as? OnlineResult.Error)?.reason ?: "未知原因"}" +
                    if (candidates.isEmpty()) "（没有找到其它源的同一首）" else ""
            playingKey = null
        }
    }

    val visibleResults =
        remember(results, selectedSourceId) {
            val filterId = selectedSourceId
            if (filterId == null) results else results.filter { it.sourceId == filterId }
        }

    Column(modifier.fillMaxSize()) {
        // 搜索框（复用歌曲页搜索框背景素材）
        Box(
            Modifier.fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .height(40.dp),
        ) {
            SmartisanDrawableBackground(
                drawableRes = R.drawable.search_field,
                modifier = Modifier.matchParentSize(),
            )
            BasicTextField(
                value = query,
                onValueChange = { query = it },
                singleLine = true,
                textStyle =
                    TextStyle(
                        color = colorResource(R.color.setting_item_text_colorlist),
                        fontSize = 14.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { runSearch() }),
                modifier =
                    Modifier.fillMaxSize()
                        .padding(start = 14.dp, end = 14.dp),
                decorationBox = { inner ->
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterStart) {
                        if (query.isEmpty()) {
                            BasicText(
                                "搜索歌曲、歌手（聚合全部源，不含哔哩哔哩）",
                                style =
                                    TextStyle(
                                        color = colorResource(R.color.add_nav_text_color),
                                        fontSize = 13.sp,
                                    ),
                            )
                        }
                        inner()
                    }
                },
            )
        }

        // 源筛选（默认全部；切换只是过滤已拿到的结果，不重新请求）
        LazyRow(
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "all") {
                OnlineChoiceChip(
                    label = "全部源",
                    selected = selectedSourceId == null,
                    onClick = { selectedSourceId = null },
                )
            }
            items(searchSources, key = { it.sourceId }) { src ->
                val count = results.count { it.sourceId == src.sourceId }
                OnlineChoiceChip(
                    label = if (count > 0) "${src.displayName} $count" else src.displayName,
                    selected = selectedSourceId == src.sourceId,
                    onClick = { selectedSourceId = src.sourceId },
                )
            }
        }

        if (notice.isNotEmpty()) {
            BasicText(
                notice,
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                style =
                    TextStyle(
                        color = colorResource(R.color.setting_item_summary_text_color),
                        fontSize = 12.sp,
                    ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }

        when {
            loading -> {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    BasicText(
                        "正在搜索 ${searchSources.size} 个源…",
                        style =
                            TextStyle(
                                color = colorResource(R.color.setting_item_summary_text_color),
                                fontSize = 13.sp,
                            ),
                    )
                }
            }
            !searched -> {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    BasicText(
                        "输入关键词，一次搜索所有已启用的源",
                        style =
                            TextStyle(
                                color = colorResource(R.color.setting_item_summary_text_color),
                                fontSize = 13.sp,
                            ),
                    )
                }
            }
            visibleResults.isEmpty() -> {
                Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                    BasicText(
                        if (failures.isEmpty()) "没有搜索到结果" else "当前筛选下没有结果",
                        style =
                            TextStyle(
                                color = colorResource(R.color.setting_item_summary_text_color),
                                fontSize = 13.sp,
                            ),
                    )
                }
            }
            else -> {
                LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                    itemsIndexed(
                        items = visibleResults,
                        key = { _, t -> "${t.sourceId}|${t.id}" },
                    ) { _, track ->
                        AggregateTrackRow(
                            track = track,
                            sourceLabel = sourceName(track.sourceId),
                            sourceKey = SourceRegistry.get(track.sourceId)?.let {
                                SourceRegistry.platformKeyOf(it)
                            }.orEmpty(),
                            busy = playingKey == "${track.sourceId}|${track.id}",
                            onClick = { playWithFallback(track) },
                        )
                    }
                    if (failures.isNotEmpty()) {
                        item(key = "failures") {
                            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                                failures.forEach { line ->
                                    BasicText(
                                        line,
                                        style =
                                            TextStyle(
                                                color =
                                                    colorResource(
                                                        R.color.setting_item_summary_text_color
                                                    ),
                                                fontSize = 11.sp,
                                            ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                    item(key = "bottom") { Spacer(Modifier.height(20.dp)) }
                }
            }
        }
    }
}

@Composable
private fun AggregateTrackRow(
    track: OnlineTrack,
    sourceLabel: String,
    sourceKey: String,
    busy: Boolean,
    onClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectSmartisanPressedAsState()
    val cover = rememberRemoteImageBitmap(track.artworkUrl, maxSizePx = 192)
    val badge = sourceBadgeColors(sourceKey)
    Row(
        modifier =
            Modifier.fillMaxWidth()
                .heightIn(min = 64.dp)
                .themedListRowBackground(pressed = pressed, drawDivider = true)
                .clickable(
                    interactionSource = interactions,
                    indication = null,
                    onClick = smartisanClick(onClick),
                )
                .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            Modifier.size(46.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF5B7CFF), Color(0xFF8A5BFF))
                    )
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (cover != null) {
                Image(
                    bitmap = cover,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop,
                )
            } else {
                BasicText(
                    track.title.trim().take(1).ifBlank { "♪" },
                    style =
                        TextStyle(
                            color = Color.White,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                        ),
                )
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BasicText(
                    if (busy) "正在解析…" else track.title,
                    Modifier.weight(1f, fill = false).smartisanMarquee(),
                    style =
                        TextStyle(
                            color = colorResource(R.color.setting_item_text_colorlist),
                            fontSize = smartisanTextSize(R.dimen.primary_text_size),
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                )
                if (track.hiRes) {
                    Spacer(Modifier.width(6.dp))
                    HiResBadge()
                }
            }
            BasicText(
                buildString {
                    append(track.artist.ifBlank { "未知" })
                    if (track.album.isNotBlank()) append(" · ").append(track.album)
                    val dur = formatDuration(track.durationMs)
                    if (dur.isNotEmpty()) append(" · ").append(dur)
                },
                style =
                    TextStyle(
                        color = colorResource(R.color.setting_item_summary_text_color),
                        fontSize = 11.5.sp,
                    ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 3.dp),
            )
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            BasicText(
                sourceLabel,
                Modifier
                    .background(badge.second, RoundedCornerShape(4.dp))
                    .padding(horizontal = 7.dp, vertical = 2.dp),
                style =
                    TextStyle(
                        color = badge.first,
                        fontSize = 10.5.sp,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
            )
            if (track.bitDepthHint > 0) {
                BasicText(
                    "${track.bitDepthHint}bit",
                    Modifier
                        .background(Color(0xFFF0F1F3), RoundedCornerShape(4.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    style =
                        TextStyle(
                            color = Color(0xFF7A808C),
                            fontSize = 10.5.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                )
            }
        }
    }
}

@Composable
private fun HiResBadge() {
    BasicText(
        "Hi-Res",
        Modifier
            .background(Color(0xFFFDF8EA), RoundedCornerShape(3.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
        style =
            TextStyle(
                color = Color(0xFFB8860B),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
            ),
    )
}

private fun sourceBadgeColors(platformKey: String): Pair<Color, Color> =
    when (platformKey) {
        "netease" -> Color(0xFFC14352) to Color(0xFFFDEEF0)
        "kugou" -> Color(0xFF1E9E86) to Color(0xFFE6F7F2)
        "qqmusic", "qq" -> Color(0xFF3A76E8) to Color(0xFFEAF1FF)
        "spotify" -> Color(0xFF1DB954) to Color(0xFFE8F9EE)
        "youtube" -> Color(0xFFE52D27) to Color(0xFFFDECEA)
        else -> Color(0xFF7A808C) to Color(0xFFF0F1F3)
    }

/** 匹配度：歌名全等 > 前缀 > 包含；歌手命中加权；高规格微加权；歌名越长（越不精确）轻微减分。 */
internal fun relevanceScore(track: OnlineTrack, query: String): Int {
    fun norm(s: String) = s.lowercase().replace(Regex("[\\s·.,，()（）\\[\\]【】]"), "")
    val q = norm(query)
    if (q.isEmpty()) return 0
    val title = norm(track.title)
    val artist = norm(track.artist)
    val album = norm(track.album)
    var score = 0
    score +=
        when {
            title == q -> 100
            title.startsWith(q) -> 80
            title.contains(q) -> 60
            else -> 0
        }
    score +=
        when {
            artist == q -> 40
            artist.contains(q) -> 25
            else -> 0
        }
    if (album.contains(q)) score += 8
    score +=
        when {
            track.hiRes -> 4
            track.bitDepthHint >= 24 -> 3
            track.bitDepthHint == 16 -> 1
            else -> 0
        }
    score -= (title.length - q.length).coerceIn(0, 20)
    return score
}

/** 同一首判定（用于一键换源）：歌名归一化后相同/互相包含，且歌手有交集。 */
internal fun sameSong(a: OnlineTrack, b: OnlineTrack): Boolean {
    fun norm(s: String) = s.lowercase().replace(Regex("[\\s·.,，()（）\\[\\]【】\\-]"), "")
    val at = norm(a.title)
    val bt = norm(b.title)
    if (at.isEmpty() || bt.isEmpty()) return false
    if (at != bt && !at.contains(bt) && !bt.contains(at)) return false
    val aa = norm(a.artist)
    val ba = norm(b.artist)
    if (aa.isEmpty() || ba.isEmpty()) return true
    return aa.contains(ba) || ba.contains(aa)
}

private fun formatDuration(ms: Long): String {
    if (ms <= 0) return ""
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
