package com.smartisan.music.online.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.dimensionResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.session.MediaController
import com.smartisan.music.R
import com.smartisan.music.online.*
import com.smartisan.music.online.OnlinePlaybackBridge.PlayMode
import com.smartisan.music.ui.components.collectSmartisanPressedAsState
import com.smartisan.music.ui.components.rememberSmartisanDrawablePainter
import com.smartisan.music.ui.components.smartisanPainterBackground
import com.smartisan.music.ui.components.smartisanClick
import com.smartisan.music.ui.components.smartisanStateColor
import com.smartisan.music.ui.components.smartisanTextSize
import com.smartisan.music.ui.theme.monetSurfaceContainer
import kotlinx.coroutines.launch

/**
 * [1.4.47·收藏夹详情] 顶部「列表播放 / 随机播放」按钮栏复用 App 现成素材，
 * 点击以听视频形式播放整夹（走 OnlinePlaybackBridge：stream→缓存→队列→大播放页）。
 * 大播放页队列上一首/下一首/队列列表沿用现有 Media3 栈，无需改动。
 */
@Composable
internal fun CollectionDetailPage(
    source: OnlineSource,
    collection: OnlineCollection,
    controller: MediaController?,
    onBack: () -> Unit,
    onSwitch: (OnlineCollection) -> Unit,
    onEdit: (OnlineCollection) -> Unit,
    message: String,
    onMessage: (String) -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    var tracks by remember { mutableStateOf<List<OnlineTrack>>(emptyList()) }
    var localMessage by remember { mutableStateOf("加载中…") }
    var siblings by remember { mutableStateOf<List<OnlineCollection>>(emptyList()) }

    LaunchedEffect(collection.id) {
        when (val r = source.collectionTracks(collection.id, 0)) {
            is OnlineResult.Success -> {
                tracks = r.data.items
                localMessage = if (tracks.isEmpty()) "该收藏夹为空" else ""
            }
            is OnlineResult.Error -> localMessage = "加载失败：${r.reason}"
        }
    }

    Column(Modifier.fillMaxWidth()) {
        OnlineTitleBar(
            title = collection.title,
            onBack = onBack,
            actions = if (com.smartisan.music.online.OnlineSource.Capability.COLLECTION_EDIT in source.capabilities) {
                listOf(
                    com.smartisan.music.ui.components.SmartisanTitleBarAction(
                        iconRes = R.drawable.more_select_icon_song_info,
                        contentDescription = "编辑收藏夹",
                        onClick = { onEdit(collection) },
                    ),
                )
            } else emptyList(),
        )
        // [1.4.47·复用现成栏] 直接用歌曲页同款 LibraryPlayActions，不自己重绘。
        com.smartisan.music.ui.library.LibraryPlayActions(
            enabled = tracks.isNotEmpty(),
            onPlay = {
                if (tracks.isNotEmpty()) {
                    scope.launch {
                        playTracks(tracks, source, context, controller, mode = PlayMode.SEQUENTIAL)
                        onMessage("已开始播放 ${tracks.size} 首")
                    }
                }
            },
            onShuffle = {
                if (tracks.isNotEmpty()) {
                    scope.launch {
                        playTracks(tracks, source, context, controller, mode = PlayMode.SHUFFLE)
                        onMessage("已随机播放 ${tracks.size} 首")
                    }
                }
            },
        )
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f)
                .padding(bottom = dimensionResource(R.dimen.realtabcontent_margin_bottom)),
        ) {
            itemsIndexed(tracks) { index, track ->
                OnlineTextRow(
                    title = "${index + 1}. ${track.title}",
                    subtitle = track.artist,
                    onClick = {
                        scope.launch {
                            playTracks(
                                listOf(track) + tracks.drop(index + 1),
                                source, context, controller, mode = PlayMode.SEQUENTIAL,
                            )
                        }
                    },
                )
            }
            if (localMessage.isNotEmpty()) item { OnlineHintText(localMessage) }
            if (message.isNotEmpty() && message != localMessage) item { OnlineHintText(message) }
        }
    }
}
