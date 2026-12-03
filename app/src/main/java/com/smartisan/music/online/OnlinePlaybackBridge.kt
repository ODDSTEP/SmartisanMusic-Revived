package com.smartisan.music.online

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.smartisan.music.diagnostics.AppLog

/**
 * [在线音乐] 播放桥：在线曲目 → 现有 Media3 播放队列。
 *
 * 流程：source.stream(track) 拿带签名的直链 → OnlineStreamCache 带 Referer 缓存到本地 →
 * 构造 MediaItem（mediaId 带 online 前缀，extras 记 sourceId/trackId 供 UI 反查）→
 * controller.setMediaItems + prepare + play。全部复用现有播放栈，不碰 USB/转码深水区。
 */
object OnlinePlaybackBridge {
    private const val TAG = "OnlineBridge"
    const val MEDIA_ID_PREFIX = "online|"

    /** 播放模式：顺序 / 随机 / 单曲循环 / 列表循环（对齐 Media3 Player.RepeatMode）。 */
    enum class PlayMode(val shuffle: Boolean, val repeat: Int) {
        SEQUENTIAL(false, Player.REPEAT_MODE_OFF),
        SHUFFLE(true, Player.REPEAT_MODE_OFF),
        SINGLE(false, Player.REPEAT_MODE_ONE),
        LOOP(false, Player.REPEAT_MODE_ALL),
    }

    data class PlayRequest(
        val tracks: List<OnlineTrack>,
        val startIndex: Int = 0,
        val source: OnlineSource,
        val mode: PlayMode = PlayMode.SEQUENTIAL,
    )

    /** 把在线曲目列表准备好（逐首个 stream→缓存→MediaItem），再整队交给 controller。 */
    suspend fun play(
        context: Context,
        controller: MediaController,
        request: PlayRequest,
        onProgress: ((Int, Int) -> Unit)? = null, // (当前第几首, 总数)
    ): OnlineResult<Int> {
        if (request.tracks.isEmpty()) return OnlineResult.Error("空播放列表")
        val mediaItems = mutableListOf<MediaItem>()
        for ((i, track) in request.tracks.withIndex()) {
            onProgress?.invoke(i + 1, request.tracks.size)
            // 1. 现取直链
            val streamed = request.source.stream(track)
            val ready = when (streamed) {
                is OnlineResult.Success -> streamed.data
                is OnlineResult.Error -> {
                    // 曲目自带稳定直链时兜底，否则跳过该首
                    if (!track.streamUrl.isNullOrEmpty()) track else {
                        AppLog.w(TAG, "跳过无法获取流的曲目: ${track.title} (${streamed.reason})")
                        continue
                    }
                }
            }
            val url = ready.streamUrl ?: continue
            // 2. 带 header 缓存到本地
            val cached = OnlineStreamCache.ensure(context, ready, url)
            val localUri = when (cached) {
                is OnlineResult.Success -> Uri.fromFile(cached.data)
                is OnlineResult.Error -> {
                    AppLog.w(TAG, "跳过缓存失败曲目: ${ready.title} (${cached.reason})")
                    continue
                }
            }
            // 3. 构造 MediaItem
            mediaItems += buildMediaItem(ready, localUri)
        }
        if (mediaItems.isEmpty()) return OnlineResult.Error("没有可播放的曲目")
        val start = request.startIndex.coerceIn(0, mediaItems.lastIndex)
        controller.setMediaItems(mediaItems, start, 0L)
        // [1.4.46·播放模式] 先设模式再 prepare，避免随机顺序在起播瞬间跳变
        controller.shuffleModeEnabled = request.mode.shuffle
        controller.repeatMode = request.mode.repeat
        controller.prepare()
        controller.play()
        // 历史上报/进度心跳：切换在线曲目进历史，播放中每 5s 心跳（暂停不报）
        OnlineScrobbler.attach(controller)
        AppLog.i(TAG, "在线队列起播: ${mediaItems.size} 首, start=$start")
        return OnlineResult.Success(mediaItems.size)
    }

    private fun buildMediaItem(track: OnlineTrack, localUri: Uri): MediaItem {
        val extras = android.os.Bundle().apply {
            putString("online_source_id", track.sourceId)
            putString("online_track_id", track.id)
        }
        val metadata =
            MediaMetadata.Builder()
                .setTitle(track.title)
                .setDisplayTitle(track.title)
                .setArtist(track.artist)
                .setSubtitle(track.album.ifEmpty { track.artist })
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setExtras(extras)
                .apply {
                    track.artworkUrl?.let { setArtworkUri(Uri.parse(it)) }
                }
                .build()
        return MediaItem.Builder()
            .setMediaId("$MEDIA_ID_PREFIX${track.sourceId}|${track.id}")
            .setUri(localUri)
            .setMediaMetadata(metadata)
            .build()
    }

    /** 判断一个 mediaId 是否在线曲目。 */
    fun isOnline(mediaId: String): Boolean = mediaId.startsWith(MEDIA_ID_PREFIX)
}
