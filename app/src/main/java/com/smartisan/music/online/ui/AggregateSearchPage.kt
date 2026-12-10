package com.smartisan.music.online.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.data.favorite.FavoriteSongsRepository
import com.smartisan.music.data.settings.DownloadQualityStore
import com.smartisan.music.diagnostics.AppLog
import com.smartisan.music.online.OnlineDownloadManager
import com.smartisan.music.online.OnlinePlaybackBridge
import com.smartisan.music.online.OnlineResult
import com.smartisan.music.online.OnlineSource
import com.smartisan.music.online.OnlineTrack
import com.smartisan.music.online.SourceRegistry
import com.smartisan.music.playback.LocalPlaybackController
import com.smartisan.music.ui.components.SmartisanDrawableBackground
import com.smartisan.music.ui.components.TrackActionItem
import com.smartisan.music.ui.components.TrackActionsOverlay
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.components.rememberRemoteImageBitmap
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanMarquee
import com.smartisan.music.ui.components.smartisanTextSize
import com.smartisan.music.ui.theme.themedListRowBackground
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * [V218] 聚合搜索的全局收工时间：到点就把已拿到的结果上屏，剩下的标「超时」。
 * 必须大于单个源的超时余量（酷狗/酷我首包 9~10s），但不能无限等插件源的阻塞请求。
 */
private const val AGGREGATE_GLOBAL_DEADLINE_MS = 15_000L

/** [V203] 8s → 12s：真机国内网络下酷狗/酷我首包偶尔要 9~10s，旧超时会把唯一能取流的源直接判死。 */
private const val AGGREGATE_PER_SOURCE_TIMEOUT_MS = 12_000L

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
    // [V214·保留现场] 结果列表滚动状态提升到页面级 remember：配合本页常驻挂载，切走再切回保留滚动位置。
    val resultListState = rememberLazyListState()
    var selectedSourceId by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<OnlineTrack>>(emptyList()) }
    var failures by remember { mutableStateOf<List<String>>(emptyList()) }
    // [V199·聚合页操作菜单] 与收藏夹页/大播放页同一套四项：下载 / 喜欢（本地标识）/ 加入播放队列 / 歌曲信息。
    var actionTrack by remember { mutableStateOf<OnlineTrack?>(null) }
    // [V199] 本页点播成功的曲目 key（行标题高亮，让用户一眼看到在播哪首）。
    var activeKey by remember { mutableStateOf<String?>(null) }
    var infoTrack by remember { mutableStateOf<OnlineTrack?>(null) }
    val favoriteRepository =
        remember(context.applicationContext) {
            FavoriteSongsRepository.getInstance(context.applicationContext)
        }
    val favoriteIds by favoriteRepository.observeFavoriteIds().collectAsState(initial = emptySet())
    var loading by remember { mutableStateOf(false) }
    var searched by remember { mutableStateOf(false) }
    // [V218] 已完成源数，只用于 loading 文案上的进度提示。
    var searchedCount by remember { mutableIntStateOf(0) }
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
            searchedCount = 0
            // [V219·真因] 这里绝对不能调 scrollToItem：它要等 LazyColumn 真正完成一次布局才返回，
            // 而它前面刚把 results 清空 —— 列表已经切到「正在搜索」分支、根本没被组合出来，
            // 于是这个挂起永远不返回，后面的并发请求一个都发不出去。
            // 现象就是「一直正在搜索 N 个源…」，而且日志里 0 条 HTTP、0 条插件 op=search。
            // requestScrollToItem 只登记一个待滚动位置、立即返回，列表出现后下一次测量自动生效。
            resultListState.requestScrollToItem(0)
            val targets = searchSources
            if (targets.isEmpty()) {
                loading = false
                notice = "没有可用的搜索源（哔哩哔哩不参与聚合）"
                return@launch
            }
            // [V218] 边完成边渲染，最多等 GLOBAL_DEADLINE_MS；不再 awaitAll 等最慢的源。
            // 旧实现的问题：插件源走不可取消的 blocking HTTP，一个源卡住整页永远转圈。
            val accumulated = mutableListOf<OnlineTrack>()
            val failed = mutableListOf<String>()
            val answered = mutableSetOf<String>()
            val channel =
                streamSourceOutcomes(targets, AGGREGATE_GLOBAL_DEADLINE_MS) { src ->
                    val startedAt = System.currentTimeMillis()
                    val raw =
                        runCatching {
                            withTimeoutOrNull(AGGREGATE_PER_SOURCE_TIMEOUT_MS) { src.search(q, 0) }
                        }.getOrNull()
                    val outcome =
                        when (raw) {
                            null -> SourceSearchOutcome(error = "超时")
                            is OnlineResult.Success -> SourceSearchOutcome(tracks = raw.data.tracks)
                            is OnlineResult.Error -> SourceSearchOutcome(error = raw.reason)
                            else -> SourceSearchOutcome(error = "失败")
                        }
                    AppLog.i(
                        "AggregateSearch",
                        "${src.displayName} q=$q 条数=${outcome.tracks.size} " +
                            "错误=${outcome.error ?: "-"} 耗时=${System.currentTimeMillis() - startedAt}ms",
                    )
                    outcome
                }
            for ((src, outcome) in channel) {
                answered += src.sourceId
                searchedCount = answered.size
                accumulated += outcome.tracks
                outcome.error?.let { failed += "${src.displayName} 暂不可用（$it）" }
                results = accumulated.sortedByDescending { relevanceScore(it, q) }
                failures = failed.toList()
            }
            // 到 deadline 还没回的源：如实标注超时，不让它们把整页卡在转圈状态。
            targets.filter { it.sourceId !in answered }.forEach {
                failed += "${it.displayName} 暂不可用（超时）"
            }
            failures = failed.toList()
            loading = false
            searchedCount = 0
            notice =
                when {
                    results.isNotEmpty() && answered.size < targets.size ->
                        "已显示 ${results.size} 条；${targets.size - answered.size} 个源超时未返回"
                    results.isEmpty() && failures.isEmpty() -> "没有搜索到结果"
                    results.isEmpty() -> "全部源都失败了，原因见下方"
                    else -> ""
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
                activeKey = "${track.sourceId}|${track.id}"
                playingKey = null
                return@launch
            }
            // 第一层换源：当前搜索结果里的同曲候选（按列表顺序，最多 4 个）。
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
                    activeKey = "${candidate.sourceId}|${candidate.id}"
                    playingKey = null
                    return@launch
                }
            }
            // 第二层换源（V197·对齐 lx 的自动换源）：搜索结果里没有同曲时，
            // 主动用「歌名 + 歌手」去其它源再搜一次，找最匹配的那首再播。
            // 典型场景：QQ/咪咕只内置了搜索，取流失败后去酷狗/酷我找同一首。
            val query = "${track.title} ${track.artist}".trim()
            val tried = candidates.mapTo(mutableSetOf()) { it.sourceId }.apply { add(track.sourceId) }
            for (src in searchSources) {
                if (src.sourceId in tried) continue
                notice = "正在从${src.displayName}寻找同一首…"
                // [V218] 换源时的再搜也要有上限：插件源是阻塞调用，没有超时会卡在「正在从 X 寻找…」。
                val searched =
                    runCatching {
                        withTimeoutOrNull(AGGREGATE_PER_SOURCE_TIMEOUT_MS) { src.search(query, 0) }
                    }.getOrNull()
                if (searched !is OnlineResult.Success) continue
                val best =
                    searched.data.tracks
                        .filter { sameSong(it, track) }
                        .maxByOrNull { relevanceScore(it, track.title) }
                        ?: continue
                val r = playOne(best)
                if (r is OnlineResult.Success) {
                    notice = "已从 ${src.displayName} 播放：${best.title}"
                    activeKey = "${best.sourceId}|${best.id}"
                    playingKey = null
                    return@launch
                }
            }
            notice =
                "播放失败：${(first as? OnlineResult.Error)?.reason ?: "未知原因"}" +
                    "（已在其它源寻找同一首，未找到可播放的版本）"
            playingKey = null
        }
    }

    /**
     * [V199] 聚合页的歌曲操作菜单（用户点名四项）。
     *
     * 全部复用项目现成实现，不另造轮子：
     * - 下载 → OnlineDownloadManager（与大播放页/收藏夹页同一条下载链路，按品质设置选码率）
     * - 喜欢 → 本地收藏库 FavoriteSongsRepository（V187 起「在线喜欢」就是本地标识，
     *   进「我喜欢的歌曲」，不与平台交互；所以不调 source.setLike）
     * - 加入播放队列 → OnlinePlaybackBridge.addNext（下一首播放）
     * - 歌曲信息 → OnlineTrackInfoSheet（收藏夹页同款弹窗）
     */
    val trackActions: List<TrackActionItem> =
        remember(actionTrack, favoriteIds) {
            val t = actionTrack
            if (t == null) {
                emptyList()
            } else {
                val src = SourceRegistry.get(t.sourceId)
                val mediaId = OnlinePlaybackBridge.onlineMediaId(t)
                val liked = mediaId in favoriteIds
                buildList {
                    // ① 下载
                    add(
                        TrackActionItem(
                            labelRes = R.string.download,
                            iconRes = R.drawable.menu_icon_download,
                            pressedIconRes = R.drawable.menu_icon_download_gold,
                        ) {
                            actionTrack = null
                            if (src == null) {
                                notice = "源不可用：${t.sourceId}"
                            } else {
                                scope.launch {
                                    notice = "开始下载：${t.title}（进度见通知栏）"
                                    val global =
                                        DownloadQualityStore.globalFlow(context).firstOrNull()
                                            ?: DownloadQualityStore.HIGHEST
                                    val per =
                                        DownloadQualityStore.platformFlow(context, t.sourceId)
                                            .firstOrNull()
                                    when (val r =
                                        OnlineDownloadManager.download(
                                            context, t, src, per ?: global,
                                        )) {
                                        is OnlineResult.Success ->
                                            notice = "已下载到 Music/锤子音乐下载：${r.data}"
                                        is OnlineResult.Error -> notice = r.reason
                                    }
                                }
                            }
                        },
                    )
                    // ② 喜欢 / 取消喜欢（本地标识）
                    add(
                        TrackActionItem(
                            labelRes = if (liked) R.string.cancel_love else R.string.love,
                            iconRes =
                                if (liked) R.drawable.more_select_icon_favorite_cancel
                                else R.drawable.more_select_icon_favorite_add,
                            pressedIconRes =
                                if (liked) R.drawable.more_select_icon_favorite_cancel_down
                                else R.drawable.more_select_icon_favorite_add_down,
                            selected = liked,
                        ) {
                            actionTrack = null
                            scope.launch {
                                val now = favoriteRepository.toggle(mediaId)
                                notice = if (now) "已喜欢：${t.title}" else "已取消喜欢：${t.title}"
                            }
                        },
                    )
                    // ③ 加入播放队列（下一首播放）
                    add(
                        TrackActionItem(
                            labelRes = R.string.online_add_next,
                            iconRes = R.drawable.more_select_icon_addplay,
                            pressedIconRes = R.drawable.more_select_icon_addplay_down,
                        ) {
                            actionTrack = null
                            val c = controller
                            if (c == null || src == null) {
                                notice = "播放器未就绪"
                            } else {
                                scope.launch {
                                    notice =
                                        when (val r =
                                            OnlinePlaybackBridge.addNext(context, c, t, src)) {
                                            is OnlineResult.Success -> r.data
                                            is OnlineResult.Error -> "添加失败：${r.reason}"
                                        }
                                }
                            }
                        },
                    )
                    // ④ 歌曲信息
                    add(
                        TrackActionItem(
                            labelRes = R.string.action_song_info,
                            iconRes = R.drawable.more_select_icon_song_info,
                        ) {
                            actionTrack = null
                            infoTrack = t
                        },
                    )
                }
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

        // [V199] 结果统计（搜索后显示）：条数 + 覆盖源数，替代旧版只有失败提示的空白感。
        if (searched && results.isNotEmpty()) {
            val sourceCount = results.map { it.sourceId }.distinct().size
            BasicText(
                "共 ${visibleResults.size} 条 · $sourceCount 个源" +
                    if (selectedSourceId != null) "（已按源筛选）" else "",
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
                style =
                    TextStyle(
                        color = colorResource(R.color.setting_item_summary_text_color),
                        fontSize = 11.sp,
                    ),
            )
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
                        "正在搜索 ${searchSources.size} 个源…" +
                            if (searchedCount > 0) "（已完成 $searchedCount）" else "",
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
                LazyColumn(Modifier.fillMaxWidth().weight(1f), state = resultListState) {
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
                            playing = activeKey == "${track.sourceId}|${track.id}",
                            onClick = { playWithFallback(track) },
                            // [V199] 长按与右侧「更多」都打开操作菜单（下载/喜欢/加队/歌曲信息）。
                            onMoreClick = { actionTrack = track },
                            onLongClick = { actionTrack = track },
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

    // [V199] 四项操作菜单（下载/喜欢/加入播放队列/歌曲信息），与大播放页/收藏夹页同一套组件。
    TrackActionsOverlay(
        visible = actionTrack != null,
        actions = trackActions,
        onDismissRequest = { actionTrack = null },
        // 与收藏夹页一致：必须抬到小播放栏/底栏之上。
        modifier = Modifier.fillMaxSize().zIndex(6f),
    )
    // 歌曲信息弹窗（收藏夹页同款；本轮把它从 private 提为 internal 供本页复用）。
    infoTrack?.let { t ->
        OnlineTrackInfoSheet(
            track = t,
            sourceName = sourceName(t.sourceId),
            onDismiss = { infoTrack = null },
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AggregateTrackRow(
    track: OnlineTrack,
    sourceLabel: String,
    sourceKey: String,
    busy: Boolean,
    /** [V199] 是否为本页正在播放的那一首（标题用品牌红高亮）。 */
    playing: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    onLongClick: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectSmartisanPressedAsState()
    val cover = rememberRemoteImageBitmap(track.artworkUrl, maxSizePx = 192)
    val badge = sourceBadgeColors(sourceKey)
    val moreInteraction = remember { MutableInteractionSource() }
    val morePressed by moreInteraction.collectSmartisanPressedAsState()
    Row(
        modifier =
            Modifier.fillMaxWidth()
                // [V199] 行高/封面尺寸对齐歌曲页标准列表（60dp 行高 / 48dp 封面），
                // 旧版 64dp+46dp 是自定值，视觉上比其他列表"矮胖"且封面偏小。
                .heightIn(min = dimensionResource(R.dimen.listview_item_height))
                .themedListRowBackground(pressed = pressed, drawDivider = true)
                // 长按与点击共用同一行：长按弹四项操作菜单（下载/喜欢/加队/歌曲信息）。
                .combinedClickable(
                    interactionSource = interactions,
                    indication = null,
                    onClick = smartisanClick(onClick),
                    onLongClick = smartisanClick(onLongClick),
                )
                .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        Box(
            Modifier.size(48.dp)
                .clip(RoundedCornerShape(6.dp))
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
                            // 正在播放的那首用品牌红，和列表其它行一眼区分。
                            color =
                                if (playing) {
                                    colorResource(R.color.highlight_red)
                                } else {
                                    colorResource(R.color.setting_item_text_colorlist)
                                },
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
        // 右侧信息块：来源角标 + 位深（竖向两行、右对齐，信息层级比旧版更清楚）
        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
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
        // [V199] 更多：与歌曲页同款 btn_more（按下切白色），点开四项操作菜单。
        // 旧版右侧只有角标，没有任何操作入口，用户只能点一下播放、做不了别的。
        Image(
            rememberSmartisanDrawablePainter(
                R.drawable.btn_more_selector,
                pressed = pressed || morePressed,
            ),
            stringResource(R.string.tab_more),
            Modifier.clickable(
                moreInteraction,
                null,
                role = Role.Button,
                onClick = smartisanClick(onMoreClick),
            ),
        )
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

/** 匹配度：歌手命中 > 歌名命中；高规格微加权；歌名越长（越不精确）轻微减分。 */
internal fun relevanceScore(track: OnlineTrack, query: String): Int {
    fun norm(s: String) = s.lowercase().replace(Regex("[\\s·.,，()（）\\[\\]【】]"), "")
    fun splitArtists(s: String): List<String> =
        s.lowercase()
            .split('、', '/', '&', ',', '，', '(', '（')
            .map { norm(it) }
            .filter { it.isNotEmpty() }
    val q = norm(query)
    if (q.isEmpty()) return 0
    val title = norm(track.title)
    val artist = norm(track.artist)
    val album = norm(track.album)
    // [V201·排序权重修正] 歌手精确匹配必须是最高权重。
    // 旧权重「歌名包含关键词 = 60 > 歌手完全等于 = 40」导致搜「李志」时，
    // 「一花一世界（李志辉作品）」拿 60+25=85 分、李志本人的「她」只有 40 分，
    // 前排全是名字像的人（真机截图实证）。现在歌手==搜索词 = 100，歌名含词只有 22。
    //
    // [V203·多人歌手] 「李志、乐队」这种合唱/组合，整串不等于「李志」，但拆开后有一个
    // 歌手名精确命中。旧实现只做整串 startsWith/contains，会把这类结果压到 25 分。
    val artistParts = splitArtists(track.artist)
    var score = 0
    score +=
        when {
            artist == q -> 100
            artistParts.any { it == q } -> 92
            artist.startsWith(q) -> 55
            artistParts.any { it.startsWith(q) } -> 48
            artist.contains(q) -> 20
            else -> 0
        }
    score +=
        when {
            title == q -> 60
            title.startsWith(q) -> 40
            title.contains(q) -> 22
            else -> 0
        }
    if (album.contains(q)) score += 6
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

/**
 * 同一首判定（用于一键换源）。
 *
 * [V203·防串歌] 旧实现用「歌手字符串互相包含」判定，`李志` 会被 `李志辉` 包含 →
 * 换源时把李志的歌换成李志辉的翻唱（用户反馈「搜李志出来李志辉」的同源问题）。
 * 现在按分隔符拆成单个歌手名后**精确相等**才算命中；标题也要求长度接近，
 * 双方都有时长时再校验差值 ≤ 8 秒，避免「她」和「她的睫毛」被判成同一首。
 */
internal fun sameSong(a: OnlineTrack, b: OnlineTrack): Boolean {
    fun norm(s: String) = s.lowercase().replace(Regex("[\\s·.,，()（）\\[\\]【】\\-]"), "")
    fun splitArtists(s: String): List<String> =
        s.lowercase()
            .split('、', '/', '&', ',', '，', '(', '（')
            .map { norm(it) }
            .filter { it.isNotEmpty() }
    val at = norm(a.title)
    val bt = norm(b.title)
    if (at.isEmpty() || bt.isEmpty()) return false
    // [V204·逆向 lx findMusic] 版本字符必须一致：Live/伴奏/翻唱/Remix/Demo/钢琴版…
    // 旧实现只看歌名包含，`她` 与 `她（Live）` 会被判成同一首，换源直接播成现场版。
    if (versionSignature(at) != versionSignature(bt)) return false
    if (at != bt) {
        // 包含关系只允许长度差 ≤ 4（「她」vs「她的睫毛」差 2 却不同曲，再靠时长兜底）
        if (!at.contains(bt) && !bt.contains(at)) return false
        if (kotlin.math.abs(at.length - bt.length) > 4) return false
    }
    if (a.durationMs > 0 && b.durationMs > 0 &&
        kotlin.math.abs(a.durationMs - b.durationMs) > 8_000L
    ) {
        return false
    }
    val aParts = splitArtists(a.artist)
    val bParts = splitArtists(b.artist)
    if (aParts.isEmpty() || bParts.isEmpty()) return true
    return aParts.any { it in bParts }
}

/**
 * [V204·逆向 lx findMusic] 版本标记词表（取自 lx-music `versionChars.ts`，只保留低误判子集）。
 * 用途：换源时要求两首歌的「版本签名」完全一致，避免把录音室版换成 Live/伴奏/翻唱/Remix。
 */
private val VERSION_MARKERS =
    listOf(
        "live", "concert", "现场", "演唱会", "巡演",
        "instrumental", "karaoke", "伴奏", "纯音乐", "无人声", "消音",
        "cover", "翻唱", "致敬",
        "remix", "混音", "dj",
        "demo", "小样",
        "acoustic", "不插电",
        "piano", "钢琴", "guitar", "吉他",
        "slowed", "spedup", "nightcore", "加速", "变速",
    )

private fun versionSignature(normalizedTitle: String): Set<String> =
    VERSION_MARKERS.filterTo(mutableSetOf()) { normalizedTitle.contains(it) }

private fun formatDuration(ms: Long): String {
    if (ms <= 0) return ""
    val totalSeconds = ms / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return "%d:%02d".format(minutes, seconds)
}
