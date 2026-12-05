package com.smartisan.music.online

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import com.smartisan.music.diagnostics.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * [在线音乐] 播放桥：在线曲目 → 现有 Media3 播放队列。
 *
 * 流程：source.stream(track) 拿带签名的直链 → OnlineStreamCache 带 Referer 缓存到本地 →
 * 构造 MediaItem（mediaId 带 online 前缀，extras 记 sourceId/trackId 供 UI 反查）→
 * controller.setMediaItems + prepare + play。全部复用现有播放栈，不碰 USB/转码深水区。
 *
 * [V163·真机反馈根治] 四项架构缺陷（与 B站取流成败无关，取流成功时同样拖累体验）：
 * ① 错歌：旧 play() 用原始 startIndex 定位起播点，但取流失败曲目被跳过后 mediaItems 已收缩，
 *    起点错位 → 点第 N 首却播第 M 首。修：记录「原索引→mediaItems 索引」映射，按被点曲目实际位置起播。
 * ② 延迟：旧 play() 逐首串行取流（每首 view→cid→playurl→下载），N 首 = N×往返。修：并发限流批量取流。
 * ③ 乱变化：多次点击并发重入，多个 play() 抢 setMediaItems，谁最后完成谁覆盖。
 *    修：单调递增 playEpoch，取流完成后校验，过期请求整批丢弃，只认最后一次点击。
 * ④ 不入队：旧 addNext() 取流失败就 return，队列里看不到在线曲目。修：失败也插可元数据占位项，
 *    队列即时可见并保证「正在播放」高亮命中；占位项在轮到播放时由播放器层懒取流补真身。
 */
object OnlinePlaybackBridge {
    private const val TAG = "OnlineBridge"
    const val MEDIA_ID_PREFIX = "online|"

    // [V163·③] 播放请求版本号：每次 play() 自增，取流完成后只有最新 epoch 允许写队列。
    private val playEpoch = AtomicLong(0)
    // [V163·②] 并发限流：避免 N 首同时打 B站接口触发 WAF 412，限 4 并发。
    private val fetchSemaphore = Semaphore(4)

    /** [V163] 并发取流结果，保留原始索引用于修正起播点（顶层定义避免 lambda 内类型推断失败）。 */
    private data class Prepared(val originalIndex: Int, val item: MediaItem?)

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

    /**
     * 把在线曲目列表准备好（并发限流逐首 stream→缓存→MediaItem），再整队交给 controller。
     * [V163] 保留成功项的原始索引，确保「点哪首播哪首」；过期 epoch 整批丢弃。
     */
    suspend fun play(
        context: Context,
        controller: MediaController,
        request: PlayRequest,
        onProgress: ((Int, Int) -> Unit)? = null, // (当前第几首, 总数)
    ): OnlineResult<Int> {
        if (request.tracks.isEmpty()) return OnlineResult.Error("空播放列表")
        val epoch = playEpoch.incrementAndGet()
        // [V158·可观测] 入队全链路打点：请求→逐首取流结果→最终入队数，grep `State{ op=在线入队` 复盘。
        AppLog.state("OnlineBridge", "在线入队请求", "OnlinePlaybackBridge", mapOf(
            "src" to request.source.sourceId, "tracks" to request.tracks.size, "mode" to request.mode.name,
            "epoch" to epoch,
        ))

        // [V163·②] 并发取流但保留原始索引，避免完成顺序打乱队列。
        val prepared: List<Prepared> = kotlinx.coroutines.coroutineScope {
            request.tracks.mapIndexed { i, track ->
                async(Dispatchers.IO) {
                    fetchSemaphore.withPermit {
                        if (epoch != playEpoch.get()) return@withPermit Prepared(i, null)
                        onProgress?.invoke(i + 1, request.tracks.size)
                        Prepared(i, prepareItem(context, track, request.source, i))
                    }
                }
            }.awaitAll()
        }
        // [V163·③] 过期请求（用户又点了别的）整批丢弃，绝不碰 controller。
        if (epoch != playEpoch.get()) {
            AppLog.i(TAG, "过期播放请求丢弃 epoch=$epoch（已有更新点击）")
            return OnlineResult.Error("已被新的播放请求取代")
        }

        val items: List<MediaItem> = prepared.mapNotNull { it.item }
        AppLog.state("OnlineBridge", "在线入队-取流汇总", "OnlinePlaybackBridge", mapOf(
            "src" to request.source.sourceId, "请求" to request.tracks.size, "成功" to items.size,
            "跳过" to (request.tracks.size - items.size), "epoch" to epoch,
        ))
        if (items.isEmpty()) return OnlineResult.Error("没有可播放的曲目")

        // [V163·①] 关键修复：startIndex 是「原始曲目列表」下标，取流失败会收缩数组。
        // 用「第一个成功项中原索引 >= startIndex 者」在 items 中的位置做起播点，保证点哪首播哪首。
        val start = prepared.indexOfFirst { it.originalIndex >= request.startIndex && it.item != null }
            .let { idx ->
                if (idx < 0) items.lastIndex
                else prepared.take(idx).count { it.item != null }
            }
        controller.setMediaItems(items, start, 0L)
        // [1.4.46·播放模式] 先设模式再 prepare，避免随机顺序在起播瞬间跳变
        controller.shuffleModeEnabled = request.mode.shuffle
        controller.repeatMode = request.mode.repeat
        controller.prepare()
        controller.play()
        // 历史上报/进度心跳：切换在线曲目进历史，播放中每 5s 心跳（暂停不报）
        OnlineScrobbler.attach(controller)
        AppLog.i(TAG, "在线队列起播: ${items.size} 首, 原始起点=${request.startIndex} 实际起点=$start")
        return OnlineResult.Success(items.size)
    }

    /** 单首取流→缓存→MediaItem；失败返回 null（不抛），由调用方跳过并计数。 */
    private suspend fun prepareItem(
        context: Context,
        track: OnlineTrack,
        source: OnlineSource,
        originalIndex: Int,
    ): MediaItem? {
        val streamed = source.stream(track)
        val ready = when (streamed) {
            is OnlineResult.Success -> streamed.data
            is OnlineResult.Error -> {
                // 曲目自带稳定直链时兜底，否则跳过该首
                if (!track.streamUrl.isNullOrEmpty()) track else {
                    AppLog.state("OnlineBridge", "在线入队-取流失败跳过", "OnlinePlaybackBridge", mapOf(
                        "src" to source.sourceId, "idx" to originalIndex, "trackId" to track.id,
                        "reason" to streamed.reason,
                    ))
                    AppLog.w(TAG, "跳过无法获取流的曲目: ${track.title} (${streamed.reason})")
                    return null
                }
            }
        }
        val url = ready.streamUrl ?: return null
        val cached = OnlineStreamCache.ensure(context, ready, url)
        val localUri = when (cached) {
            is OnlineResult.Success -> Uri.fromFile(cached.data)
            is OnlineResult.Error -> {
                AppLog.w(TAG, "跳过缓存失败曲目: ${ready.title} (${cached.reason})")
                return null
            }
        }
        return buildMediaItem(ready, localUri)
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
     *
     * [V163·④ 队列即时可见] 旧实现取流失败直接 return → 队列里看不到在线曲目（本地歌却秒现）。
     * 新实现先插「元数据占位项」保证即时可见 + 高亮命中，再后台取流；成功则原位替换为可播项，
     * 失败则保留占位项（轮到时播放器层懒取流 / 再点即可重试），再也不会「加了却看不到」。
     */
    suspend fun addNext(
        context: Context,
        controller: MediaController,
        track: OnlineTrack,
        source: OnlineSource,
    ): OnlineResult<String> {
        val insertAt = if (controller.mediaItemCount == 0) 0 else controller.currentMediaItemIndex + 1
        // [V163·④] 第一帧先插占位项：队列立刻可见、高亮立刻命中，不等网络。
        controller.addMediaItems(insertAt, listOf(buildPlaceholderMediaItem(track)))
        AppLog.i(TAG, "在线曲目占位入队: ${track.title} @ $insertAt")

        val replaced = tryReplaceWithReal(context, controller, track, source, insertAt)
        return if (replaced) OnlineResult.Success("已添加到下一首：${track.title}")
        else OnlineResult.Success("已加入队列：${track.title}（播放时再加载音源）")
    }

    /**
     * [V163·④] 后台为占位项取真身并原位替换；成功 true，失败 false（保留占位项，队列仍可见）。
     * 独立函数以避免 withContext 嵌套标签歧义。
     */
    private suspend fun tryReplaceWithReal(
        context: Context,
        controller: MediaController,
        track: OnlineTrack,
        source: OnlineSource,
        insertAt: Int,
    ): Boolean {
        val localUri = withContext(Dispatchers.IO) {
            val streamed = source.stream(track)
            val ready = when (streamed) {
                is OnlineResult.Success -> streamed.data
                is OnlineResult.Error -> {
                    if (!track.streamUrl.isNullOrEmpty()) track else return@withContext null
                }
            }
            val url = ready.streamUrl ?: return@withContext null
            val cached = OnlineStreamCache.ensure(context, ready, url)
            when (cached) {
                is OnlineResult.Success -> Uri.fromFile(cached.data)
                is OnlineResult.Error -> null
            }
        } ?: return false
        // 回到主线程替换占位项为真实可播项（MediaController 需主线程访问）。
        val readyTrack = track.copy(streamUrl = null) // extras 只靠 track.id/sourceId，title/artist 已在占位元数据中
        return withContext(Dispatchers.Main) {
            if (insertAt <= controller.mediaItemCount) {
                controller.replaceMediaItem(insertAt, buildMediaItem(readyTrack, localUri))
                true
            } else false
        }
    }

    /** 判断一个 mediaId 是否在线曲目。 */
    fun isOnline(mediaId: String): Boolean = mediaId.startsWith(MEDIA_ID_PREFIX)
}
