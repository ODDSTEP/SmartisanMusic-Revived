package com.smartisan.music.online

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.widget.Toast
import android.provider.MediaStore
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.smartisan.music.data.tags.SongTagEditor
import com.smartisan.music.diagnostics.AppLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import kotlin.coroutines.resume

/**
 * [V173] 在线曲目下载：把在线歌曲以本地音频文件形式下载到公共 Music 目录，
 * 登记 MediaStore 后即可在「歌曲」等本地列表播放（播的是本地文件，不再走网络）。
 *
 * [V180·下载闭环] 用户反馈四个问题，一次补齐：
 * 1. **没有进度提示** → 新增 [states]（全局可观察）+ 通知栏进度条，准备/下载/写入/完成/失败都有通知；
 * 2. **下完不知道、再点又下一遍** → 下载前查重（同 TITLE+ARTIST 已在库里直接提示「已下载过」），
 *    同一 track 正在下载时再点返回「正在下载中」；
 * 3. **元数据不准** → 标题用视频标题、歌手用 UP 主名（曲目没带 artist 时反查平台接口），
 *    **先写文件内嵌标签再入库**，避免扫描器按文件名重新解析把 ARTIST 冲掉；
 * 4. **字幕没跟着走** → 下载时把该平台歌词（B站字幕转的 LRC）写进文件 LYRICS 字段，
 *    换任何播放器都能看到歌词。
 */
object OnlineDownloadManager {
    private const val TAG = "OnlineDownload"
    private const val CHANNEL_ID = "download"
    private const val NOTIF_ID = 0x0D1
    private const val DIR = "Music/锤子音乐下载"

    enum class Phase { Preparing, Downloading, WritingTags, Done, Failed }

    data class DownloadState(
        val key: String,
        val title: String,
        val progress: Int, // 0..100；-1 表示总量未知
        val phase: Phase,
        val message: String = "",
    ) {
        val isActive: Boolean
            get() = phase == Phase.Preparing || phase == Phase.Downloading || phase == Phase.WritingTags
    }

    private val _states = MutableStateFlow<Map<String, DownloadState>>(emptyMap())

    /** key = track.id。UI 可据此显示进度条 / 「已下载」状态。 */
    val states: StateFlow<Map<String, DownloadState>> = _states.asStateFlow()

    fun stateOf(key: String): DownloadState? = _states.value[key]

    fun isDownloading(key: String): Boolean = _states.value[key]?.isActive == true

    private fun update(state: DownloadState) {
        _states.value = _states.value + (state.key to state)
    }

    private val client by lazy {
        OkHttpClient.Builder().connectTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build()
    }

    /**
     * 下载单曲。返回 MediaStore 展示名。
     *
     * 失败原因通过 [OnlineResult.Error] 返回，调用方直接展示即可
     * （区分「正在下载」「已下载过」「取流失败」「写文件失败」）。
     */
    suspend fun download(
        context: Context,
        track: OnlineTrack,
        source: OnlineSource,
        quality: Int,
        onProgress: ((Int) -> Unit)? = null,
    ): OnlineResult<String> = withContext(Dispatchers.IO) {
        val key = track.id
        if (isDownloading(key)) {
            return@withContext OnlineResult.Error("正在下载中，请看通知栏进度")
        }

        // [V180·元数据优先] 先补全歌手（B站收藏夹曲目不带 owner，需按 bvid 反查 UP 主），
        // 再拿「标题+歌手」去查重 —— 否则歌手为空时只按标题匹配，同名不同版本会互相误判。
        var artist = track.artist.trim()
        if (artist.isBlank()) {
            when (val r = source.resolveUploader(track)) {
                is OnlineResult.Success -> artist = r.data.second.trim()
                is OnlineResult.Error -> Unit
            }
        }

        // [V180·查重] 同一首歌（标题+歌手）已在媒体库里就直接提示，不再重复下载
        findExisting(context, track.title.trim(), artist)?.let { existing ->
            return@withContext OnlineResult.Error("已下载过：$existing")
        }

        update(DownloadState(key, track.title, 0, Phase.Preparing))
        notify(context, track.title, 0, Phase.Preparing, "准备中…")
        // [V182] 悬浮文字提醒：Toast 有字数上限会被暴力截断，先裁标题再拼后缀，保证后缀完整。
        toastDownload(context, track.title, "开始下载")

        runCatching {
            AppLog.i(TAG, "开始下载 bvid/id=${track.id} title=${track.title} quality=$quality")

            // 1) 取流
            val streamed = when (val r = source.stream(track, quality)) {
                is OnlineResult.Success -> r.data
                is OnlineResult.Error -> {
                    fail(context, key, track.title, "取流失败：${r.reason}")
                    return@withContext OnlineResult.Error("取流失败：${r.reason}")
                }
            }
            val url = streamed.streamUrl ?: run {
                fail(context, key, track.title, "无可用下载地址")
                return@withContext OnlineResult.Error("无可用下载地址")
            }
            val ext = if (streamed.streamMime == "audio/flac") "flac" else "m4a"

            // 2) 元数据：标题=视频标题，歌手=UP主（前面已补全）
            val title = track.title.trim().ifBlank { "未命名" }
            val safeTitle = sanitizeFileName(title)
            val safeArtist = sanitizeFileName(artist)
            val displayName =
                if (safeArtist.isBlank()) "$safeTitle.$ext" else "$safeTitle - $safeArtist.$ext"

            // 3) 先下到应用缓存：为了在入库前写好内嵌标签（MediaStore 的 content uri 写不了标签）
            val tmp = File(context.cacheDir, "dl_${System.currentTimeMillis()}.$ext")
            var bytes = 0L
            try {
                val builder =
                    Request.Builder().url(url).header("User-Agent", OnlineHttpClient.DEFAULT_UA)
                streamed.headers.forEach { h ->
                    val i = h.indexOf(':')
                    if (i > 0) builder.header(h.substring(0, i).trim(), h.substring(i + 1).trim())
                }
                val resp = client.newCall(builder.get().build()).execute()
                resp.use {
                    if (!it.isSuccessful) {
                        fail(context, key, track.title, "下载失败 HTTP ${it.code}")
                        return@withContext OnlineResult.Error("下载失败 HTTP ${it.code}")
                    }
                    val total = it.body?.contentLength() ?: -1L
                    val input = it.body?.byteStream() ?: run {
                        fail(context, key, track.title, "空响应")
                        return@withContext OnlineResult.Error("空响应")
                    }
                    var lastPct = -1
                    input.use { ins ->
                        tmp.outputStream().use { o ->
                            val buf = ByteArray(64 * 1024)
                            while (true) {
                                val n = ins.read(buf)
                                if (n <= 0) break
                                o.write(buf, 0, n)
                                bytes += n
                                if (total > 0) {
                                    // 下载占 0..90，其余 10 留给写标签/入库，避免进度卡在 100 不动
                                    val pct = (bytes * 90 / total).toInt().coerceIn(0, 90)
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        update(
                                            DownloadState(key, track.title, pct, Phase.Downloading)
                                        )
                                        notify(context, track.title, pct, Phase.Downloading, "$pct%")
                                        onProgress?.invoke(pct)
                                    }
                                }
                            }
                        }
                    }
                    if (bytes == 0L) {
                        fail(context, key, track.title, "下载内容为空")
                        return@withContext OnlineResult.Error("下载内容为空")
                    }
                }

                // 4) 写内嵌标签（标题/歌手/专辑）+ 歌词
                update(DownloadState(key, track.title, 92, Phase.WritingTags, "写入歌曲信息"))
                notify(context, track.title, 92, Phase.WritingTags, "写入歌曲信息")
                SongTagEditor.write(
                    path = tmp.absolutePath,
                    title = title,
                    artist = artist.ifBlank { null },
                    album = source.displayName,
                    artworkBytes = null,
                )
                val lyricLines = when (val r = source.lyrics(track)) {
                    is OnlineResult.Success -> r.data
                    is OnlineResult.Error -> emptyList()
                }
                if (lyricLines.isNotEmpty()) {
                    SongTagEditor.writeLyrics(tmp.absolutePath, lyricLines.joinToString("\n"))
                }

                // 5) 入库：拷贝到公共 Music 目录
                update(DownloadState(key, track.title, 96, Phase.WritingTags, "保存到音乐库"))
                val savedName = writeToMediaStore(context, displayName, tmp, ext, title, artist) ?: run {
                    fail(context, key, track.title, "无法创建下载文件")
                    return@withContext OnlineResult.Error("无法创建下载文件")
                }

                update(DownloadState(key, track.title, 100, Phase.Done))
                notify(context, track.title, 100, Phase.Done, "已保存到 $DIR")
                toastDownload(context, title, "下载完成")
                AppLog.i(
                    TAG,
                    "下载完成 $savedName (${bytes} bytes) 歌词=${lyricLines.size}行 歌手=$artist",
                )
                OnlineResult.Success(savedName)
            } finally {
                tmp.delete()
            }
        }.getOrElse { e ->
            fail(context, key, track.title, e.message ?: "下载失败")
            OnlineResult.Error(e.message ?: "下载失败")
        }
    }

    private suspend fun writeToMediaStore(
        context: Context,
        displayName: String,
        tmp: File,
        ext: String,
        title: String,
        artist: String,
    ): String? {
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, if (ext == "flac") "audio/flac" else "audio/mp4")
            // [V180] 同时写进 MediaStore 的 TITLE/ARTIST：部分机型扫描器不解析内嵌标签，
            // 只靠文件标签会退化成按文件名切分，歌手/标题又变回"不准"。
            put(MediaStore.Audio.Media.TITLE, title)
            if (artist.isNotBlank()) put(MediaStore.Audio.Media.ARTIST, artist)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Audio.Media.RELATIVE_PATH, DIR)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }
        }
        val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: return null
        context.contentResolver.openOutputStream(uri)?.use { out ->
            tmp.inputStream().use { it.copyTo(out, 64 * 1024) }
        } ?: return null
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
        }
        val path = queryPath(context, uri)
        if (path != null) {
            suspendCancellableCoroutine<Unit> { cont ->
                MediaScannerConnection.scanFile(
                    context,
                    arrayOf(path),
                    arrayOf(if (ext == "flac") "audio/flac" else "audio/mp4"),
                ) { _, _ -> if (cont.isActive) cont.resume(Unit) }
            }
        }
        return displayName
    }

    /** 查重：媒体库里已有同标题 + 同歌手的音频。返回展示名或 null。 */
    private fun findExisting(context: Context, title: String, artist: String): String? {
        if (title.isEmpty()) return null
        return runCatching {
            val projection = arrayOf(
                MediaStore.Audio.Media._ID,
                MediaStore.Audio.Media.DISPLAY_NAME,
            )
            val selection =
                if (artist.isBlank()) "${MediaStore.Audio.Media.TITLE}=?"
                else "${MediaStore.Audio.Media.TITLE}=? AND ${MediaStore.Audio.Media.ARTIST}=?"
            val args = if (artist.isBlank()) arrayOf(title) else arrayOf(title, artist)
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                args,
                null,
            )?.use { c -> if (c.moveToFirst()) c.getString(1) else null }
        }.getOrNull()
    }

    private fun sanitizeFileName(raw: String): String =
        raw.replace(Regex("[\\\\/:*?\"<>|\\n\\r]"), "_").trim().take(80)

    /**
     * [V182] 下载起止的悬浮文字提醒。
     *
     * 真机 Toast 有显示宽度上限，超出会**暴力截断**（连末尾的"下载完成"都看不到）。
     * 用户要求：标题裁剪、书名号包裹，且"开始下载/下载完成"四个字必须完整显示。
     * 做法：标题最多 12 个字符（中文按 1 字、超长加 …），再拼「《标题》+后缀」。
     * 总长约 18 字，常规屏宽放得下；Toast 必须在主线程发。
     */
    private suspend fun toastDownload(context: Context, rawTitle: String, suffix: String) {
        val cleaned = rawTitle.trim().replace(Regex("[\\r\\n]"), " ")
        val short = if (cleaned.length > 12) cleaned.take(11) + "…" else cleaned
        val text = "《$short》$suffix"
        withContext(Dispatchers.Main) {
            runCatching { Toast.makeText(context, text, Toast.LENGTH_SHORT).show() }
        }
    }

    private fun notify(
        context: Context,
        title: String,
        progress: Int,
        phase: Phase,
        detail: String,
    ) {
        runCatching {
            ensureChannel(context)
            val builder =
                NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(
                        if (phase == Phase.Done) android.R.drawable.stat_sys_download_done
                        else android.R.drawable.stat_sys_download
                    )
                    .setContentTitle(
                        when (phase) {
                            Phase.Done -> "下载完成"
                            Phase.Failed -> "下载失败"
                            Phase.WritingTags -> "正在保存"
                            else -> "正在下载"
                        }
                    )
                    .setContentText(if (detail.isBlank()) title else "$title · $detail")
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(phase == Phase.Done || phase == Phase.Failed)
                    .setPriority(NotificationCompat.PRIORITY_LOW)
            if (phase == Phase.Preparing || phase == Phase.Downloading || phase == Phase.WritingTags) {
                builder.setProgress(100, progress.coerceIn(0, 100), progress < 0)
                builder.setOngoing(true)
            } else {
                builder.setProgress(0, 0, false)
            }
            val nm = NotificationManagerCompat.from(context)
            if (nm.areNotificationsEnabled()) nm.notify(NOTIF_ID, builder.build())
        }
    }

    private fun fail(context: Context, key: String, title: String, reason: String) {
        AppLog.w(TAG, "下载失败 $key: $reason")
        update(DownloadState(key, title, 0, Phase.Failed, reason))
        notify(context, title, 0, Phase.Failed, reason)
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (nm.getNotificationChannel(CHANNEL_ID) != null) return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "在线歌曲下载", NotificationManager.IMPORTANCE_LOW)
                .apply {
                    description = "显示在线歌曲的下载进度与结果"
                    setShowBadge(false)
                }
        )
    }

    private fun queryPath(context: Context, uri: android.net.Uri): String? {
        val projection = arrayOf(MediaStore.Audio.Media.DATA)
        return context.contentResolver.query(uri, projection, null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val i = c.getColumnIndex(MediaStore.Audio.Media.DATA)
                if (i >= 0) c.getString(i) else null
            } else null
        }
    }
}
