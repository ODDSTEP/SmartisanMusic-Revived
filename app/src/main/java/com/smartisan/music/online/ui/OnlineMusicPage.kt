package com.smartisan.music.online.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.smartisan.music.R
import com.smartisan.music.online.*
import com.smartisan.music.online.bilibili.BiliSource
import com.smartisan.music.online.netease.NeteaseSource
import com.smartisan.music.online.plugin.PluginManager
import com.smartisan.music.online.plugin.PluginSource
import com.smartisan.music.playback.LocalPlaybackController
import com.smartisan.music.ui.components.SmartisanTitleBar
import com.smartisan.music.ui.components.SmartisanTitleBarAction
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanStateColor
import com.smartisan.music.ui.components.smartisanTextSize
import com.smartisan.music.ui.library.libraryTexture
import com.smartisan.music.ui.theme.monetSurfaceContainer
import kotlinx.coroutines.launch

/**
 * [在线音乐] 在线音乐全屏页。
 *
 * 视觉语言完全复用 More 页/设置页：SmartisanTitleBar + libraryTexture +
 * themedListRowBackground/smartisanStateColor/smartisanClick + 分组标题栏。
 * 内部用轻量状态栈路由：平台列表 → 平台详情（登录/搜索/收藏夹）→ 歌单歌曲。
 */
@Composable
internal fun OnlineMusicPage(
    active: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var currentSourceId by remember { mutableStateOf<String?>(null) }
    var collection by remember { mutableStateOf<OnlineCollection?>(null) }
    var showMarket by remember { mutableStateOf(false) }

    // 初始化平台：原生 B站/网易云 + 已启用的插件
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        if (SourceRegistry.sources.value.isEmpty()) {
            // [1.4.47·全平台原生化] 走统一 Bootstrap：释放内置源 + 注册原生 + 已装插件。
            com.smartisan.music.online.SourceBootstrap.ensureRegistered(context.applicationContext)
        }
    }

    if (!active) return

    // [1.4.46·返回导航根治] 本页内部有 3 级状态栈，必须逐级消费系统返回键，
    // 否则会被外层 MorePage/SettingsPage 的 BackHandler 一次吃回主界面。
    // 子 BackHandler 比父级后注册、优先级更高，enabled 时先于外层触发。
    BackHandler(enabled = collection != null) { collection = null }
    BackHandler(enabled = collection == null && currentSourceId != null) { currentSourceId = null }
    BackHandler(enabled = collection == null && currentSourceId == null && showMarket) { showMarket = false }

    Box(modifier.fillMaxSize().libraryTexture(pageDeep = true)) {
        when {
            collection != null -> {
                CollectionPage(
                    source = SourceRegistry.get(collection!!.sourceId),
                    collection = collection!!,
                    onBack = { collection = null },
                    onSwitchCollection = { collection = it },
                )
            }
            currentSourceId != null -> {
                val source = SourceRegistry.get(currentSourceId!!)
                if (source == null) {
                    currentSourceId = null
                } else {
                    PlatformDetailPage(
                        source = source,
                        onBack = { currentSourceId = null },
                        onOpenCollection = { collection = it },
                    )
                }
            }
            else -> {
                if (showMarket) {
                    PluginMarketPage(
                        onBack = { showMarket = false },
                        onInstalled = { /* 新插件已在注册表，返回平台列表即刷新 */ showMarket = false },
                    )
                } else {
                    PlatformListPage(
                        onBack = onClose,
                        onOpenSource = { currentSourceId = it },
                        onOpenMarket = { showMarket = true },
                    )
                }
            }
        }
    }
}

/** 平台列表页。 */
@Composable
private fun PlatformListPage(
    onBack: () -> Unit,
    onOpenSource: (String) -> Unit,
    onOpenMarket: () -> Unit,
) {
    val sources by SourceRegistry.sources.collectAsState(initial = emptyList())
    Column(Modifier.fillMaxSize()) {
        OnlineTitleBar(title = stringResource(R.string.online_music), onBack = onBack)
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f).libraryTexture(pageDeep = true),
        ) {
            item { OnlineSectionHeader(stringResource(R.string.online_music)) }
            itemsIndexed(sources, key = { _, s -> s.sourceId }) { _, source ->
                OnlineRow(
                    iconRes = platformIconFor(source.sourceId),
                    label = source.displayName,
                    value = capabilitySummary(source),
                    onClick = { onOpenSource(source.sourceId) },
                )
            }
            item {
                Spacer(Modifier.height(16.dp))
                OnlineSectionHeader("插件")
                OnlineRow(
                    iconRes = R.drawable.morepage_playlist_selector,
                    label = "插件市场",
                    value = "Lazer 官方",
                    onClick = onOpenMarket,
                )
            }
            item {
                Spacer(Modifier.height(16.dp))
                OnlineHintText(
                    "在线音乐为实验功能：登录与播放依赖第三方接口，版权/会员权益以平台为准。" +
                        "账号凭据仅保存在本机，不上传。插件来自 Lazer 社区市场，安装前校验 SHA-256。",
                )
            }
        }
    }
}

private fun capabilitySummary(source: OnlineSource): String = buildString {
    if (OnlineSource.Capability.SEARCH in source.capabilities) append("搜索 ")
    if (OnlineSource.Capability.PLAYLISTS in source.capabilities) append("收藏夹 ")
    if (OnlineSource.Capability.LOGIN_QR in source.capabilities) append("扫码登录")
}
