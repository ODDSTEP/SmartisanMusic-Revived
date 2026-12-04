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
        // [V158·可观测] 入队全链路打点：请求→逐首取流结果→最终入队数，grep `State{ op=在线入队` 复盘。
        AppLog.state("OnlineBridge", "在线入队请求", "OnlinePlaybackBridge", mapOf(
            "src" to request.source.sourceId, "tracks" to request.tracks.size, "mode" to request.mode.name,
        ))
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
                        AppLog.state("OnlineBridge", "在线入队-取流失败跳过", "OnlinePlaybackBridge", mapOf(
                            "src" to request.source.sourceId, "idx" to i, "trackId" to track.id,
                            "reason" to streamed.reason,
                        ))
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
        AppLog.state("OnlineBridge", "在线入队-取流汇总", "OnlinePlaybackBridge", mapOf(
            "src" to request.source.sourceId, "请求" to request.tracks.size, "成功" to mediaItems.size,
            "跳过" to (request.tracks.size - mediaItems.size),
        ))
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
        val extras = onlineExtras(track)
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
            .setMediaId(onlineMediaId(track))
            .setUri(localUri)
            .setMediaMetadata(metadata)
            .build()
    }

    private fun onlineExtras(track: OnlineTrack) = android.os.Bundle().apply {
        putString("online_source_id", track.sourceId)
        putString("online_track_id", track.id)
    }

    /** 在线曲目稳定的 mediaId（占位项与真实播放项共用，供列表高亮/菜单反查）。 */
    fun onlineMediaId(track: OnlineTrack): String =
        "$MEDIA_ID_PREFIX${track.sourceId}|${track.id}"

    /**
     * [V152] 列表展示用的占位 MediaItem：元数据齐全、uri 为空（不播放），
     * mediaId 与真实播放项一致，这样歌曲页标准行 SmartisanSongRow 能直接复用，
     "正在播放"高亮也能命中。真实播放仍走 play()/addNext() 重新取流。
     */
    fun buildPlaceholderMediaItem(track: OnlineTrack): MediaItem {
        val metadata =
            MediaMetadata.Builder()
                .setTitle(track.title)
                .setDisplayTitle(track.title)
                .setArtist(track.artist)
                .setSubtitle(track.album.ifEmpty { track.artist })
                .setIsPlayable(true)
                .setIsBrowsable(false)
                .setExtras(onlineExtras(track))
                .apply { track.artworkUrl?.let { setArtworkUri(Uri.parse(it)) } }
                .build()
        return MediaItem.Builder()
            .setMediaId(onlineMediaId(track))
            .setMediaMetadata(metadata)
            .build()
    }

    /**
     * [V152·添加到下一首] 把单首在线曲目取流→缓存→MediaItem，插到当前播放项的下一首。
     * 本地与在线曲目共用同一个 Media3 队列（insert 到 currentIndex+1，不 setMediaItems）。
     * 返回插入后的媒体项数量提示。
     */
    suspend fun addNext(
        context: Context,
        controller: MediaController,
        track: OnlineTrack,
        source: OnlineSource,
    ): OnlineResult<String> {
        val streamed = source.stream(track)
        val ready = when (streamed) {
            is OnlineResult.Success -> streamed.data
            is OnlineResult.Error -> {
                if (!track.streamUrl.isNullOrEmpty()) track
                else return OnlineResult.Error("获取播放地址失败：${streamed.reason}")
            }
        }
        val url = ready.streamUrl ?: return OnlineResult.Error("无播放地址")
        val cached = OnlineStreamCache.ensure(context, ready, url)
        val localUri = when (cached) {
            is OnlineResult.Success -> Uri.fromFile(cached.data)
            is OnlineResult.Error -> return OnlineResult.Error("缓存失败：${cached.reason}")
        }
        val item = buildMediaItem(ready, localUri)
        val insertAt = if (controller.mediaItemCount == 0) 0 else controller.currentMediaItemIndex + 1
        controller.addMediaItems(insertAt, listOf(item))
        AppLog.i(TAG, "在线曲目插入下一首: ${track.title} @ $insertAt")
        return OnlineResult.Success("已添加到下一首：${track.title}")
    }

    /** 判断一个 mediaId 是否在线曲目。 */
    fun isOnline(mediaId: String): Boolean = mediaId.startsWith(MEDIA_ID_PREFIX)
}
