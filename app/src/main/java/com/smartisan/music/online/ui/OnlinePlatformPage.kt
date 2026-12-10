package com.smartisan.music.online.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import com.smartisan.music.ui.components.rememberRemoteImageBitmap
import com.smartisan.music.ui.components.smartisanMarquee
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.smartisan.music.R
import com.smartisan.music.online.*
import com.smartisan.music.online.OnlineSource.Capability
import com.smartisan.music.playback.LocalPlaybackController
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanTextSize
import com.smartisan.music.ui.library.cardTextureMonet
import com.smartisan.music.ui.library.libraryTexture
import com.smartisan.music.ui.theme.themedListRowBackground
import kotlinx.coroutines.launch

/**
 * [1.4.47·平台底栏固定项] 平台主页：走「歌曲页同构」的列表 UI。
 *
 * 打开即显示当前平台收藏夹列表（不是先搜索/先登录）；可排序、可编辑收藏夹信息；
 * 点进收藏夹后顶部有「列表播放 / 随机播放」按钮栏，以听视频形式播放整夹。
 * 账号登录/退出已移到设置页，本页保持简洁。
 */
@Composable
internal fun OnlinePlatformPage(
    source: OnlineSource,
    /**
     * [V193·底栏 tab] 底栏平台页是一级页面（与歌曲页/专辑页同级），没有可返回的上级，
     * 调用方不传即不显示返回箭头；仅当未来从二级入口复用时才传回调。
     */
    onBack: (() -> Unit)? = null,
    // [V172] 在线曲目加入本地播放列表（占位 MediaItem，mediaId 稳定可回查）
    onAddToPlaylist: (OnlineTrack) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val controller = LocalPlaybackController.current

    var collections by remember { mutableStateOf<List<OnlineCollection>>(emptyList()) }
    var message by remember { mutableStateOf("加载中…") }
    // [V214·保留现场] 从场景记忆恢复上次停留的收藏夹；切走再切回不再退回夹列表。
    var activeCollection by remember(source.sourceId) {
        mutableStateOf(OnlineSceneMemory.scene(source.sourceId)?.collection)
    }
    var editingCollection by remember { mutableStateOf<OnlineCollection?>(null) }
    var refreshTick by remember { mutableStateOf(0) }
    // [V193·账号头像] 登录态供顶栏头像与账号弹窗使用；登录/登出后 refreshTick 自增会重拉。
    var loginState by remember(source.sourceId) { mutableStateOf(LoginState(false)) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var showLoginSheet by remember { mutableStateOf(false) }

    // 收藏夹列表（登录态下）
    LaunchedEffect(source.sourceId, refreshTick) {
        val state = when (val r = source.loginState()) {
            is OnlineResult.Success -> r.data
            is OnlineResult.Error -> LoginState(false)
        }
        loginState = state
        if (!state.loggedIn) {
            collections = emptyList()
            message = "尚未登录 ${source.displayName}，请到「设置 → 在线音乐账号」登录"
            return@LaunchedEffect
        }
        if (Capability.PLAYLISTS in source.capabilities) {
            when (val r = source.playlists(0)) {
                is OnlineResult.Success -> {
                    collections = r.data.items
                    message = if (collections.isEmpty()) "该平台暂无收藏夹" else ""
                }
                is OnlineResult.Error -> message = "加载失败：${r.reason}"
            }
        } else {
            message = "该平台不支持收藏夹列表"
        }
    }

    // [V214·保留现场] 退出收藏夹清掉现场，下次进来回到夹列表（与本地页"记住位置"语义一致）。
    fun leaveCollection() {
        activeCollection = null
        OnlineSceneMemory.clear(source.sourceId)
    }

    // 返回键：详情先退详情，再退平台页（底栏切回上一目的地由外层处理）
    BackHandler(enabled = activeCollection != null) { leaveCollection() }

    Box(modifier.fillMaxSize().libraryTexture(pageDeep = true)) {
        if (activeCollection != null) {
            val scene = OnlineSceneMemory.scene(source.sourceId)
            CollectionDetailPage(
                source = source,
                collection = activeCollection!!,
                controller = controller,
                onBack = { leaveCollection() },
                onSwitch = { col ->
                    activeCollection = col
                    OnlineSceneMemory.remember(source.sourceId, col)
                },
                onEdit = { editingCollection = it },
                message = message,
                onMessage = { message = it },
                onAddToPlaylist = onAddToPlaylist,
                // [V214] 恢复上次滚动位置；CollectionDetailPage 进页后 LaunchedEffect 应用一次。
                initialScrollIndex = scene?.takeIf { it.collection.id == activeCollection!!.id }?.firstVisibleIndex ?: 0,
                onScrollState = { index, offset ->
                    activeCollection?.let { OnlineSceneMemory.updateScroll(source.sourceId, it.id, index, offset) }
                },
            )
        } else {
            Column(Modifier.fillMaxSize()) {
                // [V193·账号头像] 已登录时顶栏最右显示圆形头像（尺寸/位置对齐歌曲页/专辑页搜索图标），
                // 点击弹居中账号信息弹窗；未登录不显示，保持干净。
                OnlineTitleBar(
                    title = source.displayName,
                    onBack = onBack,
                    actions =
                        if (loginState.loggedIn) {
                            listOf(
                                com.smartisan.music.ui.components.SmartisanTitleBarAction(
                                    // customIcon 优先渲染，iconRes 仅为数据类必填占位。
                                    iconRes = R.drawable.search_btn_selector,
                                    contentDescription = "账号信息",
                                    onClick = { showAccountDialog = true },
                                    // 头像是圆形，禁用最右图标默认的方形主题色块，避免露出四角。
                                    themedBlock = false,
                                    customIcon = { iconModifier, pressed ->
                                        AccountAvatar(
                                            modifier = iconModifier,
                                            nickname = loginState.nickname,
                                            avatarUrl = loginState.avatarUrl,
                                            pressed = pressed,
                                        )
                                    },
                                )
                            )
                        } else {
                            emptyList()
                        },
                )
                // [V156·列表铺满] 去掉写死的 61dp 底部占位：外层 destinationSurface 已为底栏留位，
                // 小播放栏是浮动覆盖层（出现时自己浮到内容上方），列表无需再为它预留空白。
                // 旧代码未播放时也留一大块空白纹理，用户实测图1即此。
                LazyColumn(
                    Modifier.fillMaxWidth().weight(1f),
                ) {
                    // [V171] 用户要求：最近收藏/最多播放/最近投稿三个按钮整行去掉（收藏夹不需要排序栏）。
                    itemsIndexed(collections, key = { _, c -> c.id }) { _, col ->
                        CollectionRow(
                            collection = col,
                            editable = Capability.COLLECTION_EDIT in source.capabilities,
                            onClick = {
                                activeCollection = col
                                OnlineSceneMemory.remember(source.sourceId, col)
                            },
                            onEdit = { editingCollection = col },
                        )
                    }
                    if (message.isNotEmpty()) item { OnlineHintText(message) }
                }
            }
        }
    }

    editingCollection?.let { col ->
        CollectionEditSheet(
            source = source,
            collection = col,
            onDismiss = { editingCollection = null },
            onDone = { msg ->
                message = msg
                refreshTick += 1 // 重新拉列表（标题/简介变更即时反映）
            },
        )
    }

    // [V193·账号信息弹窗] 居中弹窗：头像 + 昵称 + 平台/ID + 切换账号/退出登录。
    if (showAccountDialog) {
        AccountInfoDialog(
            sourceName = source.displayName,
            login = loginState,
            onDismiss = { showAccountDialog = false },
            onSwitchAccount = {
                showAccountDialog = false
                showLoginSheet = true
            },
            onLogout = {
                showAccountDialog = false
                scope.launch {
                    source.logout()
                    message = "已退出 ${source.displayName}"
                    refreshTick += 1
                }
            },
        )
    }
    // 切换账号 = 直接打开该平台登录面板重新登录（扫码/Cookie），成功后刷新头像与列表。
    if (showLoginSheet) {
        LoginSheet(
            source = source,
            onDismiss = { showLoginSheet = false },
            onLoggedIn = { newState ->
                loginState = newState
                showLoginSheet = false
                refreshTick += 1
            },
        )
    }
}

/**
 * [V193] 圆形账号头像：有网图用网图，无图/加载失败用「昵称首字 + 主题渐变底」兜底。
 * 视觉尺寸 30dp，套在顶栏 36dp 的标准动作槽内（与搜索图标同一位置、同一命中区）。
 */
@Composable
private fun AccountAvatar(
    modifier: Modifier,
    nickname: String,
    avatarUrl: String?,
    pressed: Boolean,
) {
    val bitmap = rememberRemoteImageBitmap(avatarUrl, maxSizePx = 128)
    Box(
        modifier
            .padding(3.dp)
            .clip(CircleShape)
            .then(if (pressed) Modifier.background(Color.Black.copy(alpha = 0.12f)) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = "账号头像",
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        } else {
            Box(
                Modifier.fillMaxSize()
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFF5B7CFF), Color(0xFF8A5BFF))
                        )
                    ),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    nickname.trim().take(1).ifBlank { "账" },
                    style =
                        TextStyle(
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                )
            }
        }
    }
}

/**
 * [V193] 居中账号信息弹窗。结构沿用项目标准居中弹窗（同「版本更新」弹窗）：
 * revone 对话框外框 + 标题行 + 内容区 + 底部按钮，圆角只属于最外圈。
 */
@Composable
private fun AccountInfoDialog(
    sourceName: String,
    login: LoginState,
    onDismiss: () -> Unit,
    onSwitchAccount: () -> Unit,
    onLogout: () -> Unit,
) {
    com.smartisan.music.ui.components.SmartisanModal(
        onDismiss = onDismiss,
        modifier =
            Modifier.widthIn(max = dimensionResource(R.dimen.revone_global_dialog_content_width))
                .fillMaxWidth(),
    ) {
        Column(
            Modifier.fillMaxWidth()
                .cardTextureMonet(
                    R.drawable.revone_global_dialog_shape_background
                )
        ) {
            Box(
                Modifier.fillMaxWidth()
                    .height(dimensionResource(R.dimen.revone_dialog_button_height)),
                contentAlignment = Alignment.Center,
            ) {
                BasicText(
                    "账号信息",
                    style =
                        TextStyle(
                            color = colorResource(R.color.title_color),
                            fontSize = 17.sp,
                            fontWeight = FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                )
            }
            Column(
                Modifier.fillMaxWidth()
                    .cardTextureMonet(
                        R.drawable.revone_global_dialog_message_background
                    )
                    .padding(horizontal = 18.dp, vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // 大头像（64dp，与顶栏同一套图片来源与兜底）
                Box(Modifier.size(64.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                    val bitmap = rememberRemoteImageBitmap(login.avatarUrl, maxSizePx = 256)
                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap,
                            contentDescription = "账号头像",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                        )
                    } else {
                        Box(
                            Modifier.fillMaxSize()
                                .background(
                                    Brush.linearGradient(
                                        listOf(Color(0xFF5B7CFF), Color(0xFF8A5BFF))
                                    )
                                ),
                            contentAlignment = Alignment.Center,
                        ) {
                            BasicText(
                                login.nickname.trim().take(1).ifBlank { "账" },
                                style =
                                    TextStyle(
                                        color = Color.White,
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                                    ),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                BasicText(
                    login.nickname.ifBlank { "已登录" },
                    style =
                        TextStyle(
                            color = colorResource(R.color.setting_item_text_colorlist),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                val detail =
                    buildString {
                        append(sourceName)
                        if (login.userId.isNotBlank()) append(" · ID ").append(login.userId)
                    }
                BasicText(
                    detail,
                    style =
                        TextStyle(
                            color = colorResource(R.color.setting_item_summary_text_color),
                            fontSize = 13.sp,
                            platformStyle = PlatformTextStyle(includeFontPadding = true),
                        ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Row(Modifier.fillMaxWidth()) {
                com.smartisan.music.ui.components.SmartisanDialogButton(
                    "切换账号",
                    onSwitchAccount,
                    Modifier.weight(1f)
                        .height(dimensionResource(R.dimen.revone_dialog_button_height)),
                    backgroundRes = R.drawable.revone_dialog_button_bg_selector,
                    textColorRes = R.color.blue_btn_text_color_selector,
                )
                com.smartisan.music.ui.components.SmartisanDialogButton(
                    "退出登录",
                    onLogout,
                    Modifier.weight(1f)
                        .height(dimensionResource(R.dimen.revone_dialog_button_height)),
                    backgroundRes = R.drawable.revone_dialog_button_bg_selector,
                    textColorRes = R.color.highlight_red,
                )
            }
        }
    }
}

@Composable
internal fun CollectionRow(
    collection: OnlineCollection,
    editable: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
) {
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectSmartisanPressedAsState()
    // [V153·列表式UI] 去掉自造淡蓝圆角卡片，改复用歌曲页同款标准列表行背景。
    Row(
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = dimensionResource(R.dimen.listview_item_height))
            .themedListRowBackground(pressed = pressed)
            .clickable(interactionSource = interactions, indication = null, onClick = smartisanClick(onClick))
            .padding(horizontal = dimensionResource(R.dimen.listview_items_margin_left)),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.fillMaxWidth().weight(1f)) {
            BasicText(
                collection.title,
                modifier = Modifier.smartisanMarquee(),
                style = TextStyle(
                    color = colorResource(R.color.setting_item_text_colorlist),
                    fontSize = smartisanTextSize(R.dimen.primary_text_size),
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Clip,
            )
            // [V179] 副标题固定为「N 首 · 公开/私密」，不再只在有歌数时才显示
            BasicText(
                collectionSubtitle(collection),
                style = TextStyle(color = colorResource(R.color.setting_item_summary_text_color), fontSize = 12.sp),
            )
        }
        if (editable) {
            Box(
                Modifier.size(40.dp).clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = smartisanClick(onEdit),
                ),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = rememberSmartisanDrawablePainter(R.drawable.more_select_icon_song_info),
                    contentDescription = "编辑收藏夹",
                    modifier = Modifier.size(22.dp),
                )
            }
        }
    }
}
