package com.smartisan.music.online.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogWindowProvider
import com.smartisan.music.R
import com.smartisan.music.online.OnlineResult
import com.smartisan.music.online.SourceRegistry
import com.smartisan.music.online.comments.CommentOrder
import com.smartisan.music.online.comments.CommentPage
import com.smartisan.music.online.comments.CommentRepository
import com.smartisan.music.online.comments.MusicComment
import com.smartisan.music.ui.components.SmartisanMenuTitleBar
import com.smartisan.music.ui.components.rememberRemoteImageBitmap
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.library.cardTextureMonet
import com.smartisan.music.ui.library.libraryTexture
import com.smartisan.music.ui.settings.settingsTextStyle
import kotlinx.coroutines.launch

/**
 * [V214·评论页] 在线歌曲评论（本土化：复用 Smartisan 标题栏/列表/头像组件）。
 *
 * 只读评论列表（热门/最新切换 + 分页加载），与 LX Music 评论页同口径；
 * 不提供发表/点赞写操作（各平台需登录态，首期不做）。
 */
@Composable
internal fun CommentsDialog(
    platformKey: String,
    songId: String,
    title: String,
    onDismiss: () -> Unit,
) {
    // 全屏 Dialog：去掉系统默认窗口背景，交给内容自己画主题纹理。
    Dialog(onDismissRequest = onDismiss) {
        val dialogWindow = (LocalView.current.parent as? DialogWindowProvider)?.window
        LaunchedEffect(Unit) { dialogWindow?.setDimAmount(0f) }

        var order by remember { mutableStateOf(CommentOrder.HOT) }
        var page by remember { mutableIntStateOf(1) }
        var comments by remember { mutableStateOf<List<MusicComment>>(emptyList()) }
        var hasMore by remember { mutableStateOf(false) }
        var loading by remember { mutableStateOf(true) }
        var error by remember { mutableStateOf("") }
        val scope = rememberCoroutineScope()
        val listState = rememberLazyListState()

        fun load(p: Int) {
            scope.launch {
                if (p == 1) loading = true else error = ""
                when (val r = CommentRepository.comments(platformKey, songId, order, p - 1)) {
                    is OnlineResult.Success -> {
                        val d: CommentPage = r.data
                        comments = if (p == 1) d.comments else comments + d.comments
                        hasMore = d.hasMore
                        error = ""
                    }
                    is OnlineResult.Error -> error = r.reason
                }
                loading = false
            }
        }

        LaunchedEffect(platformKey, songId, order) {
            page = 1
            load(1)
        }

        val platformName = SourceRegistry.get(platformKey)?.displayName ?: platformKey
        Column(
            Modifier.fillMaxSize()
                .background(colorResource(R.color.page_background))
                .libraryTexture(pageDeep = true)
                .cardTextureMonet(R.drawable.revone_global_dialog_shape_background),
        ) {
            SmartisanMenuTitleBar(title = "${title}的评论", onDismiss = onDismiss)
            // 热门 / 最新 切换
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OrderChip("热门", order == CommentOrder.HOT) { order = CommentOrder.HOT }
                Spacer(Modifier.width(10.dp))
                OrderChip("最新", order == CommentOrder.NEW) { order = CommentOrder.NEW }
                Spacer(Modifier.weight(1f))
                BasicText(
                    platformName,
                    style = settingsTextStyle(summary = true).copy(fontSize = 11.sp),
                )
            }
            Box(Modifier.fillMaxSize().weight(1f)) {
                when {
                    loading && comments.isEmpty() ->
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            BasicText("加载评论…", style = settingsTextStyle(summary = true))
                        }
                    error.isNotEmpty() && comments.isEmpty() ->
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                BasicText(error, style = settingsTextStyle(summary = true))
                                Spacer(Modifier.height(10.dp))
                                BasicText(
                                    "点击重试",
                                    Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { load(1) },
                                    style = settingsTextStyle().copy(color = colorResource(R.color.blue_btn_text_color_selector)),
                                )
                            }
                        }
                    comments.isEmpty() ->
                        Box(Modifier.fillMaxSize(), Alignment.Center) {
                            BasicText("暂无评论", style = settingsTextStyle(summary = true))
                        }
                    else ->
                        LazyColumn(Modifier.fillMaxSize(), state = listState) {
                            items(comments, key = { it.id.ifEmpty { it.text.hashCode().toString() } }) { c ->
                                CommentRow(c)
                            }
                            if (hasMore) {
                                item {
                                    Box(Modifier.fillMaxWidth().padding(16.dp), Alignment.Center) {
                                        BasicText(
                                            if (loading) "加载中…" else "加载更多",
                                            Modifier.clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null,
                                            ) { page += 1; load(page) },
                                            style = settingsTextStyle().copy(
                                                color = colorResource(R.color.blue_btn_text_color_selector),
                                                fontSize = 13.sp,
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                }
            }
        }
    }
}

@Composable
private fun OrderChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val color = if (selected) colorResource(R.color.blue_btn_text_color_selector)
                else colorResource(R.color.setting_item_summary_text_color)
    BasicText(
        label,
        Modifier.clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = smartisanClick(onClick))
            .padding(horizontal = 12.dp, vertical = 5.dp),
        style = settingsTextStyle().copy(
            color = color,
            fontSize = 14.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        ),
    )
}

@Composable
private fun CommentRow(c: MusicComment) {
    Column(
        Modifier.fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val avatar = rememberRemoteImageBitmap(c.avatarUrl, maxSizePx = 96)
            if (avatar != null) {
                androidx.compose.foundation.Image(
                    bitmap = avatar,
                    contentDescription = null,
                    modifier = Modifier.size(36.dp).clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
            } else {
                Box(
                    Modifier.size(36.dp).clip(CircleShape)
                        .background(colorResource(R.color.setting_item_summary_text_color)),
                    Alignment.Center,
                ) {
                    BasicText(
                        c.userName.take(1).ifEmpty { "?" },
                        style = TextStyle(color = colorResource(R.color.page_background), fontSize = 16.sp),
                    )
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                BasicText(c.userName.ifEmpty { "匿名用户" }, style = settingsTextStyle().copy(fontSize = 13.sp, fontWeight = FontWeight.Bold))
                val meta = listOf(c.timeText, c.location).filter { it.isNotBlank() }.joinToString(" · ")
                if (meta.isNotEmpty()) {
                    BasicText(meta, style = settingsTextStyle(summary = true).copy(fontSize = 11.sp))
                }
            }
            if (c.likedCount > 0) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    androidx.compose.foundation.Image(
                        painter = painterResource(R.drawable.more_select_icon_favorite_add),
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        colorFilter = ColorFilter.tint(colorResource(R.color.setting_item_summary_text_color)),
                    )
                    Spacer(Modifier.width(3.dp))
                    BasicText(c.likedCount.toString(), style = settingsTextStyle(summary = true).copy(fontSize = 11.sp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        BasicText(c.text, style = settingsTextStyle().copy(fontSize = 14.sp, lineHeight = 21.sp))
        c.replies.take(2).forEach { r ->
            Spacer(Modifier.height(6.dp))
            Column(
                Modifier.fillMaxWidth()
                    .background(colorResource(R.color.setting_item_summary_text_color).copy(alpha = 0.08f))
                    .padding(10.dp),
            ) {
                BasicText(
                    "${r.userName.ifEmpty { "回复" }}：${r.text}",
                    style = settingsTextStyle().copy(fontSize = 12.sp, lineHeight = 18.sp),
                )
            }
        }
    }
}
