package com.smartisan.music.online.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import com.smartisan.music.R
import com.smartisan.music.online.*
import com.smartisan.music.online.OnlineSource.Capability
import kotlinx.coroutines.launch

/**
 * [在线音乐] 平台详情页：登录状态 + 搜索框 + 收藏夹/歌单列表。
 */
@Composable
internal fun PlatformDetailPage(
    source: OnlineSource,
    onBack: () -> Unit,
    onOpenCollection: (OnlineCollection) -> Unit,
) {
    val scope = rememberCoroutineScope()
    val context = androidx.compose.ui.platform.LocalContext.current
    val controller = com.smartisan.music.playback.LocalPlaybackController.current
    var loginState by remember { mutableStateOf<LoginState?>(null) }
    var query by remember { mutableStateOf("") }
    var searchResult by remember { mutableStateOf<OnlineSearchResult?>(null) }
    var collections by remember { mutableStateOf<List<OnlineCollection>>(emptyList()) }
    var message by remember { mutableStateOf("") }
    var showLogin by remember { mutableStateOf(false) }
    var manageTrack by remember { mutableStateOf<OnlineTrack?>(null) }
    // [V157·登出入口对齐] 与设置页 OnlineAccountsSection 同性质：点已登录账号先弹二次确认，杜绝误触掉线。
    var confirmLogout by remember { mutableStateOf(false) }
    // [V198·UI 对齐底栏版] 收藏夹编辑入口与底栏平台页同款（长按/右侧按钮打开编辑 Sheet）。
    var editingCollection by remember { mutableStateOf<OnlineCollection?>(null) }

    LaunchedEffect(source.sourceId) {
        loginState = when (val r = source.loginState()) {
            is OnlineResult.Success -> r.data
            is OnlineResult.Error -> LoginState(false)
        }
        if (Capability.PLAYLISTS in source.capabilities && loginState?.loggedIn == true) {
            when (val r = source.playlists(0)) {
                is OnlineResult.Success -> collections = r.data.items
                is OnlineResult.Error -> Unit
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        OnlineTitleBar(title = source.displayName, onBack = onBack)
        LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
            // 登录状态行
            item {
                val label = if (loginState?.loggedIn == true) {
                    "已登录：${loginState?.nickname}"
                } else "未登录 · 点击登录"
                OnlineRow(
                    iconRes = R.drawable.morepage_like_selector,
                    label = label,
                    value = null,
                    onClick = {
                        if (loginState?.loggedIn == true) {
                            // [V157] 先弹二次确认，不在onClick里直接 logout
                            confirmLogout = true
                        } else showLogin = true
                    },
                )
            }
            // [1.4.46·卡片式UI] 搜索框放进卡片
            item {
                OnlineSearchCard(
                    value = query,
                    onChange = { query = it },
                    onSearch = {
                        scope.launch {
                            message = "搜索中…"
                            when (val r = source.search(query.trim(), 0)) {
                                is OnlineResult.Success -> {
                                    searchResult = r.data
                                    message = if (r.data.tracks.isEmpty()) "无搜索结果" else ""
                                }
                                is OnlineResult.Error -> message = "搜索失败：${r.reason}"
                            }
                        }
                    },
                )
            }
            // [1.4.46·卡片式UI] 搜索结果卡片化
            if (searchResult != null && searchResult!!.tracks.isNotEmpty()) {
                item { OnlineSectionHeader("搜索结果") }
                itemsIndexed(searchResult!!.tracks) { _, track ->
                    OnlineTrackCard(
                        title = track.title,
                        subtitle = track.artist,
                        actionIconRes = if (Capability.COLLECTION_MANAGE in source.capabilities)
                            R.drawable.btn_favorite_add_selector else null,
                        onAction = { manageTrack = track },
                        onClick = {
                            scope.launch {
                                message = when (val r = playTracks(
                                    listOf(track) + searchResult!!.tracks.filter { it.id != track.id },
                                    source, context, controller,
                                )) {
                                    is OnlineResult.Success -> "正在播放：${track.title}"
                                    is OnlineResult.Error -> "播放失败：${r.reason}"
                                }
                            }
                        },
                    )
                }
            } else if (collections.isNotEmpty()) {
                item { OnlineSectionHeader("我的收藏夹 / 歌单（可任选）") }
                itemsIndexed(collections, key = { _, c -> c.id }) { _, col ->
                    // [V198] 与底栏平台页完全同款的行：标准列表行背景 + 主标题跑马灯 +
                    // 「N 首 · 公开/私密」副标题 + 可选编辑按钮。旧版是裸文字行（无背景、无缩进），
                    // 用户实测「非常难看、不符合设计规范」。
                    CollectionRow(
                        collection = col,
                        editable = Capability.COLLECTION_EDIT in source.capabilities,
                        onClick = { onOpenCollection(col) },
                        onEdit = { editingCollection = col },
                    )
                }
            } else if (loginState?.loggedIn == true && Capability.PLAYLISTS in source.capabilities) {
                item { OnlineHintText("暂无收藏夹，或该平台未返回歌单列表。") }
            }
            if (message.isNotEmpty()) {
                item { OnlineHintText(message) }
            }
        }
    }

    if (showLogin) {
        LoginSheet(
            source = source,
            onDismiss = { showLogin = false },
            onLoggedIn = { state ->
                loginState = state
                showLogin = false
                scope.launch {
                    when (val r = source.playlists(0)) {
                        is OnlineResult.Success -> collections = r.data.items
                        is OnlineResult.Error -> Unit
                    }
                }
            },
        )
    }

    manageTrack?.let { track ->
        FavoriteManagerSheet(
            source = source,
            track = track,
            onDismiss = { manageTrack = null },
            onDone = { msg -> message = msg },
        )
    }

    // [V198] 收藏夹编辑 Sheet（与底栏平台页同一个组件），保存后重拉列表。
    editingCollection?.let { col ->
        CollectionEditSheet(
            source = source,
            collection = col,
            onDismiss = { editingCollection = null },
            onDone = { msg ->
                editingCollection = null
                message = msg
                scope.launch {
                    when (val r = source.playlists(0)) {
                        is OnlineResult.Success -> collections = r.data.items
                        is OnlineResult.Error -> Unit
                    }
                }
            },
        )
    }

    // [V157·登出入口对齐] 与设置页同款二次确认，统一 App 弹窗风格且不被小播放栏遮挡。
    if (confirmLogout) {
        OnlineConfirmDialog(
            title = "退出登录",
            message = "确定退出「${source.displayName}」？退出后需重新扫码或粘贴 Cookie 登录。",
            confirmLabel = "退出",
            onConfirm = {
                scope.launch {
                    source.logout()
                    loginState = LoginState(false)
                    collections = emptyList()
                }
            },
            onDismiss = { confirmLogout = false },
        )
    }
}

