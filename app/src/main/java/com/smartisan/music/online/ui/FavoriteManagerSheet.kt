package com.smartisan.music.online.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.smartisan.music.R
import com.smartisan.music.online.OnlineCollection
import com.smartisan.music.online.OnlineResult
import com.smartisan.music.online.OnlineSource
import com.smartisan.music.online.OnlineTrack
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanTextSize
import kotlinx.coroutines.launch

/**
 * [在线音乐] 收藏管理面板——解决用户吐槽"只能喜欢/取消、不能选夹换夹"。
 *
 * 列出当前用户全部收藏夹，勾选状态由 source.favoriteState(track) 填充（已收藏=勾选）。
 * 用户勾选/取消后点确定，计算差集（新增夹 / 移出夹）一次提交 source.setFavorite：
 * - 选夹 = 勾新夹
 * - 取消指定夹 = 去勾旧夹
 * - 换夹 = 去勾旧夹 + 勾新夹（一次 batch-deal 完成，避免分步删错）
 *
 * 映射安全由 BiliIdConverter 保证（aid:2 + csrf），缺一不可时 source 会拒绝写。
 */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun FavoriteManagerSheet(
    source: OnlineSource,
    track: OnlineTrack,
    onDismiss: () -> Unit,
    onDone: (message: String) -> Unit,
) {
    val scope = rememberCoroutineScope()
    var collections by remember { mutableStateOf<List<OnlineCollection>>(emptyList()) }
    var checked by remember { mutableStateOf<Set<String>>(emptySet()) }
    var original by remember { mutableStateOf<Set<String>>(emptySet()) }
    var message by remember { mutableStateOf("加载中…") }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(track.id) {
        when (val r = source.playlists(0)) {
            is OnlineResult.Success -> collections = r.data.items
            is OnlineResult.Error -> message = "加载收藏夹失败：${r.reason}"
        }
        when (val r = source.favoriteState(track)) {
            is OnlineResult.Success -> {
                original = r.data.inCollectionIds.toSet()
                checked = original
                message = if (collections.isEmpty()) "暂无收藏夹" else ""
            }
            is OnlineResult.Error -> message = "查询收藏状态失败：${r.reason}"
        }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
            BasicText(
                "收藏到（勾选=加入，取消勾选=移出该夹）",
                style = TextStyle(
                    color = colorResource(R.color.title_text_color),
                    fontSize = smartisanTextSize(R.dimen.primary_text_size),
                    platformStyle = PlatformTextStyle(includeFontPadding = true),
                ),
                modifier = Modifier.padding(bottom = 8.dp),
            )
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 360.dp)) {
                itemsIndexed(collections) { _, col ->
                    val isChecked = col.id in checked
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { yes ->
                                checked = if (yes) checked + col.id else checked - col.id
                            },
                        )
                        // 文字区也可点切换；不放在 Row 上避免与 Checkbox 点击冒泡重复切换。
                        BasicText(
                            col.title,
                            modifier = Modifier.clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = smartisanClick {
                                    checked = if (isChecked) checked - col.id else checked + col.id
                                },
                            ),
                            style = TextStyle(
                                color = colorResource(R.color.setting_item_text_colorlist),
                                fontSize = smartisanTextSize(R.dimen.primary_text_size),
                                platformStyle = PlatformTextStyle(includeFontPadding = true),
                            ),
                        )
                    }
                }
            }
            if (message.isNotEmpty()) {
                BasicText(
                    message,
                    style = TextStyle(
                        color = colorResource(R.color.setting_item_summary_text_color),
                        fontSize = smartisanTextSize(R.dimen.settings_item_tips_text_size),
                        platformStyle = PlatformTextStyle(includeFontPadding = true),
                    ),
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            Surface(shape = RoundedCornerShape(4.dp), modifier = Modifier.fillMaxWidth()) {
                Button(
                    onClick = {
                        if (busy) return@Button
                        val add = checked - original
                        val del = original - checked
                        if (add.isEmpty() && del.isEmpty()) {
                            onDismiss(); return@Button
                        }
                        busy = true
                        scope.launch {
                            when (val r = source.setFavorite(track, add.toList(), del.toList())) {
                                is OnlineResult.Success -> {
                                    onDone("收藏已更新：+${add.size} / -${del.size}")
                                    onDismiss()
                                }
                                is OnlineResult.Error -> {
                                    message = "保存失败：${r.reason}"
                                    busy = false
                                }
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    BasicText(if (busy) "保存中…" else "确定")
                }
            }
        }
    }
}
